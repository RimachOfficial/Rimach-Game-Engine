package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.MathUtils;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Server-authoritative trigger zone (pickup / upgrade / extract).
 * <p>
 * Attach to any GameObject that should react when a player walks within
 * {@link #radius}. On overlap the zone fires {@code player.SendMessage("OnTrigger", zoneId)}
 * which other synced scripts (UpgradePoint, StoryManager, ExtractionManager) receive
 * to validate server-side logic.
 * </p>
 *
 * <p>
 * Runs on the <b>server</b> ({@code syncOverrides: { "userScripts.TriggerZone": true }})
 * so pickups / upgrades are validated authoritatively. Player discovery follows the
 * exact {@code EnemyAI} pattern: in server mode scan {@code ClientPlayer_*}, in
 * standalone mode use {@code GameObject.Find(playerObjectName)}. The synced
 * {@link #active} field lets client-local HUD scripts show / hide the zone highlight.
 * </p>
 */
public class TriggerZone implements ScriptObject {

    /** Draw the zone's circle and label (turn off in a finished game). */
    public boolean showDebug = true;

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** Overlap radius in pixels. */
    public float radius = 40f;

    /** Unique identifier sent with the OnTrigger message (e.g. "pharmacy", "helipad"). */
    public String zoneId = "";

    /** Semantic action: "pickup", "upgrade", "extract", "altar". */
    public String action = "pickup";

    /** Whether the zone is currently enabled. Synced so clients hide the highlight when false. */
    public boolean active = true;

    /** Name of the standalone player object (ignored in server mode). */
    public String playerObjectName = "Player";

    /** Minimum seconds between fires while the player keeps standing inside. */
    public float fireCooldown = 0.5f;

    /**
     * Optional manager GameObject name (e.g. "RespawnManager"). When non-empty,
     * the zone ALSO forwards {@code OnZoneTrigger(zoneId, player)} to that
     * manager so it knows exactly which player triggered (used by the altar /
     * sacrifice mechanic).
     */
    public String notifyManagerObject = "";

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient float fireTimer = 0f;
    private transient boolean playerInside = false;

    @Override
    public void FixedUpdate(GameObject parent) {
        // All overlap queries MUST live in FixedUpdate (colliders registered in
        // EarlyUpdate, movement happens in FixedUpdate) per engine contract.
        if (!active) {
            playerInside = false;
            return;
        }

        fireTimer -= EngineContext.getDeltaSec();

        List<GameObject> players = gatherPlayers();
        boolean anyInside = false;
        for (GameObject p : players) {
            if (MathUtils.distance(parent, p) < radius) {
                anyInside = true;
                // Edge-trigger: fire once on entry, then only after cooldown so
                // zones don't drain inventory every tick while the player lingers.
                if (!playerInside && fireTimer <= 0f) {
                    fireTimer = fireCooldown;
                    p.SendMessage("OnTrigger", zoneId);
                    if (!notifyManagerObject.isEmpty()) {
                        GameObject mgr = GameObject.Find(notifyManagerObject);
                        if (mgr != null) {
                            mgr.SendMessage("OnZoneTrigger", zoneId, p);
                        }
                    }
                }
            }
        }
        playerInside = anyInside;
    }

    @Override
    public void Update(GameObject parent) {
        // Gameplay reactions to overlap run in the receiving scripts.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Client-local HUD / editor highlight — reads the synced `active` field.
        if (!active || !showDebug) return;
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        int r = (int) radius;
        g2.setColor(new Color(255, 255, 0, 40));
        g2.fillOval(x - r, y - r, r * 2, r * 2);
        g2.setColor(new Color(255, 255, 0, 160));
        g2.drawOval(x - r, y - r, r * 2, r * 2);
        g2.drawString(action + " (" + zoneId + ")", x - 20, y - r - 4);
    }

    // ==========================================
    // PLAYER DISCOVERY (EnemyAI pattern)
    // ==========================================

    private List<GameObject> gatherPlayers() {
        List<GameObject> players = new ArrayList<>();
        if (EngineContext.getServerNetwork() != null) {
            // Server mode: scan all remote players (ClientPlayer_N).
            if (EngineContext.getActiveScene() != null) {
                for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
                    if (go.Get_GameObjectName().startsWith("ClientPlayer_")) {
                        players.add(go);
                    }
                }
            }
        } else {
            // Client / standalone mode: find player by name.
            GameObject p = GameObject.Find(playerObjectName);
            if (p != null) players.add(p);
        }
        return players;
    }

    @Override
    public int getExecutionOrder() { return 5; }   // After players have moved

    @Override
    public int getRenderOrder() { return 1; }      // Subtle world-space highlight
}
