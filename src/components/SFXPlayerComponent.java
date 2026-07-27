package components;

import engine.AudioManager;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Graphics2D;
import main.SettingsManager;

/**
 * Native component that plays a configurable SFX from the inspector.
 * <p>
 * Set {@link #trigger} to {@code true} from another script to fire the sound.
 * The trigger auto-resets after playing so it can be pulsed repeatedly.
 * </p>
 *
 * <h3>Inspector Fields</h3>
 * <ul>
 *   <li>{@code sfxPath} — path to a WAV file (browse button in editor)</li>
 *   <li>{@code volume} — local volume 0.0–1.0</li>
 *   <li>{@code trigger} — write {@code true} to play; auto-resets to {@code false}</li>
 * </ul>
 */
public class SFXPlayerComponent implements ScriptObject {

    /** Path to the WAV file, relative to project root. */
    public String sfxPath = "";

    /** Local volume scale (0.0–1.0). */
    public float volume = 1.0f;

    /**
     * Set to {@code true} to play the SFX once. Auto-resets to {@code false}
     * after firing so it can be used as a one-shot trigger.
     */
    public transient boolean trigger = false;

    /** Prevents re-triggering in the same tick. */
    private transient boolean consumed = false;

    /**
     * Resolves a possibly-relative audio path against {@link SettingsManager#audioDir}.
     */
    private static String resolveAudioPath(String path) {
        if (path == null || path.isEmpty()) return path;
        // If it already has a directory separator, assume it's an absolute or already-resolved path.
        if (path.contains("/") || path.contains("\\")) return path;
        return SettingsManager.audioDir + path;
    }

    /** Plays the configured SFX immediately (used by the inspector Play button). */
    public void playNow() {
        if (sfxPath != null && !sfxPath.isEmpty()) {
            AudioManager.playSFXNow(resolveAudioPath(sfxPath), volume);
        }
    }

    @Override
    public void EarlyUpdate(GameObject parent) {
        // Fire on rising edge of trigger
        if (trigger && !consumed) {
            if (sfxPath != null && !sfxPath.isEmpty()) {
                AudioManager.playSFX(resolveAudioPath(sfxPath), volume);
            }
            trigger = false;
            consumed = true;
        } else if (!trigger) {
            consumed = false; // reset edge detector when trigger goes low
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
    //  Ordering defaults
    // ================================

    @Override
    public int getExecutionOrder() {
        return 0;
    }

    @Override
    public int getRenderOrder() {
        return 0;
    }
}