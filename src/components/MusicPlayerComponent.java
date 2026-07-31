package components;

import engine.AudioManager;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Graphics2D;
import java.io.File;
import main.SettingsManager;

/**
 * Native component that streams background music from a configurable WAV path.
 * <p>
 * Supports looping, fade-in, and play/pause/stop controls.
 * The component auto-starts music when the scene loads if {@link #playOnStart} is true.
 * </p>
 *
 * <h3>Inspector Fields</h3>
 * <ul>
 *   <li>{@code musicPath} — path to a WAV file (browse button in editor)</li>
 *   <li>{@code loop} — whether to loop the track</li>
 *   <li>{@code fadeDuration} — fade-in duration in seconds (0 = no fade)</li>
 *   <li>{@code playOnStart} — auto-start when the scene loads</li>
 * </ul>
 *
 * <h3>Runtime Control (from other scripts)</h3>
 * <pre>{@code
 * MusicPlayerComponent music = parent.GetComponent(MusicPlayerComponent.class);
 * if (music != null) music.startMusic();
 * }</pre>
 */
public class MusicPlayerComponent implements ScriptObject {

    /** Path to the WAV file, relative to project root. */
    public String musicPath = "";

    /** Whether to loop the track. */
    public boolean loop = true;

    /** Fade-in duration in seconds. 0 = instant start. */
    public float fadeDuration = 0f;

    /** Auto-start when the scene begins. */
    public boolean playOnStart = true;

    // ================================
    //  Runtime state (transient)
    // ================================

    /** Whether the track has been started at least once. */
    public transient boolean started = false;

    @Override
    public void EarlyUpdate(GameObject parent) {
        if (!started && playOnStart && musicPath != null && !musicPath.isEmpty()) {
            started = true;
            startMusic();
        }
    }

    @Override
    public void Update(GameObject parent) {
        // no-op
    }

    @Override
    public void LateUpdate(GameObject parent) {
        // no-op
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // no-op
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // no-op
    }

    // ================================
    //  Public control methods
    // ================================

    /**
     * Resolves a possibly-relative audio path against the music folder.
     * <p>
     * The asset database stores music paths relative to
     * {@code assets/audio/music/}. Bare names like {@code "battle.wav"} are
     * first tried against that subfolder; if the file is not there (legacy
     * scenes referencing root-level WAVs) it falls back to
     * {@code SettingsManager#audioDir} + path. Paths that already contain a
     * separator are used as-is.
     * </p>
     */
    private static String resolveAudioPath(String path) {
        if (path == null || path.isEmpty()) return path;
        if (path.contains("/") || path.contains("\\")) return path;
        // 1. Music subfolder (new default for imported music)
        File musicFile = new File(SettingsManager.audioDir + "music/" + path);
        if (musicFile.exists()) return musicFile.getAbsolutePath();
        // 2. Legacy: root of the audio folder
        return SettingsManager.audioDir + path;
    }

    /** Starts or restarts the music track with the configured settings. */
    public void startMusic() {
        if (musicPath == null || musicPath.isEmpty()) return;
        String resolved = resolveAudioPath(musicPath);
        if (fadeDuration > 0f) {
            AudioManager.playMusicWithFade(resolved, loop, fadeDuration);
        } else {
            AudioManager.playMusic(resolved, loop);
        }
    }

    /** Stops the currently playing music. */
    public void stopMusic() {
        AudioManager.stopMusic();
    }

    /** Pauses the music. */
    public void pauseMusic() {
        AudioManager.pauseMusic();
    }

    /** Resumes the music. */
    public void resumeMusic() {
        AudioManager.resumeMusic();
    }

    // ================================
    //  Ordering defaults
    // ================================

    @Override
    public int getExecutionOrder() {
        return -100; // run early to start music before gameplay scripts
    }

    @Override
    public int getRenderOrder() {
        return 0;
    }
}