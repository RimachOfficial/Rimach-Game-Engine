package engine;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.Control;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.Line;
import javax.sound.sampled.LineEvent;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;


/**
 * Audio system for the Rimach Engine.
 * <p>
 * Provides overlapping SFX playback (cached WAV byte arrays with on-demand
 * Clip allocation) and streaming background music via a dedicated thread.
 * All volume inputs are linear (0.0–1.0) and converted internally to a
 * logarithmic decibel scale.
 * </p>
 *
 * <h3>Lifecycle</h3>
 * <ul>
 *   <li>Call {@link #preload(String)} to cache SFX data before first use.</li>
 *   <li>Call {@link #clearCache()} during scene transitions to free SFX memory.</li>
 *   <li>Call {@link #shutdown()} on application exit.</li>
 * </ul>
 *
 * <h3>Thread safety</h3>
 * <p>
 * All SFX file I/O is offloaded to a background executor and Clip allocation
 * (which calls into native audio libraries) is offloaded to a second executor,
 * so the game thread is never blocked. Call {@link #processPendingSFX()} once
 * per frame (already wired into {@link GameLoopRunner}) to drain completed
 * loads — playback is then dispatched on the player thread.
 * </p>
 */
public final class AudioManager {

    /** Holds raw PCM bytes together with the source AudioFormat. */
    private static class SfxData {
        final byte[] data;
        final AudioFormat format;
        SfxData(byte[] data, AudioFormat format) {
            this.data = data;
            this.format = format;
        }
    }

    /** A playback request queued while an SFX is still loading. */
    private static class PendingSFX {
        final String path;
        final float volume;
        PendingSFX(String path, float volume) {
            this.path = path;
            this.volume = volume;
        }
    }

    // ============================
    //  SFX Fields
    // ============================
    private static final HashMap<String, SfxData> sfxCache = new HashMap<>();
    private static final ArrayList<Clip> activeClips = new ArrayList<>();

    /** Futures for SFX loads that are still in progress on the background thread. */
    private static final ConcurrentHashMap<String, Future<SfxData>> pendingLoads = new ConcurrentHashMap<>();

    /** Requests that arrived while the SFX was still loading; drained after load completes. */
    private static final ConcurrentLinkedQueue<PendingSFX> pendingPlayRequests = new ConcurrentLinkedQueue<>();

