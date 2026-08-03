package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Server-authoritative nuclear-launch manager (STEP 9 — military base).
 * <p>
 * Pre-placed synced manager GameObject ({@code netId >= 1000} with
 * {@code syncOverrides: { "userScripts.NukeManager": true }}). Three loot-table
 * TriggerZones fire {@code OnZoneTrigger(zoneId, player)} with the code room
 * ids ({@link #codeZoneA}, {@link #codeZoneB}, {@link #codeZoneC}); each event
 * advances {@link #launchCodeStage} forward (1 → 2 → 3). Once all three codes
 * are found ({@link #codesFound}) the server starts the {@link #launchTimer}
 * final-defense countdown and hooks NightManager's {@code waveBudget} so the
 * horde escalates while the missile spools up. When the timer expires the
 * manager fires {@code SendMessage("OnLaunch")} + {@code SendMessage("OnWin")}
 * for HUD / win-state listeners.
 * </p>
 *
 * <p>
 * Server-authoritative (Pattern A): all logic lives on the server branch;
 * clients only read the auto-synced {@link #launchCodeStage},
 * {@link #codesFound}, {@link #launchTimer} fields to render the countdown /
 * code progress.
 * </p>
 */
public class NukeManager implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** True once all 3 launch codes have been collected. */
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

    /** Extra NightManager waveBudget per second while the countdown runs. */
    public int bonusWavePerSecond = 2;

    /** Cap on NightManager.waveBudget imposed by the escalation hook. */
    public int maxWave = 500;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient boolean fired = false;

    // ==========================================
    // MESSAGE HANDLERS (loot-table TriggerZones)
    // ==========================================

    public void OnTrigger(String zoneId) {
        registerCode(zoneId);
    }

    public void OnZoneTrigger(String zoneId, GameObject player) {
        registerCode(zoneId);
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
        main.ConsolePanel.writeLine("NukeManager: launch code stage -> " + launchCodeStage + "/3");

        if (launchCodeStage >= 3 && !codesFound) {
            codesFound = true;
            launchTimer = countdownSeconds;
            main.ConsolePanel.writeLine("NukeManager: ALL CODES FOUND — launch countdown " + countdownSeconds + "s");
        }
    }

    // ==========================================
    // SERVER LOGIC (countdown + horde escalation hook)
    // ==========================================

    @Override
    public void FixedUpdate(GameObject parent) {
        if (EngineContext.getServerNetwork() == null) return;  // server-only

        if (!codesFound || fired) return;

        float delta = EngineContext.getDeltaSec();
        launchTimer -= delta;

        // Escalating waveBudget hook: the horde swells while the missile spools.
        NightManager nm = findNightManager();
        if (nm != null && nm.waveBudget < maxWave) {
            nm.waveBudget = Math.min(maxWave, nm.waveBudget + (int) (bonusWavePerSecond * delta));
        }

        if (launchTimer <= 0f) {
            launchTimer = 0f;
            fireLaunch();
        }
    }

    private void fireLaunch() {
        fired = true;
        main.ConsolePanel.writeLine("NukeManager: LAUNCH!");
        if (EngineContext.getActiveScene() != null) {
            for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
                if (go.GetComponent(NukeManager.class) != null) {
                    go.SendMessage("OnLaunch");
                    go.SendMessage("OnWin");
                    return;
                }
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

    @Override
    public void Update(GameObject parent) {
        // Countdown runs in FixedUpdate (server-authoritative).
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        if (codesFound) {
            g2.setColor(new Color(255, 80, 80));
            g2.drawString("LAUNCH " + String.format("%.1f", launchTimer) + "s", x, y);
        } else {
            g2.setColor(new Color(255, 220, 120));
            g2.drawString("CODES " + launchCodeStage + "/3", x, y);
        }
        g2.setColor(Color.WHITE);
        g2.drawString(codesFound ? "Codes found!" : "Find the 3 launch codes", x, y + 14);
    }

    @Override
    public int getExecutionOrder() { return -4; }   // After NightManager (-10), before zones

    @Override
    public int getRenderOrder() { return 0; }
}