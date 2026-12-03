package userScripts;

import components.LightComponent;
import components.UIColliderComponent;
import engine.EngineContext;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.List;

/**
 * Server-authoritative upgrade point (SafeZone base defense) — STEP 15 / M10.
 * <p>
 * A crate/barricade that can be repaired once by spending inventory materials.
 * Receives {@code OnTrigger(zoneId)} from a {@link TriggerZone} of action
 * {@code "upgrade"}. Server-side validation reads the triggering player's
 * {@link InventorySystem} via {@code GetComponent}, removes the required
 * {@link #costMaterials} (M11 — the 5th resource type), and flips the synced
 * {@link #repaired} flag. All clients see the visual change because
 * {@code repaired} is auto-synced.
 * </p>
 *
 * <p>
 * <b>M10 — Real upgrade effects (pure scene-JSON config via {@link #upgradeId}):</b>
 * <ul>
 *   <li>{@code gate_*} — toggles the linked gate GameObject's collider off
 *       (gate opens).</li>
 *   <li>{@code floodlight_*} — sets the linked floodlight GameObject's
 *       {@link LightComponent} intensity to {@link #lightIntensity}.</li>
 *   <li>{@code ammo_station} — refills the manager-level {@code ammoLeft} once.</li>
 *   <li>{@code generator} — refills the manager-level {@code fuelLeft} once.</li>
 *   <li>{@code barbed_wire} — deals {@link #barbDamagePerTick} to overlapping
 *       EnemyAI GameObjects while repaired (server-authoritative; no new packets).</li>
 * </ul>
 * </p>
 *
 * <p>
 * <b>M12 — Upgrades decay.</b> Every repaired upgrade loses one {@link #durability}
 * per night ({@link #onNightEnd}, called by NightManager). When durability hits
 * zero the upgrade breaks (repaired=false) and must be repaired again with more
 * materials — "Every upgrade should delay disaster, not eliminate it".
 * </p>
 */
public class UpgradePoint implements ScriptObject {

    /** Draw the REPAIR / REPAIRED box and label. */
    public boolean showDebug = true;

    /** Animation clips shown while broken and once repaired, if the object has an AnimationComponent. */
    public String brokenClip = "broken";
    public String repairedClip = "repaired";

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** Medicine cost to repair this point (kept for backward compat). */
    public int costMedicine = 0;

    /** Food cost to repair this point (kept for backward compat). */
    public int costFood = 0;

    /** Materials cost to repair this point (M11 — 5th resource type). */
    public int costMaterials = 3;

    /** True once repaired — synced to all clients. */
    public boolean repaired = false;

    /** Identifier for this upgrade point (what it unlocks, e.g. "gate_east"). */
    public String upgradeId = "";

    /** ZoneId of the TriggerZone that feeds into this point. */
    public String zoneId = "";

    // ==========================================
    // M10 — EFFECT CONFIG (scene JSON)
    // ==========================================

    /** Name of the linked GameObject (gate, floodlight) this upgrade drives. */
    public String targetObjectName = "";

    /** Floodlight intensity applied when repaired (floodlight upgrades). */
    public float lightIntensity = 1.0f;

    /** Floodlight radius applied when repaired. <=0 keeps the existing radius. */
    public float lightRadius = 0f;

    /** Barbed-wire damage per FixedUpdate tick to overlapping enemies. */
    public int barbDamagePerTick = 4;

    /** Barbed-wire radius (damage area). */
    public float barbRadius = 60f;

    /** Seconds between barbed-wire damage ticks. */
    public float barbTickInterval = 0.5f;

    // ==========================================
    // M12 — UPGRADE DECAY
    // ==========================================

    /** Nights this upgrade stays repaired before breaking. */
    public int durability = 3;

    /** Current durability (synced so clients show damage state). */
    public int durabilityLeft = 3;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient GameObject parentGo;
    private transient float barbTimer = 0f;
    private transient boolean ammoRefilled = false;
    private transient boolean fuelRefilled = false;

    // ==========================================
    // MESSAGE HANDLER (TriggerZone integration)
    // ==========================================