    /** Single background thread for all SFX file I/O. */
    private static final ExecutorService loader = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AudioManager-Loader");
        t.setDaemon(true);
        return t;
    });

    /** Single background thread for Clip allocation and playback (blocking native calls). */
    private static final ExecutorService sfxPlayer = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AudioManager-Player");
        t.setDaemon(true);
        return t;
    });

    // ============================
    //  Music Fields
    // ============================
    private enum MusicState { STOPPED, PLAYING, PAUSED }

    private static volatile MusicState musicState = MusicState.STOPPED;
    private static volatile boolean musicLoop = false;
    private static volatile float musicFadeRemaining = 0f;
    private static volatile float musicFadeDuration = 0f;
    private static volatile float musicTargetVolume = 1f;

    private static Thread musicThread = null;
    private static SourceDataLine musicLine = null;
    private static AudioInputStream musicStream = null;
    private static String musicPath = null;
    private static final Object musicLock = new Object();

    // ============================
    //  Volume / Mute
    // ============================
    private static boolean muted = false;

    private AudioManager() {}

    // ============================
    //  PUBLIC SFX API
    // ============================

    /** Plays an SFX at full volume. */
    public static void playSFX(String path) {
        playSFX(path, 1.0f);
    }

    /**
     * Plays an SFX at the given local volume (0.0–1.0).
     * <p>
     * If the SFX is already cached, playback is immediate on the calling thread.
     * Otherwise the file I/O is offloaded to a background thread and playback
     * is deferred until the data is ready — this avoids frame-time spikes.
     * </p>
     */
    public static void playSFX(String path, float volume) {
        if (path == null || path.isEmpty()) return;

        SfxData cached;
        synchronized (sfxCache) {
            cached = sfxCache.get(path);
        }

        if (cached != null) {
            // Fast path: already cached, play immediately
            playFromData(cached, path, volume);
            return;
        }

        // Slow path: not cached yet. Check if a load is already in flight.
        Future<SfxData> future = pendingLoads.get(path);
        if (future == null) {
            // No load in flight — submit one.
            future = submitLoad(path);
            if (future == null) return;   // audio has shut down
            Future<SfxData> existing = pendingLoads.putIfAbsent(path, future);
            if (existing != null) {
                // Another thread beat us, cancel ours and use theirs
                future.cancel(false);
                future = existing;
            }
        }

        // Queue the playback request; it will be drained once the load completes.
        pendingPlayRequests.add(new PendingSFX(path, volume));
    }

    /**
     * Called once per frame by {@link GameLoopRunner#tick} to drain completed
     * SFX loads and fire any queued playback requests.
     */
    public static void processPendingSFX() {
        // Iterate a snapshot to avoid concurrent-modification issues if new
        // entries are added while we are draining completed ones.
        for (String path : pendingLoads.keySet()) {
            Future<SfxData> future = pendingLoads.get(path);
            if (future == null || !future.isDone()) continue;

            SfxData data;
            try {
                data = future.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                pendingLoads.remove(path);
                continue;
            } catch (ExecutionException e) {
                System.err.println("AudioManager: Async load failed for '" + path + "': "
                        + e.getCause().getMessage());
                pendingLoads.remove(path);
                continue;
            }

            if (data == null) {
                pendingLoads.remove(path);
                continue;
            }

            // Move completed data into the cache.
            synchronized (sfxCache) {
                sfxCache.put(path, data);
            }
            pendingLoads.remove(path);

            // Drain all queued requests for this path, re-queuing entries for other paths.
            PendingSFX req;
            java.util.ArrayList<PendingSFX> reQueue = new java.util.ArrayList<>();
            while ((req = pendingPlayRequests.poll()) != null) {
                if (req.path.equals(path)) {
                    playFromData(data, req.path, req.volume);
                } else {
                    reQueue.add(req);
                }
            }
            for (PendingSFX r : reQueue) {
                pendingPlayRequests.add(r);
            }
        }
    }

    /** Internal helper: plays from already-loaded data (no I/O, but Clip allocation blocks). */
    private static void playFromData(SfxData data, String path, float volume) {
        float effective = clampVolume(getMasterVolume() * getSFXVolume() * volume);
        if (effective <= 0f || muted) return;

        // Offload blocking Clip allocation to the player thread.
        if (sfxPlayer.isShutdown()) return;   // audio has shut down
        sfxPlayer.execute(() -> {
            try {
                long frameLen = data.format.getFrameSize() > 0
                    ? data.data.length / data.format.getFrameSize()
                    : AudioSystem.NOT_SPECIFIED;
                AudioInputStream ais = new AudioInputStream(
                        new ByteArrayInputStream(data.data),
                        data.format,
                        frameLen);

                DataLine.Info info = new DataLine.Info(Clip.class, data.format);
                Clip clip = (Clip) AudioSystem.getLine(info);
                clip.open(ais);

                setClipVolume(clip, effective);

                synchronized (activeClips) {
                    activeClips.add(clip);
                }
                clip.addLineListener(e -> {
                    if (e.getType() == LineEvent.Type.STOP) {
                        clip.close();
                        synchronized (activeClips) {
                            activeClips.remove(clip);
                        }
                    }
                });

                clip.start();
            } catch (IOException | LineUnavailableException e) {
                System.err.println("AudioManager: Failed to play SFX '" + path + "': " + e.getMessage());
            }
        });
    }

    /**
     * Plays an SFX synchronously in the calling thread (blocking load if needed).
     * <p>
     * Intended for edit-mode inspector preview where there is no active game loop
     * driving {@link #processPendingSFX()}. For runtime use, prefer
     * {@link #playSFX(String, float)} to avoid frame-time spikes.
     * </p>
     */
    public static void playSFXNow(String path, float volume) {
        if (path == null || path.isEmpty()) return;

        SfxData data;
        synchronized (sfxCache) {
            data = sfxCache.get(path);
        }
        if (data == null) {
            // Load synchronously (blocking — acceptable only in edit mode)
            data = loadSFXData(path);
            if (data == null) return;
            synchronized (sfxCache) {
                sfxCache.put(path, data);
            }
        }

        float effective = clampVolume(getMasterVolume() * getSFXVolume() * volume);
        if (effective <= 0f || muted) return;

        try {
            long frameLen = data.format.getFrameSize() > 0
                ? data.data.length / data.format.getFrameSize()
                : AudioSystem.NOT_SPECIFIED;
            AudioInputStream ais = new AudioInputStream(
                    new ByteArrayInputStream(data.data),
                    data.format,
                    frameLen);

            DataLine.Info info = new DataLine.Info(Clip.class, data.format);
            Clip clip = (Clip) AudioSystem.getLine(info);
            clip.open(ais);

            setClipVolume(clip, effective);

            synchronized (activeClips) {
                activeClips.add(clip);
            }
            clip.addLineListener(e -> {
                if (e.getType() == LineEvent.Type.STOP) {
                    clip.close();
                    synchronized (activeClips) {
                        activeClips.remove(clip);
                    }
                }
            });

            clip.start();
        } catch (IOException | LineUnavailableException e) {
            System.err.println("AudioManager: Failed to play SFX '" + path + "': " + e.getMessage());
        }
    }

    /** Stops all currently playing SFX clips immediately. */
    public static void stopAllSFX() {
        synchronized (activeClips) {
            for (Clip clip : activeClips) {
                clip.stop();
                clip.close();
            }
            activeClips.clear();
        }
    }

    // ============================
    //  PUBLIC MUSIC API
    // ============================

    /** Plays background music without looping. */
    public static void playMusic(String path) {
        playMusic(path, false);
    }

    /** Plays background music, optionally looping. */
    public static void playMusic(String path, boolean loop) {
        stopMusic();
        musicPath = path;
        musicLoop = loop;
        musicFadeRemaining = 0f;
        musicTargetVolume = getMusicVolume();
        musicState = MusicState.PLAYING;

        musicThread = new Thread(AudioManager::musicWorker, "AudioManager-Music");
        musicThread.setDaemon(true);
        musicThread.start();
    }

    /**
     * Plays background music with a fade-in over the specified duration.
     *
     * @param path               path to the WAV file
     * @param loop               whether to loop the track
     * @param fadeDurationSeconds duration of the fade-in in seconds
     */
    public static void playMusicWithFade(String path, boolean loop, float fadeDurationSeconds) {
        stopMusic();
        musicPath = path;
        musicLoop = loop;
        musicFadeDuration = Math.max(0f, fadeDurationSeconds);
        musicFadeRemaining = musicFadeDuration;
        musicTargetVolume = getMusicVolume();
        musicState = MusicState.PLAYING;

        musicThread = new Thread(AudioManager::musicWorker, "AudioManager-Music");
        musicThread.setDaemon(true);
        musicThread.start();
    }

    /** Stops the currently playing music track. */
    public static void stopMusic() {
        musicState = MusicState.STOPPED;
        synchronized (musicLock) {
            musicLock.notifyAll();
        }
        if (musicThread != null && musicThread.isAlive()) {
            try {
                musicThread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        musicThread = null;
        closeMusicLine();
    }

    /** Pauses the currently playing music track. */
    public static void pauseMusic() {
        if (musicState == MusicState.PLAYING) {
            musicState = MusicState.PAUSED;
        }
    }

    /** Resumes the paused music track. */
    public static void resumeMusic() {
        if (musicState == MusicState.PAUSED) {
            synchronized (musicLock) {
                musicState = MusicState.PLAYING;
                musicLock.notifyAll();
            }
        }
    }

    // ============================
    //  VOLUME & MIX CONTROLS
    // ============================

    /** Sets the master volume (0.0–1.0). Persisted via SettingsManager. */
    public static void setMasterVolume(float vol) {
        engine.EngineSettings.masterVolume = clampVolume(vol);
    }

    /** Sets the SFX submix volume (0.0–1.0). Persisted via SettingsManager. */
    public static void setSFXVolume(float vol) {
        engine.EngineSettings.sfxVolume = clampVolume(vol);
    }

    /** Sets the music submix volume (0.0–1.0). Persisted via SettingsManager. */
    public static void setMusicVolume(float vol) {
        musicTargetVolume = clampVolume(vol);
        engine.EngineSettings.musicVolume = musicTargetVolume;
    }

    /** Returns the current master volume (0.0–1.0). */
    public static float getMasterVolume() {
        return engine.EngineSettings.masterVolume;
    }

    // ============================
    //  MUTE
    // ============================

    public static void setMuted(boolean mute) {
        muted = mute;
        if (mute) {
            stopAllSFX();
        }
    }

    public static boolean isMuted() {
        return muted;
    }

    // ============================
    //  MEMORY MANAGEMENT
    // ============================

    /**
     * Preloads an SFX into the cache without playing it.
     * Useful to avoid loading hitches during gameplay.
     */
    public static void preload(String path) {
        if (path == null || path.isEmpty()) return;
        synchronized (sfxCache) {
            if (sfxCache.containsKey(path)) return;
        }
        // Already loading?
        if (pendingLoads.containsKey(path)) return;

        Future<SfxData> future = submitLoad(path);
        if (future != null) pendingLoads.put(path, future);
    }

    /**
     * Clears the SFX cache and stops all audio playback.
     * <strong>Call this during scene transitions</strong> to free memory.
     */
    public static void clearCache() {
        stopAllSFX();
        stopMusic();
        synchronized (sfxCache) {
            sfxCache.clear();
        }
        pendingLoads.clear();
        pendingPlayRequests.clear();
    }

    /** Queues a load on the loader thread; {@code null} once audio has shut down. */
    private static Future<SfxData> submitLoad(String path) {
        try {
            return loader.submit(() -> loadSFXData(path));
        } catch (java.util.concurrent.RejectedExecutionException e) {
            return null;
        }
    }

    /**
     * Shuts down the audio system entirely.
     * Clears the cache, stops music, and shuts down the background executor(s).
     */
    public static void shutdown() {
        clearCache();
        loader.shutdownNow();
        sfxPlayer.shutdownNow();
        if (musicThread != null && musicThread.isAlive()) {
            musicThread.interrupt();
            try {
                musicThread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    // ============================
    //  INTERNAL: SFX HELPERS
    // ============================

    /** Loads a WAV file completely into a byte[] array and returns it with its format. */
    private static SfxData loadSFXData(String path) {
        File file = new File(path);
        if (!file.exists()) {
            System.err.println("AudioManager: File not found: " + path);
            return null;
        }
        try (AudioInputStream ais = AudioSystem.getAudioInputStream(file)) {
            AudioFormat format = ais.getFormat();
            byte[] data = readFully(ais);
            return new SfxData(data, format);
        } catch (UnsupportedAudioFileException | IOException e) {
            System.err.println("AudioManager: Failed to load SFX '" + path + "': " + e.getMessage());
            return null;
        }
    }

    /** Reads the entire AudioInputStream into a byte[] array using a pre-sized buffer. */
    private static byte[] readFully(AudioInputStream ais) throws IOException {
        // Use ByteArrayOutputStream with a reasonable initial capacity to avoid
        // repeated array growth during reads. Most WAV files are <1MB.
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream(4096);
        byte[] tmp = new byte[4096];
        int read;
        while ((read = ais.read(tmp, 0, tmp.length)) >= 0) {
            baos.write(tmp, 0, read);
        }
        return baos.toByteArray();
    }

    /** Applies the effective volume to a Clip using MASTER_GAIN. */
    private static void setClipVolume(Clip clip, float linearVolume) {
        if (!clip.isOpen()) return;
        FloatControl gain = getGainControl(clip);
        if (gain != null) {
            float dB = linearToDecibel(linearVolume);
            gain.setValue(dB);
        }
    }

    /** Applies the effective volume to a SourceDataLine. */
    private static void setLineVolume(SourceDataLine line, float linearVolume) {
        if (line == null || !line.isOpen()) return;
        FloatControl gain = getGainControl(line);
        if (gain != null) {
            float dB = linearToDecibel(linearVolume);
            gain.setValue(dB);
        }
    }

    // ============================
    //  INTERNAL: MUSIC WORKER
    // ============================

    /** Reusable scratch buffer — static to avoid per-track allocation. */
    private static final byte[] MUSIC_SCRATCH = new byte[4096];

    /** The main loop for the background music thread. */
    private static void musicWorker() {
        final byte[] buffer = MUSIC_SCRATCH;

        while (musicState != MusicState.STOPPED) {
            // Wait if paused
            if (musicState == MusicState.PAUSED) {
                synchronized (musicLock) {
                    try {
                        musicLock.wait();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                if (musicState == MusicState.STOPPED) break;
            }

            // Open stream if not open
            if (musicLine == null || !musicLine.isOpen()) {
                if (!openMusicStream()) break;
            }

            try {
                int bytesRead = musicStream.read(buffer, 0, buffer.length);
                if (bytesRead < 0) {
                    // End of stream
                    if (musicLoop) {
                        musicStream.close();
                        if (!openMusicStream()) break;
                        continue;
                    } else {
                        break;
                    }
                }

                // Apply fade
                float currentVol = musicTargetVolume;
                if (musicFadeRemaining > 0f) {
                    float progress = 1f - (musicFadeRemaining / musicFadeDuration);
                    currentVol = musicTargetVolume * Math.min(1f, progress);
                    musicFadeRemaining -= (float) buffer.length / musicStream.getFormat().getFrameRate() / musicStream.getFormat().getFrameSize();
                    if (musicFadeRemaining <= 0f) {
                        musicFadeRemaining = 0f;
                        currentVol = musicTargetVolume;
                    }
                }

                float effective = muted ? 0f : clampVolume(getMasterVolume() * currentVol);
                setLineVolume(musicLine, effective);

                musicLine.write(buffer, 0, bytesRead);
            } catch (IOException e) {
                if (musicState != MusicState.STOPPED) {
                    System.err.println("AudioManager: Music stream error: " + e.getMessage());
                }
                break;
            }
        }

        closeMusicLine();
        if (musicState != MusicState.STOPPED) {
            musicState = MusicState.STOPPED;
        }
    }

    /** Opens the AudioInputStream and SourceDataLine for the current music path. */
    private static boolean openMusicStream() {
        try {
            File file = new File(musicPath);
            if (!file.exists()) {
                System.err.println("AudioManager: Music file not found: " + musicPath);
                return false;
            }
            musicStream = AudioSystem.getAudioInputStream(file);
            AudioFormat format = musicStream.getFormat();

            DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
            SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(format);
            line.start();
            musicLine = line;
            return true;
        } catch (UnsupportedAudioFileException | IOException | LineUnavailableException e) {
            System.err.println("AudioManager: Failed to open music stream: " + e.getMessage());
            return false;
        }
    }

    private static void closeMusicLine() {
        if (musicLine != null) {
            try {
                musicLine.stop();
                musicLine.close();
            } catch (Exception ignored) {}
            musicLine = null;
        }
        if (musicStream != null) {
            try {
                musicStream.close();
            } catch (IOException ignored) {}
            musicStream = null;
        }
    }

    // ============================
    //  INTERNAL: VOLUME MATH
    // ============================

    /**
     * Converts a linear volume (0.0–1.0) to a decibel value suitable for
     * {@link FloatControl.Type#MASTER_GAIN}.
     * <p>
     * Formula: {@code 20 * log10(volume)}
     * </p>
     */
    private static float linearToDecibel(float linear) {
        if (linear <= 0f) return -80f; // effectively silent
        return 20f * (float) Math.log10(linear);
    }

    /** Clamps a volume value to [0.0, 1.0]. */
    private static float clampVolume(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /** Returns the current SFX submix volume. */
    private static float getSFXVolume() {
        return muted ? 0f : clampVolume(engine.EngineSettings.sfxVolume);
    }

    /** Returns the current music submix volume. */
    private static float getMusicVolume() {
        return muted ? 0f : clampVolume(engine.EngineSettings.musicVolume);
    }

    // ============================
    //  INTERNAL: GAIN CONTROL
    // ============================

    /** Searches for a MASTER_GAIN control on the given line. */
    private static FloatControl getGainControl(Line line) {
        for (Control c : line.getControls()) {
            if (c instanceof FloatControl) {
                FloatControl fc = (FloatControl) c;
                if (FloatControl.Type.MASTER_GAIN.equals(fc.getType())) {
                    return fc;
                }
            }
        }
        return null;
    }
}