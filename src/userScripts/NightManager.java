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
 * {@code syncOverrides: { "userScripts.NightManager": true }}). Runs on the
 * server (or standalone when no networking); the synced fields
 * ({@link #phase}, {@link #timeLeft}, {@link #currentNight}, {@link #waveBudget},
 * {@link #fuelLeft}, {@link #ammoLeft}, {@link #isNight}) flow to clients via
 * COMPONENT_STATE so client HUDs render "Night X" etc.
 * </p>
 *
 * <p>
 * The phase machine models the design doc timing:
 * DAY → WARNING → NIGHT → RECOVERY → (next DAY …). Four normal nights make a
 * full match before extraction becomes available. {@link #dayLength} /
 * {@link #warningLength} / {@link #nightLength} / {@link #recoveryLength} are
 * all inspector-configurable (scene JSON can shrink them for playtests).
 * </p>
 *
 * <p>
 * <b>Spawn pool design (no new network code):</b> the scene pre-places
 * {@code ZombiePool_01..N} as hidden GameObjects off-map (x=-9999), each
 * already carrying {@code NetworkIdentity} (netId 1001+) + {@code EnemyAI} +
 * {@code HealthSystem}. When night starts, the server simply repositions pool
 * zombies to random points near a {@code ZombieSpawn_*} spawn object and
 * revives them. Dead zombies are reset back to the hidden corner.
 * </p>
 */
public class NightManager implements ScriptObject {

    // ==========================================
    // PHASE CONSTANTS (mirrored in HUD)
    // ==========================================

    public static final int PHASE_DAY = 0;
    public static final int PHASE_WARNING = 1;
    public static final int PHASE_NIGHT = 2;
    public static final int PHASE_RECOVERY = 3;

    public static final String[] PHASE_NAMES = { "DAY", "WARNING", "NIGHT", "DAWN" };

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced primitives)
    // ==========================================

    /** Day duration in seconds. */
    public int dayLength = 900;

    /** Warning ("sunset") duration in seconds — zombies spawn closer, HUD warns. */
    public int warningLength = 120;

    /** Night duration in seconds. */
    public int nightLength = 600;

    /** Brief recovery duration in seconds after a night. */
    public int recoveryLength = 150;

    /** Zombie budget for the current night (escalates with currentNight). */
    public int waveBudget = 20;

    /** Current night number — clients render "Night X". */
    public int currentNight = 1;

    /** Current phase index (see PHASE_* constants). Synced → HUD renders it. */
    public int phase = PHASE_DAY;

    /** True only while it is night (convenience synced flag for HUD/tests). */
    public boolean isNight = false;

    /** Seconds remaining in the current phase. */
    public float timeLeft = dayLength;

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

    /** Per-night fuel consumption (subtracted each night; shared-base resource). */
    public int fuelPerNight = 10;

    /** Per-night ammo consumption (subtracted each night). */
    public int ammoPerNight = 5;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient boolean spawnsCached = false;
    private transient boolean initialized = false;
    private transient List<GameObject> poolZombies = new ArrayList<>();
    private transient List<GameObject> spawnPoints = new ArrayList<>();

    @Override
    public void FixedUpdate(GameObject parent) {
        boolean authority = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!authority) {
            // Networked client — phase machine runs on the server; we just read synced fields.
            return;
        }

        // Cache pooled zombies + spawn points once.
        if (!spawnsCached) {
            cacheSpawns();
            spawnsCached = true;
        }

        // First tick: make sure we start in daylight (design: "Phase 1: Initial daylight").
        if (!initialized) {
            initialized = true;
            if (phase != PHASE_DAY || timeLeft <= 0f) {
                phase = PHASE_DAY;
                timeLeft = dayLength;
                isNight = false;
            }
            return;
        }

        float delta = EngineContext.getDeltaSec();
        timeLeft -= delta;

        switch (phase) {
            case PHASE_DAY:
                if (timeLeft <= 0f) {
                    phase = PHASE_WARNING;
                    timeLeft = warningLength;
                    isNight = false;
                    log("NightManager: SUNSET — " + currentNight + " night approaches (" +
                            (int) warningLength + "s warning)");
                }
                break;

            case PHASE_WARNING:
                if (timeLeft <= 0f) {
                    startNight();
                }
                break;

            case PHASE_NIGHT:
                // Sweep corpses back to the hidden corner.
                for (GameObject z : poolZombies) {
                    HealthSystem hs = z.GetComponent(HealthSystem.class);
                    if (hs != null && hs.isDead && z.getGameObject_XPos() != hiddenX) {
                        z.setGameObject_XPos(hiddenX);
                        z.setGameObject_YPos(hiddenY);
                    }
                }
                if (timeLeft <= 0f) {
                    phase = PHASE_RECOVERY;
                    timeLeft = recoveryLength;
                    isNight = false;
                    currentNight++;
                    log("NightManager: DAWN — recovery, night " + (currentNight - 1) + " survived.");
                    // Design: dead players return at dawn (losing carried equipment).
                    triggerDawnRespawns();
                }
                break;

            case PHASE_RECOVERY:
                if (timeLeft <= 0f) {
                    phase = PHASE_DAY;
                    timeLeft = dayLength;
                    isNight = false;
                    log("NightManager: day " + currentNight + " begins.");
                }
                break;
        }
    }

    /** Night start: escalate budget, consume base resources, deploy the horde. */
    private void startNight() {
        phase = PHASE_NIGHT;
        timeLeft = nightLength;
        isNight = true;
        waveBudget = 20 + currentNight * 10;
        fuelLeft = Math.max(0, fuelLeft - fuelPerNight);
        ammoLeft = Math.max(0, ammoLeft - ammoPerNight);
        spawnWave();
        // Fresh flow-field + enemy registry for the new horde (clears stale refs).
        EnemyAI.clearAll();
        log("NightManager: NIGHT " + currentNight + " begins — wave budget " + waveBudget
                + ", fuel " + fuelLeft + ", ammo " + ammoLeft);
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
        String label = phase >= 0 && phase < PHASE_NAMES.length ? PHASE_NAMES[phase] : "?";
        g2.drawString(label + " " + currentNight, x, y);
        g2.setColor(Color.WHITE);
        g2.drawString("timeLeft " + String.format("%.1f", timeLeft), x, y + 14);
        g2.drawString("wave " + waveBudget + " | fuel " + fuelLeft + " | ammo " + ammoLeft, x, y + 28);
    }

    // ==========================================
    // SPAWNING (authority only)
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

    /** Called at dawn so RespawnManager can auto-revive spirits without item cost. */
    private void triggerDawnRespawns() {
        if (EngineContext.getActiveScene() == null) return;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            RespawnManager rm = go.GetComponent(RespawnManager.class);
            if (rm != null) {
                rm.onDawn();
                return;
            }
        }
    }

    /** Safe logging that never throws in headless/CLI test environments. */
    private static void log(String msg) {
        try {
            main.ConsolePanel.writeLine(msg);
        } catch (Exception ignored) {
            // Headless tests / CLI — no Swing console.
        }
    }

    @Override
    public int getExecutionOrder() { return -10; }   // Before EnemyAI so spawns exist

    @Override
    public int getRenderOrder() { return 0; }
}