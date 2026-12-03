package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-authoritative extraction manager (Pattern A).
 * <p>
 * Pre-placed synced manager GameObject. A TriggerZone at the helipad
 * ({@code action = "extract"}) fires {@code OnTrigger("helipad")}. Players board
 * one-at-a-time: each trigger boards the oldest non-boarder and starts a
 * per-player {@link #boardSeconds} timer during which that player cannot fight
 * (modeled here by marking them "boarding" — a HUD reads the synced
 * {@link #boardingName} to show the countdown). When {@link #boardedCount}
 * reaches the 50% threshold ({@code ceil(totalPlayers * extractionThreshold)})
 * the manager fires {@code SendMessage("OnExtractionComplete")} with the result
 * on the manager's GameObject; the scene's win/loss listener resolves the
 * transition to the military base or the operational-loss ending.
 * </p>
 *
 * <p>
 * <b>Death is permanent once extraction begins:</b> on the first board the
 * manager flips {@link RespawnManager#permanentDeath} so no respawns are
 * possible during the extraction sequence (design doc).
 * </p>
 */
public class ExtractionManager implements ScriptObject {

    /** Draw the extraction status text at the manager's position. */
    public boolean showDebug = true;

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** True while extraction is possible (gated by StoryManager stage 3). */
    public boolean extractionActive = false;

    /** Number of players that have boarded the helipad. */
    public int boardedCount = 0;

    /** Total players that must board for the win. */
    public int totalPlayers = 1;

    /** Fraction of the team that must escape to proceed (design: 0.5). */
    public float extractionThreshold = 0.5f;

    /** Seconds a player must stay on the pad to complete boarding. */
    public float boardSeconds = 4.0f;

    /** ZoneId of the helipad TriggerZone. */
    public String helipadZoneId = "helipad";

    /** Off-map coordinates where extracted players are moved. */
    public int offMapX = -9998;
    public int offMapY = -9998;

    /** Synced name of the player currently boarding (for HUD countdown). */
    public String boardingName = "";

    /** Synced countdown for the current boarding player (0 = none). */
    public float boardTimeLeft = 0f;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    /** Track which players have already boarded (by GameObject name). */
    private transient Map<String, Boolean> boarded = new HashMap<>();

    /** Player GameObject currently standing on the pad (boarding). */
    private transient GameObject boardingPlayer;

    /** Whether the manager has resolved already (win or loss). */
    private transient boolean resolved = false;

    @Override
    public void FixedUpdate(GameObject parent) {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (!extractionActive || resolved) return;

        // Advance the boarding timer for the current player.
        if (boardingPlayer == null) {
            boardingName = "";
            boardTimeLeft = 0f;
            return;
        }

        // Verify the boarding player is still alive (death interrupts boarding).
        HealthSystem hs = boardingPlayer.GetComponent(HealthSystem.class);
        if (hs != null && hs.isDead) {
            boardingName = "";
            boardTimeLeft = 0f;
            boardingPlayer = null;
            return;
        }

        boardTimeLeft -= EngineContext.getDeltaSec();
        if (boardTimeLeft <= 0f) {
            completeBoarding(boardingPlayer);
            boardingPlayer = null;
            boardingName = "";
            boardTimeLeft = 0f;
        }
    }

    // ==========================================
    // MESSAGE HANDLERS (TriggerZone integration)
    // ==========================================

    /**
     * Called via {@code SendMessage("OnTrigger", zoneId)} from the helipad
     * TriggerZone. Server-authoritative: starts boarding the oldest non-boarder.
     */
    public void OnTrigger(String zoneId) {
        handleTrigger(zoneId);
    }

    /**
     * TriggerZone {@code notifyManagerObject} forward — provides the exact
     * player standing on the pad.
     */
    public void OnZoneTrigger(String zoneId, GameObject player) {
        handleTrigger(zoneId, player);
    }

    private void handleTrigger(String zoneId) {
        handleTrigger(zoneId, null);
    }

    private void handleTrigger(String zoneId, GameObject player) {
        if (!extractionActive) return;
        if (!helipadZoneId.equals(zoneId)) return;
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;                       // server-authoritative only
        if (resolved) return;

        // If someone is already boarding, ignore (one-at-a-time).
        if (boardingPlayer != null) return;

        List<GameObject> players = gatherServerPlayers();
        GameObject target = player;
        if (target == null) {
            // Oldest non-boarder first (scene order).
            for (GameObject p : players) {
                if (!boarded.containsKey(p.Get_GameObjectName())) {
                    target = p;
                    break;
                }
            }
        }
        if (target == null) return;
        String key = target.Get_GameObjectName();
        if (boarded.containsKey(key)) return;       // already boarded

        // Health gate: dead players cannot board.
        HealthSystem hs = target.GetComponent(HealthSystem.class);
        if (hs != null && hs.isDead) return;

        // Begin boarding. Death becomes permanent from the moment extraction starts.
        setPermanentDeath();

        boardingPlayer = target;
        boardingName = key;
        boardTimeLeft = boardSeconds;
        log("ExtractionManager: " + key + " boarding (" + (int) boardTimeLeft + "s)");
    }

    /** Flips RespawnManager.permanentDeath so no respawns are possible during extraction. */
    private void setPermanentDeath() {
        if (EngineContext.getActiveScene() == null) return;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            RespawnManager rm = go.GetComponent(RespawnManager.class);
            if (rm != null) {
                rm.permanentDeath = true;
                log("ExtractionManager: respawns disabled (permanent death during extraction)");
                return;
            }
        }
    }

    /** Finishes boarding for a player: mark extracted, move off-map, check threshold. */
    private void completeBoarding(GameObject p) {
        if (p == null) return;
        String key = p.Get_GameObjectName();
        if (boarded.containsKey(key)) return;

        boarded.put(key, Boolean.TRUE);
        boardedCount++;
        p.SendMessage("OnExtracted");
        p.setGameObject_XPos(offMapX);
        p.setGameObject_YPos(offMapY);

        log("ExtractionManager: " + key + " extracted (" + boardedCount + "/" + totalPlayers + ")");

        int required = (int) Math.ceil(totalPlayers * extractionThreshold);
        if (boardedCount >= required) {
            resolved = true;
            sendResult(true);   // ≥ threshold → military base / victory path
        }
    }

    /** Called when the team fails extraction (no threshold met, e.g. all dead). */
    public void onExtractionFailed() {
        if (resolved) return;
        resolved = true;
        sendResult(false);   // operational loss
    }

    private void sendResult(boolean success) {
        // Fires OnExtractionComplete with a String arg "win" or "loss" on every
        // script attached to the manager's GameObject so a HUD/win-state
        // listener can react (show ending screen, load military base, etc.).
        if (EngineContext.getActiveScene() == null) return;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            if (go.GetComponent(ExtractionManager.class) != null) {
                go.SendMessage("OnExtractionComplete", success ? "win" : "loss");
                return;
            }
        }
    }

    @Override
    public void Update(GameObject parent) {
        // Boarding timer lives in FixedUpdate.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!showDebug) return;
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        g2.setColor(extractionActive ? new Color(80, 255, 120) : new Color(160, 160, 160));
        g2.drawString(extractionActive ? "EXTRACTION READY" : "Extraction (locked)",
                x, y);
        g2.setColor(Color.WHITE);
        int required = (int) Math.ceil(totalPlayers * extractionThreshold);
        g2.drawString("boarded " + boardedCount + "/" + required, x, y + 14);
        if (!boardingName.isEmpty()) {
            g2.setColor(Color.YELLOW);
            g2.drawString(boardingName + " boarding " + String.format("%.1f", boardTimeLeft) + "s",
                    x, y + 28);
        }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private List<GameObject> gatherServerPlayers() {
        List<GameObject> players = new ArrayList<>();
        if (EngineContext.getActiveScene() == null) return players;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            if (go.Get_GameObjectName().startsWith("ClientPlayer_")) {
                players.add(go);
            }
        }
        return players;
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
    public int getExecutionOrder() { return 4; }   // After StoryManager, after zones

    @Override
    public int getRenderOrder() { return 0; }
}