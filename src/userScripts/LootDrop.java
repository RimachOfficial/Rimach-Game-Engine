package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Server-authoritative loot drop (STEP 8 — survival loot buildings).
 * <p>
 * Attach to a loot building GameObject together with a {@link TriggerZone}
 * whose {@code notifyManagerObject} points back at this GameObject. The zone
 * forwards {@code OnZoneTrigger(zoneId, player)} to this script, which grants
 * {@link #itemId} × {@link #quantity} to the triggering player's
 * {@link InventorySystem}. Once {@link #looted} the building cannot provide
 * loot again and clients render the sign as depleted (synced boolean).
 * </p>
 *
 * <p>
 * Server-authoritative: the GameObject must carry a {@code NetworkIdentity}
 * with {@code syncOverrides: { "userScripts.TriggerZone": true,
 * "userScripts.LootDrop": true }} so it is skipped on clients and validation
 * only ever happens on the server copy of the inventory.
 * </p>
 */
public class LootDrop implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** Item granted by this drop (e.g. "medicine", "food"). */
    public String itemId = "medicine";

    /** Quantity granted per successful pickup. */
    public int quantity = 1;

    /** True once the drop has been taken — synced so clients hide the sign. */
    public boolean looted = false;

    /** ZoneId this drop listens for (must match the TriggerZone's zoneId). */
    public String zoneId = "";

    // ==========================================
    // MESSAGE HANDLERS (TriggerZone integration)
    // ==========================================

    /** Convenience entry: {@code SendMessage("OnTrigger", zoneId)}. */
    public void OnTrigger(String zoneId) {
        grant(zoneId, null);
    }

    /**
     * TriggerZone {@code notifyManagerObject} forward:
     * {@code OnZoneTrigger(zoneId, player)}. The player reference tells us
     * exactly who to credit the loot to (server branch scans ClientPlayer_*).
     */
    public void OnZoneTrigger(String zoneId, GameObject player) {
        grant(zoneId, player);
    }

    private void grant(String zoneId, GameObject player) {
        if (looted) return;
        if (!this.zoneId.equals(zoneId)) return;
        // Server-authoritative (or standalone, where there is no network).
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;

        GameObject target = player != null ? player : resolveTriggeringPlayer();
        if (target == null) return;
        InventorySystem inv = target.GetComponent(InventorySystem.class);
        if (inv == null) return;
        if (!inv.canAdd(itemId)) return;

        if (inv.add(itemId, quantity)) {
            looted = true;
            main.ConsolePanel.writeLine("LootDrop: " + target.Get_GameObjectName() +
                    " picked up " + quantity + "x " + itemId);
        }
    }

    /** Player discovery — exact EnemyAI pattern. */
    private GameObject resolveTriggeringPlayer() {
        if (EngineContext.getActiveScene() == null) return null;
        if (EngineContext.getServerNetwork() != null) {
            for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
                if (go.Get_GameObjectName().startsWith("ClientPlayer_")) return go;
            }
        }
        return GameObject.Find("Player");
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // Event-driven via OnTrigger / OnZoneTrigger.
    }

    @Override
    public void Update(GameObject parent) {
        // No per-frame logic.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        g2.setColor(looted ? new Color(120, 120, 120) : new Color(255, 255, 0, 160));
        g2.drawString((looted ? "EMPTY" : "LOOT") + " " + itemId + " x" + quantity, x, y + 44);
    }

    @Override
    public int getExecutionOrder() { return 6; }   // After TriggerZone (5) fires messages

    @Override
    public int getRenderOrder() { return 1; }
}