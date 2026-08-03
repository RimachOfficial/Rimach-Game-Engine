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
 * one-at-a-time (oldest first). On board the player is marked extracted
 * ({@code SendMessage("OnExtracted")}) and moved off-map; when
 * {@link #boardedCount} reaches {@link #totalPlayers} the manager fires
 * {@code SendMessage("OnWin")} on the manager's GameObject for a HUD/win-state
 * listener.
 * </p>
 */
public class ExtractionManager implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** True while extraction is possible (gated by StoryManager stage 4). */
    public boolean extractionActive = false;

    /** Number of players that have boarded the helipad. */
    public int boardedCount = 0;

    /** Total players that must board for the win. */
    public int totalPlayers = 1;

    /** ZoneId of the helipad TriggerZone. */
    public String helipadZoneId = "helipad";

    /** Off-map coordinates where extracted players are moved. */
    public int offMapX = -9998;
    public int offMapY = -9998;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    /** Track which players have already boarded (by GameObject name). */
    private transient Map<String, Boolean> boarded = new HashMap<>();

    // ==========================================
    // MESSAGE HANDLER (TriggerZone integration)
    // ==========================================

    /**
     * Called via {@code SendMessage("OnTrigger", zoneId)} from the helipad
     * TriggerZone. Server-authoritative: only boards non-boarders, then checks
     * for the win condition.
     */
    public void OnTrigger(String zoneId) {
        handleTrigger(zoneId);
    }

    /**
     * TriggerZone {@code notifyManagerObject} forward — the helipad zone can
     * notify this manager directly without the player needing an OnTrigger
     * receiver script.
     */
    public void OnZoneTrigger(String zoneId, GameObject player) {
        handleTrigger(zoneId);
    }

    private void handleTrigger(String zoneId) {
        if (!extractionActive) return;
        if (!helipadZoneId.equals(zoneId)) return;
        if (EngineContext.getServerNetwork() == null) return;   // server-only

        for (GameObject p : gatherServerPlayers()) {
            String key = p.Get_GameObjectName();
            if (boarded.containsKey(key)) continue;   // each player boards once

            // Board this player: mark + move off-map + notify.
            boarded.put(key, Boolean.TRUE);
            boardedCount++;
            p.SendMessage("OnExtracted");
            p.setGameObject_XPos(offMapX);
            p.setGameObject_YPos(offMapY);

            main.ConsolePanel.writeLine("ExtractionManager: " + key + " boarded (" +
                    boardedCount + "/" + totalPlayers + ")");

            if (boardedCount >= totalPlayers) {
                sendWin();
            }
            return;   // one-at-a-time
        }
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // Event-driven via OnTrigger.
    }

    @Override
    public void Update(GameObject parent) {
        // No per-frame logic.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        g2.setColor(extractionActive ? new Color(80, 255, 120) : new Color(160, 160, 160));
        g2.drawString(extractionActive ? "EXTRACTION READY" : "Extraction (locked)",
                x, y);
        g2.setColor(Color.WHITE);
        g2.drawString("boarded " + boardedCount + "/" + totalPlayers, x, y + 14);
    }

    // ==========================================
    // HELPERS
    // ==========================================

    /** Fires the win message on every script attached to the helipad manager object. */
    private void sendWin() {
        // Find our own GameObject by name so HUD scripts can hook OnWin.
        if (EngineContext.getActiveScene() == null) return;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            if (go.GetComponent(ExtractionManager.class) != null) {
                go.SendMessage("OnWin");
                return;
            }
        }
    }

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

    @Override
    public int getExecutionOrder() { return 4; }   // After StoryManager, after zones

    @Override
    public int getRenderOrder() { return 0; }
}