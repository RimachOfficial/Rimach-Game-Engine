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
 * Server-authoritative respawn / "Devil sacrifice" manager (Pattern A).
 * <p>
 * Pre-placed manager GameObject ({@code netId = 1100}, synced). Polls
 * {@code HealthSystem.isDead} on every {@code ClientPlayer_*} each FixedUpdate
 * (works with existing code — {@code HealthSystem.OnDeath()} is private and
 * emits no event).
 * </p>
 *
 * <p>
 * <b>Mechanic N2 — Devil sacrifice (items, not blood):</b> when a player dies
 * they become a "spirit". Spirits do NOT auto-respawn on a timer. To return,
 * a living team-mate (or the spirit's body, if reachable) must walk to the
 * altar TriggerZone and offer items from the shared/sacrificing character's
 * {@link InventorySystem}. The cost is configured via
 * {@link #sacrificeCostMedicine} / {@link #sacrificeCostFood} (any item type
 * works — the altar accepts medicine + food by default, matching the game's
 * five resource types). If the team has no items, the dead player stays dead
 * until dawn — {@link #respawnAtDawn} toggles that behaviour.
 * </p>
 *
 * <p>
 * <b>Death penalty:</b> on death the player's carried inventory is cleared
 * (design doc: "They lose carried equipment"). Their spirit TimerManager
 * schedules a {@link #respawnAtDawn} fallback so early-round deaths don't
 * create permanent spectators before the endgame.
 * </p>
 *
 * <p>
 * <b>Permanent death:</b> when {@link #permanentDeath} is true (set when
 * extraction begins and in the military-base scene) no respawn is possible —
 * the dead player spectates until the match resolves. This is set by
 * {@link ExtractionManager} when extraction becomes active and by the
 * military-base scene JSON.
 * </p>
 */
public class RespawnManager implements ScriptObject {

    /** Draw the altar status text at the manager's position. */
    public boolean showDebug = true;

    /** Name of the player object in a standalone game (no server). */
    public String playerObjectName = "Player";

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** Item cost (medicine) to revive one spirit at the altar. */
    public int sacrificeCostMedicine = 2;

    /** Item cost (food) to revive one spirit at the altar. */
    public int sacrificeCostFood = 2;

    /** Seconds until a dead player comes back at the spawn point; 0 = wait for the altar or dawn. */
    public float respawnDelay = 0f;

    /** Seconds left until the dead player comes back (0 while nobody is waiting; synced for the HUD). */
    public float respawnTimeLeft = 0f;

    /** If true, spirits auto-respawn at the next dawn (no item cost). */
    public boolean respawnAtDawn = true;

    /** If true, no respawns at all (extraction / military-base final stand). */
    public boolean permanentDeath = false;

    /** Safe spawn point coordinates for respawns. */
    public int spawnX = 200;
    public int spawnY = 200;

    /** Name of the altar zone (matched against forwarded zoneId). */
    public String altarZoneId = "altar";

    /** Number of living players currently dead-as-spirits (synced for HUD). */
    public int spiritCount = 0;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient Map<String, Boolean> spiritState = new HashMap<>();

    @Override
    public void FixedUpdate(GameObject parent) {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;   // server-authoritative only (standalone is authority too)

        List<GameObject> players = gatherServerPlayers();

        // 1) Death detection: poll HealthSystem.isDead on every player.
        for (GameObject p : players) {
            HealthSystem hs = p.GetComponent(HealthSystem.class);
            if (hs == null) continue;
            String key = p.Get_GameObjectName();
            if (hs.isDead && !spiritState.containsKey(key)) {
                // Mark as spirit + clear carried inventory (death penalty).
                spiritState.put(key, Boolean.TRUE);
                InventorySystem inv = p.GetComponent(InventorySystem.class);
                if (inv != null) inv.clear();
                ConsolePanelSafe.log("RespawnManager: " + key + " died — inventory lost, spirit awaiting sacrifice.");
                if (respawnDelay > 0f) {
                    respawnTimeLeft = respawnDelay;
                    setDrawn(p, false);   // the body is gone until the player comes back
                }
            }
        }

        // 1b) Timed respawn: back at the spawn point once the countdown runs out
        if (respawnDelay > 0f && respawnTimeLeft > 0f) {
            respawnTimeLeft -= EngineContext.getDeltaSec();
            if (respawnTimeLeft <= 0f) {
                respawnTimeLeft = 0f;
                for (GameObject p : players) {
                    if (!spiritState.containsKey(p.Get_GameObjectName())) continue;
                    HealthSystem hs = p.GetComponent(HealthSystem.class);
                    if (hs != null && hs.isDead) hs.Revive();
                    engine.PlayerSpawning.moveTo(p, spawnX, spawnY);
                    engine.CollisionSystem cs = EngineContext.getCollisionSystem();
                    if (cs != null) cs.syncColliderPosition(p);
                    setDrawn(p, true);
                    ConsolePanelSafe.log("RespawnManager: " + p.Get_GameObjectName() + " is back at the camp.");
                }
            }
        }

        // 2) Prune spirits whose player is no longer dead (revived by altar).
        List<String> aliveSpirits = new ArrayList<>();
        for (String key : spiritState.keySet()) {
            GameObject p = findPlayer(players, key);
            HealthSystem hs = p != null ? p.GetComponent(HealthSystem.class) : null;
            if (hs == null || hs.isDead == false) {
                aliveSpirits.add(key);   // revived → not a spirit anymore
            }
        }
        for (String key : aliveSpirits) {
            spiritState.remove(key);
        }

        spiritCount = spiritState.size();
    }

    // ==========================================
    // SACRIFICE MECHANIC (TriggerZone integration)
    // ==========================================

    /**
     * Called via {@code SendMessage("OnZoneTrigger", zoneId, player)} from a
     * TriggerZone with {@code notifyManagerObject = "RespawnManager"}.
     * {@code player} is the character standing on the altar (may be the spirit
     * itself or a living team-mate offering items).
     */
    public void OnZoneTrigger(String zoneId, GameObject player) {
        if (!altarZoneId.equals(zoneId)) return;
        if (player == null) return;
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;   // server-authoritative only

        if (spiritState.isEmpty()) return;         // no one to revive
        if (permanentDeath) {
            ConsolePanelSafe.log("RespawnManager: altar is silent — sacrifices are no longer accepted.");
            return;
        }

        InventorySystem inv = player.GetComponent(InventorySystem.class);
        if (inv == null) return;

        // A living player offering items must have enough to pay the cost.
        if (inv.countOf("medicine") < sacrificeCostMedicine
                || inv.countOf("food") < sacrificeCostFood) {
            ConsolePanelSafe.log("RespawnManager: not enough items at altar to revive (need "
                    + sacrificeCostMedicine + " medicine + " + sacrificeCostFood + " food).");
            return;
        }

        // Consume the cost from the offering character.
        inv.remove("medicine", sacrificeCostMedicine);
        inv.remove("food", sacrificeCostFood);

        // Revive the oldest spirit (arrival order preserved by HashMap iteration
        // order is not guaranteed — sort deterministically instead).
        GameObject spiritGo = findOldestSpirit();
        if (spiritGo == null) return;

        HealthSystem hs = spiritGo.GetComponent(HealthSystem.class);
        if (hs != null && hs.isDead) {
            hs.Revive();
            hs.Heal(hs.maxHealth);   // full health
        }
        spiritGo.setGameObject_XPos(spawnX);
        spiritGo.setGameObject_YPos(spawnY);

        spiritState.remove(spiritGo.Get_GameObjectName());
        spiritCount = spiritState.size();

        ConsolePanelSafe.log("RespawnManager: " + player.Get_GameObjectName()
                + " offered items — " + spiritGo.Get_GameObjectName() + " revived!");
    }

    /** Finds the spirit whose player GameObject was added first. */
    private GameObject findOldestSpirit() {
        List<GameObject> players = gatherServerPlayers();
        // Scene order is authoritative-enough for "oldest first".
        for (GameObject p : players) {
            if (spiritState.containsKey(p.Get_GameObjectName())) {
                return p;
            }
        }
        return null;
    }

    /** Called by NightManager at dawn — auto-revive spirits without cost. */
    public void onDawn() {
        if (!respawnAtDawn) return;
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (permanentDeath) {
            spiritState.clear();
            spiritCount = 0;
            return;
        }
        List<GameObject> players = gatherServerPlayers();
        int revived = 0;
        for (GameObject p : players) {
            String key = p.Get_GameObjectName();
            if (!spiritState.containsKey(key)) continue;
            HealthSystem hs = p.GetComponent(HealthSystem.class);
            if (hs != null && hs.isDead) {
                hs.Revive();
                hs.Heal(hs.maxHealth);
            }
            p.setGameObject_XPos(spawnX);
            p.setGameObject_YPos(spawnY);
            spiritState.remove(key);
            revived++;
        }
        spiritCount = spiritState.size();
        if (revived > 0) {
            ConsolePanelSafe.log("RespawnManager: dawn — " + revived + " spirit(s) returned.");
        }
    }

    /** Shows or hides a player's sprite (hidden while dead). */
    private static void setDrawn(GameObject player, boolean drawn) {
        components.SpriteComponent sprite = player.GetComponent(components.SpriteComponent.class);
        if (sprite != null) sprite.visible = drawn;
    }

    @Override
    public void Update(GameObject parent) {
        // Death polling lives in FixedUpdate.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!showDebug) return;
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        g2.setColor(permanentDeath ? new Color(80, 80, 80) : new Color(255, 80, 80));
        g2.drawString(permanentDeath ? "NO RESPWANS (final stand)" : "ALTAR: SACRIFICE READY", x, y);
        g2.setColor(Color.WHITE);
        g2.drawString("spirits: " + spiritCount
                + " | cost " + sacrificeCostMedicine + "M/" + sacrificeCostFood + "F", x, y + 14);
    }

    // ==========================================
    // HELPERS
    // ==========================================

    /**
     * The players: every {@code ClientPlayer_*} on a server, or the one
     * {@link #playerObjectName} object in a standalone game.
     */
    private List<GameObject> gatherServerPlayers() {
        List<GameObject> players = new ArrayList<>();
        if (EngineContext.getActiveScene() == null) return players;
        if (EngineContext.getServerNetwork() == null) {
            GameObject p = GameObject.Find(playerObjectName);
            if (p != null) players.add(p);
            return players;
        }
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

    /** Safe console logging that never throws in headless tests. */
    private static final class ConsolePanelSafe {
        static void log(String msg) {
            try {
                main.ConsolePanel.writeLine(msg);
            } catch (Exception ignored) {
                // Headless tests / CLI — no Swing console.
            }
        }
    }

    @Override
    public int getExecutionOrder() { return 2; }   // After NightManager (-10), after health sync (-5)

    @Override
    public int getRenderOrder() { return 0; }
}