    /**
     * Called via {@code SendMessage("OnTrigger", zoneId)} from the TriggerZone
     * when a player enters. Server-authoritative.
     */
    public void OnTrigger(String triggeredZoneId) {
        handleTrigger(triggeredZoneId, resolveTriggeringPlayer());
    }

    /**
     * TriggerZone {@code notifyManagerObject} forward — provides the exact
     * triggering player.
     */
    public void OnZoneTrigger(String triggeredZoneId, GameObject player) {
        handleTrigger(triggeredZoneId, player);
    }

    private void handleTrigger(String triggeredZoneId, GameObject player) {
        if (!zoneId.equals(triggeredZoneId)) return; // not ours
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (repaired) return;                        // already repaired
        if (player == null) return;

        InventorySystem inv = player.GetComponent(InventorySystem.class);
        if (inv == null) return;

        // M11 — materials are the primary repair resource.
        if (inv.countOf("materials") < costMaterials) return;
        // Backward-compat legacy costs (0 = not required).
        if (costMedicine > 0 && inv.countOf("medicine") < costMedicine) return;
        if (costFood > 0 && inv.countOf("food") < costFood) return;

        // Consume materials + legacy costs, then mark repaired.
        inv.remove("materials", costMaterials);
        if (costMedicine > 0) inv.remove("medicine", costMedicine);
        if (costFood > 0) inv.remove("food", costFood);
        repaired = true;
        durabilityLeft = durability;
        showClip(repairedClip);
        applyEffects();
        log("UpgradePoint: " + upgradeId + " REPAIRED (" + targetObjectName + ")");
    }

    // ==========================================
    // M10 — EFFECT APPLICATION
    // ==========================================

    private void applyEffects() {
        String id = upgradeId == null ? "" : upgradeId.toLowerCase();

        // Ammo station: refill manager ammo (one-time) — no target needed.
        if (id.startsWith("ammo")) {
            if (!ammoRefilled) {
                NightManager nm = findNightManager();
                if (nm != null) {
                    nm.ammoLeft = Math.max(nm.ammoLeft, 100);
                    ammoRefilled = true;
                    log("UpgradePoint: ammo station refills base ammo.");
                }
            }
        }

        // Generator: refill manager fuel (one-time) — no target needed.
        if (id.startsWith("generator")) {
            if (!fuelRefilled) {
                NightManager nm = findNightManager();
                if (nm != null) {
                    nm.fuelLeft = Math.max(nm.fuelLeft, 100);
                    fuelRefilled = true;
                    log("UpgradePoint: generator refills base fuel.");
                }
            }
        }

        if (targetObjectName == null || targetObjectName.isEmpty()) return;
        GameObject target = findGameObject(targetObjectName);
        if (target == null) {
            log("UpgradePoint: target '" + targetObjectName + "' not found for " + upgradeId);
            return;
        }

        // Gate open: disable the gate's collider (stops blocking movement).
        if (id.startsWith("gate")) {
            target.setGameObject_XPos(-9997);
            target.setGameObject_YPos(-9997);
            log("UpgradePoint: gate " + targetObjectName + " OPEN.");
        }

        // Floodlights: raise the linked light's intensity.
        if (id.startsWith("floodlight")) {
            LightComponent light = target.GetComponent(LightComponent.class);
            if (light != null) {
                light.intensity = Math.max(light.intensity, lightIntensity);
                if (lightRadius > 0f) light.radius = lightRadius;
                log("UpgradePoint: floodlight " + targetObjectName + " ON.");
            }
        }
    }

    // ==========================================
    // M12 — NIGHTLY UPKEEP / DECAY
    // ==========================================

    /**
     * Called by NightManager at the start of each night. Every repaired
     * upgrade loses one durability; at 0 it breaks (delays disaster, never
     * eliminates it).
     */
    public void onNightEnd(NightManager nm) {
        if (!repaired) return;
        durabilityLeft--;
        if (durabilityLeft <= 0) {
            durabilityLeft = 0;
            repaired = false;
            onBreak();
            log("UpgradePoint: " + upgradeId + " COLLAPSED under nightly pressure.");
        }
    }

