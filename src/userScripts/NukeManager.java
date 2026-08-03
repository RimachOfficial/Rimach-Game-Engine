package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Server-authoritative military-base manager (STEP 9 — final stand).
 * <p>
 * Pre-placed synced manager GameObject ({@code netId >= 1000} with
 * {@code syncOverrides: { "userScripts.NukeManager": true }}). Three loot-table
 * TriggerZones fire {@code OnZoneTrigger(zoneId, player)} with the code room
 * ids ({@link #codeZoneA}, {@link #codeZoneB}, {@link #codeZoneC}); each event
 * advances {@link #launchCodeStage} forward (1 → 2 → 3). Once all three codes
 * are found ({@link #codesFound}) the failsafe is <b>armed</b> — the nuke is
 * available but not yet used.
 * </p>
 *
 * <p>
 * <b>Ending semantics (design doc):</b>
 * <ul>
 *   <li><b>Full victory</b> — the team survives the {@link #finalWaveDuration}
 *       final-wave timer with the base intact ({@link #fireFullVictory()}).</li>
 *   <li><b>Pyrrhic ending</b> — the base falls ({@link #onBaseBreached()}) and
 *       any surviving player arms the failsafe ({@link #armFailsafe()}) and
 *       detonates ({@link #detonate()}) → {@code OnPyrrhic}.</li>
 *   <li><b>Total defeat</b> — the base falls and nobody detonates
 *       ({@link #onTotalDefeat()}) → {@code OnTotalDefeat}.</li>
 * </ul>
 * The nuke is a denial ending, never a "GG" — {@code OnLaunch} is emitted only
 * when the player chooses to detonate, and is distinct from {@code OnFullVictory}.
 * </p>
 */
public class NukeManager implements ScriptObject {

    // ==========================================
    // ENDING CONSTANTS
    // ==========================================

    public static final int ENDING_NONE = 0;
    public static final int ENDING_FULL_VICTORY = 1;
    public static final int ENDING_PYRRHIC = 2;
    public static final int ENDING_TOTAL_DEFEAT = 3;

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** True once all 3 launch codes have been collected (failsafe armed). */
    public boolean codesFound = false;

    /** Final-defense countdown seconds. Starts when codesFound flips true. */
    public float launchTimer = 0f;

    /** 0 = none, 1 = code A, 2 = codes A+B, 3 = all codes. Forward-only. */
    public int launchCodeStage = 0;

    /** Duration of the final-defense countdown in seconds. */
    public float countdownSeconds = 120f;

    /** ZoneId of the first code room's TriggerZone. */
    public String codeZoneA = "loot_code_a";

    /** ZoneId of the second code room's TriggerZone. */
    public String codeZoneB = "loot_code_b";

    /** ZoneId of the third code room's TriggerZone. */
    public String codeZoneC = "loot_code_c";

    /** Current ending state (see ENDING_* constants). Synced → HUD/win screen. */
    public int ending = ENDING_NONE;

    /** Final-wave survival duration in seconds. Surviving it = full victory. */
    public float finalWaveDuration = 300f;

    /** True while the final wave (post-extraction) is underway. */
    public boolean finalWaveActive = false;

    /** Seconds remaining in the final wave (synced for HUD). */
    public float finalWaveTimeLeft = 0f;

    /** Extra NightManager waveBudget per second while the countdown runs. */
    public int bonusWavePerSecond = 2;

    /** Cap on NightManager.waveBudget imposed by the escalation hook. */
    public int maxWave = 500;

    /** If true, the final-wave survival timer starts automatically on the first server tick (military-base scene). */
    public boolean autoStartFinalWave = false;

    // ==========================================
    // M9 — DETONATOR ZONE + BASE-BREACH GRACE
    // ==========================================

    /** ZoneId of the detonator TriggerZone (pyrrhic path reachability). */
    public String detonatorZoneId = "detonator";

    /** Seconds after onBaseBreached() before total defeat fires (grace for a survivor to arm+detonate). */
    public float breachGraceSeconds = 30f;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient boolean fired = false;
    private transient boolean finalWaveStarted = false;
    private transient boolean breachAnnounced = false;
    private transient float breachGraceTimer = 0f;
    private transient boolean breachDetected = false;

    // ==========================================
    // MESSAGE HANDLERS (loot-table TriggerZones)
    // ==========================================

    public void OnTrigger(String zoneId) {
        registerCode(zoneId);
        tryDetonator(zoneId);
    }

    public void OnZoneTrigger(String zoneId, GameObject player) {
        registerCode(zoneId);
        tryDetonator(zoneId);
    }

    /** M9 — detonator TriggerZone: a surviving player can arm + detonate (pyrrhic). */
    private void tryDetonator(String zoneId) {
        if (!detonatorZoneId.equals(zoneId)) return;
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (ending != ENDING_NONE) return;
        if (!codesFound) {
            log("NukeManager: detonator locked — launch codes not found.");
            return;
        }
        if (!fired) {
            armFailsafe();
        }
        detonate();
    }

    /** Advances launchCodeStage forward when a code-room zone fires. */
    private void registerCode(String zoneId) {
        int newStage = launchCodeStage;
        if (codeZoneA.equals(zoneId)) {
            newStage = Math.max(newStage, 1);
        } else if (codeZoneB.equals(zoneId)) {
            newStage = Math.max(newStage, 2);
        } else if (codeZoneC.equals(zoneId)) {
            newStage = Math.max(newStage, 3);
        } else {
            return;
        }
        if (newStage == launchCodeStage) return;
        launchCodeStage = newStage;
        log("NukeManager: launch code stage -> " + launchCodeStage + "/3");

        if (launchCodeStage >= 3 && !codesFound) {
            codesFound = true;
            launchTimer = countdownSeconds;
            log("NukeManager: ALL CODES FOUND — failsafe armed. " + countdownSeconds + "s to arm.");
        }
    }

    // ==========================================
    // SERVER LOGIC (countdown + horde escalation hook + final wave)
    // ==========================================

    @Override
    public void FixedUpdate(GameObject parent) {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;  // server-authoritative only

        float delta = EngineContext.getDeltaSec();

        // Auto-start the final wave once on the first server tick (military base).
        if (autoStartFinalWave && !finalWaveStarted && !finalWaveActive && ending == ENDING_NONE) {
            finalWaveStarted = true;
            startFinalWave();
        }

        // Final-wave survival timer (full victory path).
        if (finalWaveActive && ending == ENDING_NONE) {
            finalWaveTimeLeft -= delta;
            if (finalWaveTimeLeft <= 0f) {
                finalWaveTimeLeft = 0f;
                fireFullVictory();
            }
            return;   // final wave is its own state — no failsafe countdown in parallel
        }

        // M9 — base-breach grace: onBaseBreached() armed the failsafe path;
        // if nobody reaches the detonator in time, it becomes total defeat.
        if (breachAnnounced && ending == ENDING_NONE) {
            breachGraceTimer -= delta;
            if (breachGraceTimer <= 0f) {
                onTotalDefeat();   // no survivor detonated in time
            }
            return;
        }

        if (!codesFound || fired || ending != ENDING_NONE) return;

        launchTimer -= delta;

        // Escalating waveBudget hook: the horde swells while the missile spools.
        NightManager nm = findNightManager();
        if (nm != null && nm.waveBudget < maxWave) {
            nm.waveBudget = Math.min(maxWave, nm.waveBudget + (int) (bonusWavePerSecond * delta));
        }

        if (launchTimer <= 0f) {
            launchTimer = 0f;
            // Codes found + countdown expired: failsafe is now permanently armed.
            // It does NOT auto-detonate — a surviving player must arm + detonate.
            log("NukeManager: failsafe fully armed. A surviving player may detonate.");
        }
    }

    // ==========================================
    // ENDING ENTRY POINTS (called by scene listeners / other scripts)
    // ==========================================

    /**
     * Starts the final wave: a survival timer that ends the game in full
     * victory if the team survives. Called by the extraction-complete
     * transition (players arrive at the military base).
     */
    public void startFinalWave() {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (ending != ENDING_NONE) return;
        finalWaveActive = true;
        finalWaveTimeLeft = finalWaveDuration;
        // Every previous enemy type appears together at peak pressure.
        NightManager nm = findNightManager();
        if (nm != null && nm.waveBudget < maxWave) {
            nm.waveBudget = Math.min(maxWave, nm.waveBudget + (int) (bonusWavePerSecond * 10));
        }
        log("NukeManager: FINAL WAVE — survive " + (int) finalWaveDuration + "s for victory.");
    }

    /** Base has fallen — the failsafe becomes the only option (M9). */
    public void onBaseBreached() {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (ending != ENDING_NONE) return;
        if (breachAnnounced) return;
        // If codes were never found, the base falls with no failsafe → total defeat.
        if (!codesFound) {
            ending = ENDING_TOTAL_DEFEAT;
            log("NukeManager: BASE LOST — no failsafe (codes undiscovered). TOTAL DEFEAT.");
            broadcastEnding("OnTotalDefeat");
            return;
        }
        // Failsafe armed but base breached — start the grace timer so a
        // surviving player can still reach the detonator (pyrrhic path).
        breachAnnounced = true;
        breachGraceTimer = breachGraceSeconds;
        log("NukeManager: BASE BREACHED — " + (int) breachGraceSeconds
                + "s for a survivor to reach the detonator.");
    }

    /** A surviving player at the detonator arms the failsafe (begins the countdown to detonation). */
    public void armFailsafe() {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (ending != ENDING_NONE) return;
        if (!codesFound) {
            log("NukeManager: failsafe cannot be armed — launch codes not found.");
            return;
        }
        fired = true;   // arms it — the player has chosen the pyrrhic path
        log("NukeManager: FAILSAFE ARMED by a survivor. Detonation imminent.");
    }

    /** Detonates the nuke (pyrrhic ending). Called after a short arm countdown. */
    public void detonate() {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (ending != ENDING_NONE) return;
        if (!fired) {
            armFailsafe();
            if (!fired) return;
        }
        ending = ENDING_PYRRHIC;
        log("NukeManager: DETONATION — the horde is destroyed, but so is the base and everyone on it.");
        broadcastEnding("OnPyrrhic");
    }

    /** No survivor reaches the detonator after the base falls → total defeat. */
    public void onTotalDefeat() {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (ending != ENDING_NONE) return;
        ending = ENDING_TOTAL_DEFEAT;
        log("NukeManager: TOTAL DEFEAT — the base is overrun and the failsafe is silent.");
        broadcastEnding("OnTotalDefeat");
    }

    /** Full victory — the final wave was survived. */
    public void fireFullVictory() {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (ending != ENDING_NONE) return;
        ending = ENDING_FULL_VICTORY;
        finalWaveActive = false;
        log("NukeManager: FULL VICTORY — the horde breaks and the base stands.");
        broadcastEnding("OnFullVictory");
    }

    /** Fires a named message on the manager's GameObject so HUD/win-state listeners react. */
    private void broadcastEnding(String message) {
        if (EngineContext.getActiveScene() == null) return;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            if (go.GetComponent(NukeManager.class) != null) {
                go.SendMessage(message);
                return;
            }
        }
    }

    private NightManager findNightManager() {
        if (EngineContext.getActiveScene() == null) return null;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            NightManager nm = go.GetComponent(NightManager.class);
            if (nm != null) return nm;
        }
        return null;
    }

    /** Safe console logging that never throws in headless tests. */
    private static void log(String msg) {
        try {
            main.ConsolePanel.writeLine(msg);
        } catch (Exception ignored) {
            // Headless tests / CLI — no Swing console.
        }
    }

    @Override
    public void Update(GameObject parent) {
        // Countdown runs in FixedUpdate (server-authoritative).
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        switch (ending) {
            case ENDING_FULL_VICTORY:
                g2.setColor(new Color(80, 255, 120));
                g2.drawString("FULL VICTORY", x, y);
                break;
            case ENDING_PYRRHIC:
                g2.setColor(new Color(255, 80, 80));
                g2.drawString("PYRRHIC — NUKED", x, y);
                break;
            case ENDING_TOTAL_DEFEAT:
                g2.setColor(new Color(120, 120, 120));
                g2.drawString("TOTAL DEFEAT", x, y);
                break;
            default:
                if (finalWaveActive) {
                    g2.setColor(new Color(255, 160, 80));
                    g2.drawString("FINAL WAVE " + String.format("%.1f", finalWaveTimeLeft) + "s", x, y);
                } else if (codesFound) {
                    g2.setColor(new Color(255, 80, 80));
                    g2.drawString("FAILSAFE ARMED — detonate at control room", x, y);
                } else {
                    g2.setColor(new Color(255, 220, 120));
                    g2.drawString("CODES " + launchCodeStage + "/3", x, y);
                }
                break;
        }
        g2.setColor(Color.WHITE);
        g2.drawString(codesFound ? "Failsafe ready" : "Find the 3 launch codes", x, y + 14);
    }

    @Override
    public int getExecutionOrder() { return -4; }   // After NightManager (-10), before zones

    @Override
    public int getRenderOrder() { return 0; }
}