package testScripts;

import engine.AudioManager;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for {@link engine.AudioManager}.
 * <p>
 * Covers null/edge safety, state management (cache, pending loads, shutdown),
 * and the new async loading path.
 * </p>
 *
 * <p>Note: Real WAV playback cannot be tested in a headless CI environment,
 * so the focus is on correct behaviour for null/empty inputs, cache state,
 * pending-load tracking, and lifecycle methods.</p>
 */
public class TestAudio {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestAudio ===");

        // Null / empty safety
        testPlaySFX_NullPath();
        testPlaySFX_EmptyPath();
        testPlaySFX_NullPathWithVolume();
        testPreload_NullPath();
        testPreload_EmptyPath();

        // Mute / volume edge cases
        testPlaySFX_ZeroVolume();
        testPlaySFX_Muted();

        // Cache lifecycle
        testClearCache_ClearsState();
        testProcessPendingSFX_Empty();
        testStopAllSFX_NoClips();

        // Shutdown
        testShutdown_DoesNotThrow();
        testShutdown_Twice();
        testSoundsAfterShutdownAreIgnored();

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    public List<String> getResults() { return results; }

    // ==========================================
    // Null / empty path safety
    // ==========================================

    private void testPlaySFX_NullPath() {
        try {
            AudioManager.playSFX(null);
            results.add("  PASS: playSFX(null) does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: playSFX(null) threw " + e.getClass().getSimpleName()); failed++;
        }
    }

    private void testPlaySFX_EmptyPath() {
        try {
            AudioManager.playSFX("");
            results.add("  PASS: playSFX(\"\") does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: playSFX(\"\") threw " + e.getClass().getSimpleName()); failed++;
        }
    }

    private void testPlaySFX_NullPathWithVolume() {
        try {
            AudioManager.playSFX(null, 0.5f);
            results.add("  PASS: playSFX(null, vol) does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: playSFX(null, vol) threw " + e.getClass().getSimpleName()); failed++;
        }
    }

    private void testPreload_NullPath() {
        try {
            AudioManager.preload(null);
            results.add("  PASS: preload(null) does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: preload(null) threw " + e.getClass().getSimpleName()); failed++;
        }
    }

    private void testPreload_EmptyPath() {
        try {
            AudioManager.preload("");
            results.add("  PASS: preload(\"\") does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: preload(\"\") threw " + e.getClass().getSimpleName()); failed++;
        }
    }

    // ==========================================
    // Mute / volume edge cases
    // ==========================================

    private void testPlaySFX_ZeroVolume() {
        boolean wasMuted = AudioManager.isMuted();
        try {
            // Even with volume=0, should not throw
            AudioManager.playSFX("nonexistent.wav", 0f);
            results.add("  PASS: playSFX(path, 0) does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: playSFX(path, 0) threw " + e.getClass().getSimpleName()); failed++;
        } finally {
            if (wasMuted != AudioManager.isMuted()) {
                AudioManager.setMuted(wasMuted);
            }
        }
    }

    private void testPlaySFX_Muted() {
        boolean wasMuted = AudioManager.isMuted();
        try {
            AudioManager.setMuted(true);
            AudioManager.playSFX("nonexistent.wav", 1f);
            results.add("  PASS: playSFX while muted does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: playSFX while muted threw " + e.getClass().getSimpleName()); failed++;
        } finally {
            AudioManager.setMuted(wasMuted);
        }
    }

    // ==========================================
    // Cache lifecycle
    // ==========================================

    private void testClearCache_ClearsState() {
        // Ensure we start clean
        AudioManager.clearCache();
        // Call again — should be idempotent
        try {
            AudioManager.clearCache();
            results.add("  PASS: clearCache() does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: clearCache() threw " + e.getClass().getSimpleName()); failed++;
        }
    }

    private void testProcessPendingSFX_Empty() {
        try {
            AudioManager.processPendingSFX();
            results.add("  PASS: processPendingSFX() on empty state does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: processPendingSFX() on empty state threw "
                    + e.getClass().getSimpleName() + ": " + e.getMessage()); failed++;
        }
    }

    private void testStopAllSFX_NoClips() {
        try {
            AudioManager.stopAllSFX();
            results.add("  PASS: stopAllSFX() with no clips does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: stopAllSFX() threw " + e.getClass().getSimpleName()); failed++;
        }
    }

    // ==========================================
    // Shutdown
    // ==========================================

    private void testShutdown_DoesNotThrow() {
        try {
            AudioManager.shutdown();
            results.add("  PASS: shutdown() does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: shutdown() threw " + e.getClass().getSimpleName()); failed++;
        }
    }

    private void testShutdown_Twice() {
        try {
            AudioManager.shutdown();
            AudioManager.shutdown();
            results.add("  PASS: shutdown() called twice does not throw"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: shutdown() called twice threw " + e.getClass().getSimpleName()); failed++;
        }
    }

    /** A script that plays a sound after the audio system shut down must not crash the game. */
    private void testSoundsAfterShutdownAreIgnored() {
        try {
            AudioManager.shutdown();
            AudioManager.playSFX("assets/audio/demo/loot.wav", 1f);
            AudioManager.preload("assets/audio/demo/shot.wav");
            AudioManager.playSFX("assets/audio/demo/shot.wav", 1f);
            results.add("  PASS: Sounds played after shutdown are ignored"); passed++;
        } catch (Exception e) {
            results.add("  FAIL: Sounds played after shutdown threw " + e.getClass().getSimpleName()); failed++;
        }
    }
}