    /** Reverses the effect when an upgrade breaks. */
    private void onBreak() {
        showClip(brokenClip);
        if (targetObjectName == null || targetObjectName.isEmpty()) return;
        String id = upgradeId == null ? "" : upgradeId.toLowerCase();
        GameObject target = findGameObject(targetObjectName);

        // Gate closes (moves back on-map).
        if (id.startsWith("gate") && target != null) {
            target.setGameObject_XPos(parentGo != null ? parentGo.getGameObject_XPos() : 0);
            target.setGameObject_YPos(parentGo != null ? parentGo.getGameObject_YPos() : 0);
        }
        // Floodlights dim.
        if (id.startsWith("floodlight") && target != null) {
            LightComponent light = target.GetComponent(LightComponent.class);
            if (light != null) {
                light.intensity = Math.min(light.intensity, 0.05f);
            }
        }
        ammoRefilled = false;
        fuelRefilled = false;
    }

    // ==========================================
    // M10 — BARBED WIRE (damages enemies while repaired)
    // ==========================================

    @Override
    public void FixedUpdate(GameObject parent) {
        if (parentGo == null) parentGo = parent;

        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;

        if (!repaired) return;
        String id = upgradeId == null ? "" : upgradeId.toLowerCase();
        if (!id.startsWith("barbed")) return;

        barbTimer -= EngineContext.getDeltaSec();
        if (barbTimer > 0f) return;
        barbTimer = barbTickInterval;

        engine.CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs == null) return;
        List<GameObject> overlapping = cs.getOverlapping(parent);
        for (GameObject other : overlapping) {
            if (other == parent) continue;
            String name = other.Get_GameObjectName();
            if (name != null && (name.startsWith("ZombiePool_") || name.startsWith("DormantPool_"))) {
                other.SendMessage("TakeDamage", barbDamagePerTick);
            }
        }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    /** Plays a clip on this object's AnimationComponent, if it has that clip. */
    private void showClip(String clip) {
        GameObject self = parentGo != null ? parentGo : findSelf();
        if (self == null || clip == null) return;
        components.AnimationComponent anim = self.GetComponent(components.AnimationComponent.class);
        if (anim != null && anim.getClip(clip) != null) anim.play(clip);
    }

    private GameObject findSelf() {
        if (EngineContext.getActiveScene() == null) return null;
        for (GameObject go : EngineContext.getActiveScene().getAllGameObjectsFlat()) {
            if (go.getGameObjectScripts().contains(this)) return parentGo = go;
        }
        return null;
    }

    private GameObject findGameObject(String name) {
        if (EngineContext.getActiveScene() == null) return null;
        for (GameObject go : EngineContext.getActiveScene().getAllGameObjectsFlat()) {
            if (name.equals(go.Get_GameObjectName())) return go;
        }
        return null;
    }

    private NightManager findNightManager() {
        if (EngineContext.getActiveScene() == null) return null;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            NightManager nm = go.GetComponent(NightManager.class);
            if (nm != null) return nm;
        }
        return null;
    }

    // Same discovery rule as TriggerZone: server → ClientPlayer_*, else Player.
    private GameObject resolveTriggeringPlayer() {
        if (EngineContext.getServerNetwork() != null) {
            if (EngineContext.getActiveScene() != null) {
                for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
                    if (go.Get_GameObjectName().startsWith("ClientPlayer_")) {
                        return go;
                    }
                }
            }
            return null;
        }
        return GameObject.Find("Player");
    }

    private static void log(String msg) {
        try {
            main.ConsolePanel.writeLine(msg);
        } catch (Exception ignored) {
            // Headless tests
        }
    }

    @Override
    public void Update(GameObject parent) {
        // Logic is event-driven via OnTrigger.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!showDebug) return;
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        if (repaired) {
            g2.setColor(new Color(60, 200, 60, 120));
            g2.fillRect(x - 15, y - 15, 30, 30);
            g2.setColor(Color.WHITE);
            g2.drawString("REPAIRED (" + durabilityLeft + ")", x - 30, y - 22);
        } else {
            g2.setColor(new Color(200, 120, 60, 120));
            g2.fillRect(x - 15, y - 15, 30, 30);
            g2.setColor(Color.WHITE);
            g2.drawString("REPAIR " + costMaterials + " MAT", x - 30, y - 22);
        }
    }

    @Override
    public int getExecutionOrder() { return 3; }

    @Override
    public int getRenderOrder() { return 2; }
}