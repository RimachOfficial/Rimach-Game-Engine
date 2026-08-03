package userScripts;

import engine.GameObject;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Server-authoritative upgrade point (SafeZone base defense).
 * <p>
 * A crate/barricade that can be repaired once by spending inventory materials.
 * Receives {@code OnTrigger(zoneId)} from a {@link TriggerZone} of action
 * {@code "upgrade"}. Server-side validation reads the triggering player's
 * {@link InventorySystem} via {@code GetComponent}, removes the required
 * materials, and flips the synced {@link #repaired} flag — all clients see the
 * visual change + gate open because {@code repaired} is auto-synced.
 * </p>
 */
public class UpgradePoint implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** Medicine cost to repair this point. */
    public int costMedicine = 2;

    /** Food cost to repair this point. */
    public int costFood = 2;

    /** True once repaired — synced to all clients (gate opens, visual change). */
    public boolean repaired = false;

    /** Identifier for this upgrade point (what it unlocks, e.g. "gate_east"). */
    public String upgradeId = "";

    /** ZoneId of the TriggerZone that feeds into this point. */
    public String zoneId = "";

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient GameObject parentGo;

    // ==========================================
    // MESSAGE HANDLER (TriggerZone integration)
    // ==========================================

    /**
     * Called via {@code SendMessage("OnTrigger", zoneId)} from the TriggerZone
     * when a player enters. TriggerZone only fires on the server (or in
     * standalone mode), so validation here is inherently authoritative;
     * clients merely reflect the synced {@link #repaired} state.
     */
    public void OnTrigger(String triggeredZoneId) {
        handleTrigger(triggeredZoneId, resolveTriggeringPlayer());
    }

    /**
     * TriggerZone {@code notifyManagerObject} forward — provides the exact
     * triggering player, so no scene-wide discovery is needed.
     */
    public void OnZoneTrigger(String triggeredZoneId, GameObject player) {
        handleTrigger(triggeredZoneId, player);
    }

    private void handleTrigger(String triggeredZoneId, GameObject player) {
        if (repaired) return;                        // already repaired
        if (!zoneId.equals(triggeredZoneId)) return; // not ours
        if (player == null) return;

        InventorySystem inv = player.GetComponent(InventorySystem.class);
        if (inv == null) return;
        if (inv.countOf("medicine") < costMedicine) return;
        if (inv.countOf("food") < costFood) return;

        // Consume materials and mark repaired (synced → all clients see it).
        inv.remove("medicine", costMedicine);
        inv.remove("food", costFood);
        repaired = true;
    }

    // Same discovery rule as TriggerZone: server → ClientPlayer_*, else Player.
    private GameObject resolveTriggeringPlayer() {
        if (engine.EngineContext.getServerNetwork() != null) {
            if (engine.EngineContext.getActiveScene() != null) {
                for (GameObject go : engine.EngineContext.getActiveScene().GetGameObjects()) {
                    if (go.Get_GameObjectName().startsWith("ClientPlayer_")) {
                        return go;
                    }
                }
            }
            return null;
        }
        return GameObject.Find("Player");
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        if (parentGo == null) parentGo = parent;
    }

    @Override
    public void Update(GameObject parent) {
        // Logic is event-driven via OnTrigger.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Visual state — reads synced `repaired` so it works on clients.
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        if (repaired) {
            g2.setColor(new Color(60, 200, 60, 120));
            g2.fillRect(x - 15, y - 15, 30, 30);
            g2.setColor(Color.WHITE);
            g2.drawString("REPAIRED", x - 20, y - 22);
        } else {
            g2.setColor(new Color(200, 120, 60, 120));
            g2.fillRect(x - 15, y - 15, 30, 30);
            g2.setColor(Color.WHITE);
            g2.drawString("REPAIR " + costMedicine + "M/" + costFood + "F", x - 30, y - 22);
        }
    }

    @Override
    public int getExecutionOrder() { return 3; }   // After inventory sync, before render

    @Override
    public int getRenderOrder() { return 2; }
}