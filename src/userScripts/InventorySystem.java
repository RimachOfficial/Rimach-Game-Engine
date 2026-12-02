package userScripts;

import engine.GameObject;
import engine.ScriptObject;

/**
 * Server-authoritative item inventory (Pattern B — custom sync, HealthSystem style).
 * <p>
 * Attach to the player template GameObject in the scene JSON so
 * {@code RemotePlayerFactory.cloneLocalComponents} clones it to remote
 * representations. Pickups / upgrades are validated on the server against the
 * server copy; clients receive the canonical contents via {@code readSyncData}.
 * </p>
 *
 * <p>
 * Only the runtime-changing contents ({@link #items}, {@link #quantities}) are
 * written in {@link #writeSyncData} — the inspector constants ({@link #capacity})
 * are never overwritten by COMPONENT_STATE packets.
 * </p>
 */
public class InventorySystem implements ScriptObject, engine.net.ServerReplicated {

    // ==========================================
    // INSPECTOR CONSTANTS (NOT in custom sync)
    // ==========================================

    /** Maximum number of distinct item stacks (slots). */
    public int capacity = 6;

    // ==========================================
    // RUNTIME CONTENTS (custom-synced)
    // ==========================================

    /** Item IDs per slot; empty slots are "" (readString never returns null). */
    public String[] items = new String[6];

    /** Quantity per slot (parallel array). */
    public int[] quantities = new int[6];

    // Transient runtime helpers.
    private transient int ownerNetId;

    public InventorySystem() {
        for (int i = 0; i < items.length; i++) items[i] = "";
    }

    // ==========================================
    // PUBLIC API
    // ==========================================

    /**
     * Returns true if an existing stack of {@code itemId} can absorb the quantity
     * (merge), or the inventory has fewer than {@link #capacity} occupied slots.
     */
    public boolean canAdd(String itemId) {
        if (itemId == null) return false;
        int usedSlots = 0;
        for (int i = 0; i < items.length; i++) {
            if (items[i].equals(itemId)) return true;       // existing stack — merge
            if (!items[i].isEmpty()) usedSlots++;
        }
        return usedSlots < capacity;
    }

    /**
     * Adds {@code qty} of {@code itemId}. Merges into an existing stack first,
     * then fills an empty slot. Returns false if {@link #capacity} is exceeded.
     */
    public boolean add(String itemId, int qty) {
        if (itemId == null || qty <= 0 || !canAdd(itemId)) return false;

        // Merge into existing stack (allowed regardless of capacity).
        for (int i = 0; i < items.length; i++) {
            if (items[i].equals(itemId)) {
                quantities[i] += qty;
                return true;
            }
        }
        // Fill first empty slot within capacity.
        int limit = Math.min(capacity, items.length);
        for (int i = 0; i < limit; i++) {
            if (items[i].isEmpty()) {
                items[i] = itemId;
                quantities[i] = qty;
                return true;
            }
        }
        return false;
    }

    /**
     * Removes {@code qty} of {@code itemId}. Returns false if insufficient stock.
     * A stack whose quantity drops to 0 becomes an empty slot ("").
     */
    public boolean remove(String itemId, int qty) {
        if (itemId == null || qty <= 0) return false;
        for (int i = 0; i < items.length; i++) {
            if (items[i].equals(itemId)) {
                if (quantities[i] < qty) return false;
                quantities[i] -= qty;
                if (quantities[i] <= 0) {
                    items[i] = "";
                    quantities[i] = 0;
                }
                return true;
            }
        }
        return false;
    }

    /** Returns the total quantity of {@code itemId} across all stacks. */
    public int countOf(String itemId) {
        int total = 0;
        for (int i = 0; i < items.length; i++) {
            if (items[i].equals(itemId)) total += quantities[i];
        }
        return total;
    }

    /**
     * Empties the entire inventory. Called by RespawnManager on player death
     * (design: "They lose carried equipment") and by the extraction manager.
     */
    public void clear() {
        for (int i = 0; i < items.length; i++) {
            items[i] = "";
            quantities[i] = 0;
        }
    }

    // ==========================================
    // SendMessage WRAPPER (TriggerZone integration)
    // ==========================================

    /**
     * Public entry point used by {@code SendMessage("AddItem", itemId, qty)}
     * from pickups / loot triggers.
     */
    public void AddItem(String itemId, int qty) {
        add(itemId, qty);
    }

    // ==========================================
    // CUSTOM SYNC (Pattern B — HealthSystem style)
    // ==========================================

    /**
     * Only runtime contents are transmitted. NOTE: we intentionally do NOT call
     * {@code super.writeSyncData} so inspector constants like {@link #capacity}
     * are never overwritten by COMPONENT_STATE packets.
     */
    @Override
    public void Update(GameObject parent) {
        // Inventory contents are mutated via add()/remove() — no per-frame logic.
    }

    @Override
    public void writeSyncData(engine.net.PacketBuffer buf) {
        buf.writeInt(items.length);
        for (String s : items) buf.writeString(s == null ? "" : s);
        for (int q : quantities) buf.writeInt(q);
    }

    @Override
    public void readSyncData(engine.net.PacketBuffer buf) {
        int n = buf.readInt();
        items = new String[n];
        quantities = new int[n];
        for (int i = 0; i < n; i++) items[i] = buf.readString();
        for (int i = 0; i < n; i++) quantities[i] = buf.readInt();
    }

    @Override
    public int getExecutionOrder() { return -6; }

    @Override
    public int getRenderOrder() { return 20; }   // HUD on top
}