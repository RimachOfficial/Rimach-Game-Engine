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
 * Server-authoritative respawn / sacrifice manager (Pattern A).
 * <p>
 * Pre-placed manager GameObject ({@code netId = 1100}, synced). Polls
 * {@code HealthSystem.isDead} on every {@code ClientPlayer_*} each FixedUpdate
 * (works with existing code — {@code HealthSystem.OnDeath()} is private and
 * emits no event). Dead players get a 5-second respawn timer, then are
 * repositioned to the safe spawn point and fully healed.
 * </p>
 *
 * <p>
 * <b>Devil-sacrifice:</b> a TriggerZone at the altar with
 * {@code notifyManagerObject = "RespawnManager"} forwards
 * {@code OnZoneTrigger("altar", player)}. When {@link #sacrificeActive} is true,
 * the sacrificer takes 999 damage (dies) to fully heal and revive all other
 * alive players.
 * </p>
 */
public class RespawnManager implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** Respawn delay in seconds. */
    public int respawnDelay = 5;

    /** Whether the altar is currently accepting a sacrifice. */
    public boolean sacrificeActive = false;

    /** Safe spawn point coordinates for respawns. */
    public int spawnX = 200;
    public int spawnY = 200;

    /** Name of the altar zone (matched against forwarded zoneId). */
    public String altarZoneId = "altar";

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient Map<String, Float> respawnTimers = new HashMap<>();
    private transient Map<String, Boolean> spiritState = new HashMap<>();

    @Override
    public void FixedUpdate(GameObject parent) {
        boolean server = EngineContext.getServerNetwork() != null;
        if (!server) return;   // server-authoritative only

        List<GameObject> players = gatherServerPlayers();
        float delta = EngineContext.getDeltaSec();

        // 1) Death detection: poll HealthSystem.isDead on every player.
        for (GameObject p : players) {
            HealthSystem hs = p.GetComponent(HealthSystem.class);
            if (hs == null) continue;
            String key = p.Get_GameObjectName();
            if (hs.isDead && !spiritState.containsKey(key)) {
                // Mark as spirit + start respawn timer.
                spiritState.put(key, Boolean.TRUE);
                respawnTimers.put(key, (float) respawnDelay);
            }
        }

        // 2) Countdown: reposition + heal when the timer expires.
        List<String> done = new ArrayList<>();
        for (Map.Entry<String, Float> e : respawnTimers.entrySet()) {
            float t = e.getValue() - delta;
            if (t <= 0f) {
                done.add(e.getKey());
            } else {
                respawnTimers.put(e.getKey(), t);
            }
        }
        for (String key : done) {
            GameObject p = findPlayer(players, key);
            if (p != null) {
                p.setGameObject_XPos(spawnX);
                p.setGameObject_YPos(spawnY);
                HealthSystem hs = p.GetComponent(HealthSystem.class);
                if (hs != null) hs.Heal(hs.maxHealth);
                // Note: HealthSystem.Heal does nothing on a dead entity (isAlive false),
                // so we revive first via Revive() to full health.
                if (hs != null && hs.isDead) hs.Revive();
            }
            spiritState.remove(key);
            respawnTimers.remove(key);
        }
    }

    // ==========================================
    // SACRIFICE MECHANIC (TriggerZone integration)
    // ==========================================

    /**
     * Called via {@code SendMessage("OnZoneTrigger", zoneId, player)} from a
     * TriggerZone with {@code notifyManagerObject = "RespawnManager"}.
     */
    public void OnZoneTrigger(String zoneId, GameObject player) {
        if (!sacrificeActive) return;
        if (!altarZoneId.equals(zoneId)) return;
        if (player == null) return;
        if (EngineContext.getServerNetwork() == null) return;   // server-only

        HealthSystem sacrificerHs = player.GetComponent(HealthSystem.class);
        if (sacrificerHs == null || sacrificerHs.isDead) return;

        // Fully heal + revive all OTHER alive players.
        for (GameObject p : gatherServerPlayers()) {
            if (p == player) continue;
            HealthSystem hs = p.GetComponent(HealthSystem.class);
            if (hs != null) {
                if (hs.isDead) hs.Revive();
                else hs.Heal(hs.maxHealth);
            }
            // Cancel any pending respawn timer for the healed player.
            respawnTimers.remove(p.Get_GameObjectName());
            spiritState.remove(p.Get_GameObjectName());
        }

        // The sacrificer dies (consumed by the altar).
        main.ConsolePanel.writeLine("RespawnManager: " + player.Get_GameObjectName() + " sacrificed!");
        sacrificerHs.TakeDamage(999);
        String key = player.Get_GameObjectName();
        spiritState.put(key, Boolean.TRUE);
        respawnTimers.put(key, (float) respawnDelay);
    }

    @Override
    public void Update(GameObject parent) {
        // Death polling lives in FixedUpdate.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Debug overlay of spirit count / sacrifice status (reads synced fields).
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        g2.setColor(sacrificeActive ? new Color(255, 80, 80) : new Color(160, 160, 160));
        g2.drawString(sacrificeActive ? "ALTAR: SACRIFICE READY" : "RespawnManager",
                x, y);
        g2.setColor(Color.WHITE);
        g2.drawString("spirits: " + spiritState.size(), x, y + 14);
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

    private GameObject findPlayer(List<GameObject> players, String name) {
        for (GameObject p : players) {
            if (p.Get_GameObjectName().equals(name)) return p;
        }
        return null;
    }

    @Override
    public int getExecutionOrder() { return 2; }   // After NightManager (-10), after health sync (-5)

    @Override
    public int getRenderOrder() { return 0; }
}