package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.ScriptObject;
import engine.MathUtils;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Server-authoritative day/night + horde-manager (Pattern A — EnemyAI style).
 * <p>
 * Pre-placed manager GameObject ({@code netId = 1000},
 * {@code syncOverrides: { "userScripts.NightManager": true }}). Runs only on the
 * server; the synced primitive fields ({@link #isNight}, {@link #timeLeft},
 * {@link #currentNight}, {@link #waveBudget}, {@link #fuelLeft}, {@link #ammoLeft})
 * flow to clients via COMPONENT_STATE so client HUDs render "Night X" etc.
 * </p>
 *
 * <p>
 * <b>Spawn pool design (no new network code):</b> the scene pre-places
 * {@code ZombiePool_01..50} as inactive hidden GameObjects off-map (x=-9999),
 * each already carrying {@code NetworkIdentity} (netId 1001..1050) +
 * {@code EnemyAI} + {@code HealthSystem}. When night starts, the server simply
 * repositions pool zombies to random points near a {@code ZombieSpawn_*}
 * spawn object and revives them — {@code WORLD_SNAPSHOT} broadcasts the new
 * positions, {@code COMPONENT_STATE} the health. Zombies just "appear".
 * Dead zombies are reset back to the hidden corner.
 * </p>
 */
public class NightManager implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced primitives)
    // ==========================================

    /** Night duration in seconds. */
    public int nightLength = 120;

    /** Day duration in seconds. */
    public int dayLength = 60;

    /** Zombie budget for the current night (escalates with currentNight). */
    public int waveBudget = 20;

    /** Current night number — clients render "Night X". */
    public int currentNight = 1;

    /** True while it is night. */
    public boolean isNight = false;

    /** Seconds remaining in the current phase. */
    public float timeLeft = 0f;

    /** Manager-level fuel resource read by the client HUD. */
    public int fuelLeft = 100;

    /** Manager-level ammo resource read by the client HUD. */
    public int ammoLeft = 50;

    // ==========================================
    // SPAWN CONFIG (inspector constants)
    // ==========================================

    /** Prefix of pool zombie GameObjects, e.g. "ZombiePool_". */
    public String poolPrefix = "ZombiePool_";

    /** Prefix of spawn point GameObjects, e.g. "ZombieSpawn_". */
    public String spawnPrefix = "ZombieSpawn_";

    /** Random placement radius around a chosen spawn point. */
    public float spawnRadius = 150f;

    /** Off-map corner where pool zombies idle until activated. */
    public int hiddenX = -9999;
    public int hiddenY = -9999;

    /** Per-night fuel consumption (subtracted each night). */
    public int fuelPerNight = 10;

    /** Per-night ammo consumption (subtracted each night). */
    public int ammoPerNight = 5;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient float phaseTimer = 0f;
    private transient boolean spawnsCached = false;
    private transient List<GameObject> poolZombies = new ArrayList<>();
    private transient List<GameObject> spawnPoints = new ArrayList<>();

    @Override
    public void FixedUpdate(GameObject parent) {
        boolean server = EngineContext.getServerNetwork() != null;
        if (server) {
            // Cache pooled zombies + spawn points once.
            if (!spawnsCached) {
                cacheSpawns();
                spawnsCached = true;
            }

            float delta = EngineContext.getDeltaSec();
            timeLeft -= delta;

            if (isNight) {
                // Night in progress: sweep corpses back to the hidden corner.
                for (GameObject z : poolZombies) {
                    HealthSystem hs = z.GetComponent(HealthSystem.class);
                    if (hs != null && hs.isDead && z.getGameObject_XPos() != hiddenX) {
                        z.setGameObject_XPos(hiddenX);
                        z.setGameObject_YPos(hiddenY);
                    }
                }
                if (timeLeft <= 0f) {
                    // Night over → day.
                    isNight = false;
                    timeLeft = dayLength;
                    currentNight++;
                }
            } else {
                if (timeLeft <= 0f) {
                    // Day over → night: escalate budget and spawn the horde.
                    isNight = true;
                    timeLeft = nightLength;
                    waveBudget = 20 + currentNight * 10;
                    fuelLeft = Math.max(0, fuelLeft - fuelPerNight);
                    ammoLeft = Math.max(0, ammoLeft - ammoPerNight);
                    spawnWave();
                }
            }
        }
        // Render() reads synced fields on clients — no server branch needed here.
    }

    @Override
    public void Update(GameObject parent) {
        // Phase logic lives entirely in FixedUpdate (validation + spawning).
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Optional debug overlay — reads synced fields so it works on clients.
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        g2.setColor(isNight ? new Color(20, 20, 60) : new Color(255, 220, 120));
        g2.drawString((isNight ? "NIGHT " : "DAY ") + currentNight, x, y);
        g2.setColor(Color.WHITE);
        g2.drawString("timeLeft " + String.format("%.1f", timeLeft), x, y + 14);
        g2.drawString("wave " + waveBudget, x, y + 28);
    }

    // ==========================================
    // SPAWNING (server only)
    // ==========================================

    /**
     * Activates the horde: repositions and revives {@code waveBudget} pool
     * zombies at random spawn points. Any pool zombie beyond the budget stays
     * hidden off-map.
     */
    private void spawnWave() {
        int placed = 0;
        for (GameObject z : poolZombies) {
            if (placed >= waveBudget) {
                break;
            }
            HealthSystem hs = z.GetComponent(HealthSystem.class);
            if (hs != null) {
                hs.Revive();
            }
            placeAtRandomSpawn(z);
            placed++;
        }
        // Ensure the rest are off-map.
        for (int i = placed; i < poolZombies.size(); i++) {
            poolZombies.get(i).setGameObject_XPos(hiddenX);
            poolZombies.get(i).setGameObject_YPos(hiddenY);
        }
    }

    private void placeAtRandomSpawn(GameObject z) {
        if (spawnPoints.isEmpty()) {
            z.setGameObject_XPos(hiddenX);
            z.setGameObject_YPos(hiddenY);
            return;
        }
        GameObject spawn = spawnPoints.get(MathUtils.randomRangeInt(0, spawnPoints.size() - 1));
        z.setGameObject_XPos(spawn.getGameObject_XPos()
                + MathUtils.randomRangeInt((int) -spawnRadius, (int) spawnRadius));
        z.setGameObject_YPos(spawn.getGameObject_YPos()
                + MathUtils.randomRangeInt((int) -spawnRadius, (int) spawnRadius));
    }

    private void cacheSpawns() {
        poolZombies = new ArrayList<>();
        spawnPoints = new ArrayList<>();
        if (EngineContext.getActiveScene() == null) return;
        for (GameObject go : EngineContext.getActiveScene().getAllGameObjectsFlat()) {
            String name = go.Get_GameObjectName();
            if (name.startsWith(poolPrefix)) {
                poolZombies.add(go);
            } else if (name.startsWith(spawnPrefix)) {
                spawnPoints.add(go);
            }
        }
    }

    @Override
    public int getExecutionOrder() { return -10; }   // Before EnemyAI so spawns exist

    @Override
    public int getRenderOrder() { return 0; }
}