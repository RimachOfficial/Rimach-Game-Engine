package userScripts;

import engine.GameObject;
import engine.ScriptObject;
import engine.EngineContext;
import engine.LightSystem;

/**
 * Client-local visual driver for the day/night light level.
 * <p>
 * Unlike the old sine-wave version, this script no longer owns the gameplay
 * clock. {@link NightManager} is the single authority for the phase machine
 * (DAY → WARNING → NIGHT → RECOVERY); this script simply maps
 * {@link NightManager#phase} / {@link NightManager#timeLeft} to
 * {@link LightSystem#setAmbientLevel(float)} so lighting always matches the
 * server gameplay state.
 * </p>
 *
 * <ul>
 *   <li>DAY — full daylight ({@code ambient = 1.0})</li>
 *   <li>WARNING — smooth dusk gradient from 1.0 down to night level</li>
 *   <li>NIGHT — near pitch-black ({@code ambient ≈ 0.08}) so lights matter</li>
 *   <li>RECOVERY (DAWN) — smooth dawn gradient back toward 1.0</li>
 * </ul>
 *
 * <p>
 * Runs on every machine (server + clients) because it is idempotent — it only
 * reads the synced NightManager fields and writes the global LightSystem.
 * </p>
 */
public class DayNightCycle implements ScriptObject {

    // ==========================================
    // INSPECTOR FIELDS
    // ==========================================

    /** Night ambient level (0.0 = pitch black). */
    public float nightAmbient = 0.08f;

    /** Dusk/dawn interpolation speed (fraction of the dusk/dawn span per second). */
    public float transitionSpeed = 0.4f;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient float currentAmbient = 1.0f;
    private transient float lastPhase = NightManager.PHASE_DAY;
    private transient float lastTimeLeft = -1f;

    @Override
    public void Update(GameObject parent) {
        float target;
        NightManager nm = findNightManager();
        if (nm == null) {
            // No NightManager — keep full daylight (safe fallback).
            target = 1.0f;
            currentAmbient = 1.0f;
            LightSystem.setAmbientLevel(currentAmbient);
            return;
        }

        switch (nm.phase) {
            case NightManager.PHASE_DAY:
                target = 1.0f;
                break;
            case NightManager.PHASE_WARNING:
                // Dusk: interpolate from the day level down to night level over
                // the course of the warning phase (clamped to a reasonable span).
                target = nightAmbient
                        + (1.0f - nightAmbient) * Math.max(0f, Math.min(1f,
                            nm.timeLeft / Math.max(1f, nm.warningLength)));
                break;
            case NightManager.PHASE_NIGHT:
                target = nightAmbient;
                break;
            case NightManager.PHASE_RECOVERY:
                // Dawn: interpolate from night level up to day level.
                target = nightAmbient
                        + (1.0f - nightAmbient) * (1f - Math.max(0f, Math.min(1f,
                            nm.timeLeft / Math.max(1f, nm.recoveryLength))));
                break;
            default:
                target = 1.0f;
                break;
        }

        // Phase changes snap immediately; continuous phases smooth toward target.
        if (nm.phase != lastPhase) {
            lastPhase = nm.phase;
            currentAmbient = target;
        } else {
            // Smooth interpolation so the light level eases into the target.
            float dt = EngineContext.getDeltaSec();
            float t = Math.min(1f, dt * transitionSpeed);
            currentAmbient += (target - currentAmbient) * t;
        }

        // If the timer is running backwards (server progressed), follow it.
        if (nm.timeLeft < lastTimeLeft && nm.phase == NightManager.PHASE_WARNING
                || nm.phase == NightManager.PHASE_RECOVERY) {
            currentAmbient = target;
        }
        lastTimeLeft = nm.timeLeft;

        LightSystem.setAmbientLevel(currentAmbient);
    }

    /** Finds the NightManager anywhere in the scene. */
    private NightManager findNightManager() {
        if (EngineContext.getActiveScene() == null) return null;
        for (GameObject go : EngineContext.getActiveScene().getAllGameObjectsFlat()) {
            NightManager nm = go.GetComponent(NightManager.class);
            if (nm != null) return nm;
        }
        return null;
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // No physics — lighting is a visual concern handled in Update.
    }

    @Override
    public int getExecutionOrder() { return 100; }   // After NightManager (-10) and other game logic

    @Override
    public int getRenderOrder() { return 0; }
}