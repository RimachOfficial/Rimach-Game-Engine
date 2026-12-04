package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.ITimeProvider;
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
 * <b>STEP 15 / M7 — Daytime spawns:</b> during {@code PHASE_DAY} a sparse
 * number of pool walkers ({@link #dayBudget}) are roved onto the map via
 * {@code DaySpawn_*} markers (or random points far from the base) so scavenging
 * carries risk. Dormant building zombies are pool zombies whose name carries
 * {@code DormantPool_} — they only wake when a player is within
 * {@link #dormantWakeRadius}.
 * </p>
 *
 * <p>
 * <b>STEP 15 / M7 — Night escalation:</b> {@link #spawnRadius} shrinks as
 * {@link #currentNight} grows, and the enemy type roster is gated by
 * {@link #unlockBruteNight} / {@link #unlockSpitterNight} (walker/runner early,
 * brute/spitter later).
 * </p>
 *
 * <p>
 * <b>STEP 15 / M8 — Outside-at-night hunting:</b> while it is night, players
 * outside {@link #baseRadius} of the base centre ({@link #baseX}/{@link #baseY})
 * attract nearby pool zombies at an escalating rate ({@link #huntInterval} /
 * {@link #huntPerSpike}).
 * </p>
 *
 * <p>
 * <b>STEP 15 / M9 — Flare horde:</b> {@link #triggerFlareHorde()} (called by
 * StoryManager when the flare is used during a night) deploys the largest horde
 * yet and runs a visible/audible countdown ({@link #flareTimeLeft} synced for
 * the HUD).
 * </p>
 */
public class NightManager implements ScriptObject, ITimeProvider {

    /** Night wave size: baseWave + wavePerNight x the night number (capped by the pool). */
    public int baseWave = 20;
    public int wavePerNight = 10;

    /** Draw the phase, timer and wave text at the manager's position. */
    public boolean showDebug = true;

    // ==========================================
    // PHASE CONSTANTS (mirrored in HUD)
    // ==========================================

    public static final int PHASE_DAY = 0;
    public static final int PHASE_WARNING = 1;
    public static final int PHASE_NIGHT = 2;
    public static final int PHASE_RECOVERY = 3;

    public static final String[] PHASE_NAMES = { "DAY", "WARNING", "NIGHT", "DAWN" };

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** Day duration in seconds. */
    public int dayLength = 900;

    /** Warning ("sunset") duration in seconds. */
    public int warningLength = 120;

    /** Night duration in seconds. */
    public int nightLength = 600;

    /** Brief recovery duration in seconds after a night. */
    public int recoveryLength = 150;

    /** Zombie budget for the current night (escalates with currentNight). */
    public int waveBudget = 20;

    /** Current night number. */
    public int currentNight = 1;

    /** Current phase index (see PHASE_* constants). */
    public int phase = PHASE_DAY;

    /** True only while it is night. */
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

    /** Prefix of night spawn point GameObjects. */
    public String spawnPrefix = "ZombieSpawn_";

    /** Prefix of daytime spawn point GameObjects (M7). */
    public String daySpawnPrefix = "DaySpawn_";

    /** Random placement radius around a chosen night spawn point. */
    public float spawnRadius = 150f;

    /** Off-map corner where pool zombies idle. */
    public int hiddenX = -9999;
    public int hiddenY = -9999;

    /** Per-night fuel consumption. */
    public int fuelPerNight = 10;

    /** Per-night ammo consumption. */
    public int ammoPerNight = 5;

    // ==========================================
    // M7 — DAYTIME SPAWNS
    // ==========================================

    /** Number of walkers spawned during the day (escalates with currentNight). */
    public int dayBudget = 3;

    /** Seconds between daytime rover spawns while it is day. */
    public float daySpawnInterval = 20f;

    /** Radius around a DaySpawn_* point or random far point where rovers appear. */
    public float daySpawnRadius = 120f;

    /** Pool zombies whose name starts with this prefix stay dormant until a
     *  player gets within {@link #dormantWakeRadius} (M7 dormant building zombies). */
    public String dormantPrefix = "DormantPool_";

    /** Distance that wakes a dormant building zombie. */
    public float dormantWakeRadius = 180f;

    // ==========================================
    // M8 — OUTSIDE-AT-NIGHT HUNTING
    // ==========================================

    /** Base centre X (safe-zone). Players farther than {@link #baseRadius} are "outside". */
    public int baseX = 3400;

    /** Base centre Y. */
    public int baseY = 3400;

    /** Safe perimeter radius. Outside this at night the horde hunts you. */
    public float baseRadius = 520f;

    /** Seconds between outside-at-night density spikes. */
    public float huntInterval = 8f;

    /** Zombies teleported near each exposed player per spike. */
    public int huntPerSpike = 4;

    /** Night zombies walk to the camp (baseX, baseY) instead of waiting where they appear. */
    public boolean marchOnCamp = false;

    // ==========================================
    // M9 — FLARE HORDE (endgame trigger)
    // ==========================================

    /** Horde size to deploy when the flare is used. */
    public int flareSurgeWave = 80;

    /** Seconds the flare-surge horde is active (visible/audible countdown). */
    public float flareSurgeDuration = 45f;

    /** True while the flare-surge horde is active. Synced → HUD countdown. */
    public boolean flareActive = false;

    /** Seconds remaining in the flare-surge countdown. Synced. */
    public float flareTimeLeft = 0f;

    // ==========================================
    // M7 — NIGHT ESCALATION (type gates)
    // ==========================================

    /** Runners (orange, netIds 1015-1028) appear from night X (default 1). */
    public int unlockRunnerNight = 1;

    /** Brutes (red, netIds 1029-1039) appear from night X. */
    public int unlockBruteNight = 2;

    /** Spitters (magenta, netIds 1040-1050) appear from night X. */
    public int unlockSpitterNight = 3;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient boolean spawnsCached = false;
    private transient boolean initialized = false;
    private transient List<GameObject> poolZombies = new ArrayList<>();
    private transient List<GameObject> spawnPoints = new ArrayList<>();
    private transient List<GameObject> daySpawnPoints = new ArrayList<>();

    /** Pool zombies currently active as daytime rovers. */
    private transient List<GameObject> dayRovers = new ArrayList<>();
    private transient float daySpawnTimer = 0f;
    private transient float huntTimer = 0f;
    private transient boolean dayCleanupRequired = false;

    // ==========================================
    // SHARED TIME (the server sends it to clients)
    // ==========================================

    private static final float FULL_CYCLE = (float) (Math.PI * 2);
    /** Rounding can put a time just short of a phase's start by less than this. */
    private static final float ROUNDING_SECONDS = 0.01f;

    private int phaseLength(int p) {
        switch (p) {
            case PHASE_WARNING:  return Math.max(0, warningLength);
            case PHASE_NIGHT:    return Math.max(0, nightLength);
            case PHASE_RECOVERY: return Math.max(0, recoveryLength);
            default:             return Math.max(0, dayLength);
        }
    }

    private float cycleLength() {
        float total = 0f;
        for (int p = PHASE_DAY; p <= PHASE_RECOVERY; p++) total += phaseLength(p);
        return total;
    }

    /** How far through the day-to-dawn cycle it is, from 0 to 2*PI. */
    @Override
    public float getTime() {
        float total = cycleLength();
        if (total <= 0f) return 0f;
        float elapsed = phaseLength(phase) - MathUtils.clamp(timeLeft, 0f, phaseLength(phase));
        for (int p = PHASE_DAY; p < phase; p++) elapsed += phaseLength(p);
        return elapsed / total * FULL_CYCLE;
    }

    /** Moves the clock to a point in the cycle. Doesn't start or end a wave by itself. */
    @Override
    public void setTime(float t) {
        float total = cycleLength();
        if (total <= 0f) return;
        float turn = t % FULL_CYCLE;
        if (turn < 0f) turn += FULL_CYCLE;
        float elapsed = turn / FULL_CYCLE * total;
        int p = PHASE_DAY;
        while (p < PHASE_RECOVERY && elapsed >= phaseLength(p) - ROUNDING_SECONDS) {
            elapsed -= phaseLength(p);
            p++;
        }
        phase = p;
        timeLeft = MathUtils.clamp(phaseLength(p) - elapsed, 0f, phaseLength(p));
        isNight = p == PHASE_NIGHT;
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        boolean authority = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!authority) {
            // Networked client — phase machine runs on server; read synced fields only.
            return;
        }

        if (!spawnsCached) {
            cacheSpawns();
            spawnsCached = true;
        }

        if (!initialized) {
            initialized = true;
            // A day longer than dayLength means the timer still holds an old default
            if (phase != PHASE_DAY || timeLeft <= 0f || timeLeft > dayLength) {
                phase = PHASE_DAY;
                timeLeft = dayLength;
                isNight = false;
            }
            return;
        }

        float delta = EngineContext.getDeltaSec();
        timeLeft -= delta;

        // M9 — flare countdown ticks in EVERY phase (flare may be lit at any time).
        updateFlareSurge(delta, parent);

        // The dead go back into the pool, by day as well as by night
        updateCorpseSweep();

        switch (phase) {
            case PHASE_DAY:
                updateDaytimeSpawns(delta);
                if (timeLeft <= 0f) {
                    phase = PHASE_WARNING;
                    timeLeft = warningLength;
                    isNight = false;
                    sweepDayRovers();   // rovers retreat at sunset — night owns the pool
                    log("NightManager: SUNSET — " + currentNight + " night approaches");
                }
                break;

            case PHASE_WARNING:
                if (timeLeft <= 0f) {
                    startNight();
                }
                break;

            case PHASE_NIGHT:
                updateOutsideHunt(delta);
                if (timeLeft <= 0f) {
                    phase = PHASE_RECOVERY;
                    timeLeft = recoveryLength;
                    isNight = false;
                    currentNight++;
                    flareActive = false;
                    flareTimeLeft = 0f;
                    log("NightManager: DAWN — recovery, night " + (currentNight - 1) + " survived.");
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

    // ==========================================
    // M7 — DAYTIME ROVERS
    // ==========================================

    private void updateDaytimeSpawns(float delta) {
        if (dayBudget <= 0) return;
        daySpawnTimer -= delta;
        if (daySpawnTimer > 0f) return;
        daySpawnTimer = daySpawnInterval;

        int budget = dayBudget + Math.min(2, currentNight);   // escalation
        int spawned = 0;
        for (GameObject z : poolZombies) {
            if (spawned >= budget) break;
            if (dayRovers.contains(z)) continue;
            if (isDormant(z)) continue;                        // dormant zombies stay put
            if (z.getGameObject_XPos() != hiddenX) continue;   // already active (night or rover)
            placeDayRover(z);
            dayRovers.add(z);
            spawned++;
        }
        if (spawned > 0) {
            log("NightManager: daytime rovers active — " + dayRovers.size()
                    + " on map (budget " + budget + ")");
        }
    }

    private void placeDayRover(GameObject z) {
        HealthSystem hs = z.GetComponent(HealthSystem.class);
        if (hs != null) hs.Revive();
        if (!daySpawnPoints.isEmpty()) {
            GameObject sp = daySpawnPoints.get(MathUtils.randomRangeInt(0, daySpawnPoints.size() - 1));
            placeNear(z, sp.getGameObject_XPos(), sp.getGameObject_YPos(), (int) daySpawnRadius);
        } else {
            // Random point far from the base (minimum 600 px away).
            for (int tries = 0; tries < 8; tries++) {
                int x = baseX + MathUtils.randomRangeInt(-900, 900);
                int y = baseY + MathUtils.randomRangeInt(-900, 900);
                float d = MathUtils.distance(x, y, baseX, baseY);
                if (d >= 600f) {
                    z.setGameObject_XPos(x);
                    z.setGameObject_YPos(y);
                    return;
                }
            }
            z.setGameObject_XPos(baseX + 700);
            z.setGameObject_YPos(baseY + 700);
        }
    }

    private void sweepDayRovers() {
        for (GameObject z : dayRovers) {
            z.setGameObject_XPos(hiddenX);
            z.setGameObject_YPos(hiddenY);
        }
        dayRovers.clear();
        daySpawnTimer = daySpawnInterval;
    }

    /** Dormant building zombies wake only when a player approaches. */
    private boolean isDormant(GameObject z) {
        return z.Get_GameObjectName().startsWith(dormantPrefix);
    }

    // ==========================================
    // M8 — OUTSIDE-AT-NIGHT HUNTING
    // ==========================================

    private void updateOutsideHunt(float delta) {
        huntTimer -= delta;
        if (huntTimer > 0f) return;
        huntTimer = huntInterval;

        List<GameObject> players = gatherPlayers();
        for (GameObject p : players) {
            HealthSystem hs = p.GetComponent(HealthSystem.class);
            if (hs != null && hs.isDead) continue;
            float dToBase = MathUtils.distance(
                    p.getGameObject_XPos(), p.getGameObject_YPos(), baseX, baseY);
            if (dToBase <= baseRadius) continue;   // safely inside the perimeter

            spawnHuntersNear(p, huntPerSpike);
            log("NightManager: EXPOSED PLAYER " + p.Get_GameObjectName()
                    + " (" + (int) dToBase + "px from base) — horde converges!");
        }
    }

    private void spawnHuntersNear(GameObject p, int count) {
        int placed = 0;
        for (GameObject z : poolZombies) {
            if (placed >= count) break;
            if (dayRovers.contains(z)) continue;
            if (z.getGameObject_XPos() != hiddenX) continue;   // already active
            HealthSystem hs = z.GetComponent(HealthSystem.class);
            if (hs != null) hs.Revive();
            int x = p.getGameObject_XPos(), y = p.getGameObject_YPos();
            for (int tries = 0; tries < 12; tries++) {
                int ang = MathUtils.randomRangeInt(0, 359);
                int dist = MathUtils.randomRangeInt(120, 220);
                int tx = p.getGameObject_XPos() + (int) (Math.cos(Math.toRadians(ang)) * dist);
                int ty = p.getGameObject_YPos() + (int) (Math.sin(Math.toRadians(ang)) * dist);
                if (isOpen(tx, ty)) {
                    x = tx;
                    y = ty;
                    break;
                }
            }
            z.setGameObject_XPos(x);
            z.setGameObject_YPos(y);
            EnemyAI ai = z.GetComponent(EnemyAI.class);
            if (ai != null) ai.setHome(x, y);
            placed++;
        }
    }

    // ==========================================
    // M9 — FLARE HORDE
    // ==========================================

    /**
     * Deploys the largest horde yet + starts the visible/audible countdown.
     * Called by StoryManager when the flare is used during the endgame.
     */
    public void triggerFlareHorde() {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (flareActive) return;
        flareActive = true;
        flareTimeLeft = flareSurgeDuration;
        waveBudget = Math.max(waveBudget, flareSurgeWave);
        spawnWave();
        EnemyAI.clearAll();
        log("NightManager: FLARE — the largest horde yet converges! "
                + (int) flareSurgeDuration + "s countdown.");
    }

    private void updateFlareSurge(float delta, GameObject managerGo) {
        if (!flareActive) return;
        flareTimeLeft -= delta;
        if (flareTimeLeft <= 0f) {
            flareTimeLeft = 0f;
            flareActive = false;
            log("NightManager: flare horde dissipates.");
        }
    }

    // ==========================================
    // CORPSE SWEEP
    // ==========================================

    private void updateCorpseSweep() {
        for (GameObject z : poolZombies) {
            HealthSystem hs = z.GetComponent(HealthSystem.class);
            if (hs != null && hs.isDead && z.getGameObject_XPos() != hiddenX) {
                z.setGameObject_XPos(hiddenX);
                z.setGameObject_YPos(hiddenY);
                dayRovers.remove(z);
            }
        }
    }

    /** Night start: escalate budget, consume base resources, deploy the horde. */
    private void startNight() {
        phase = PHASE_NIGHT;
        timeLeft = nightLength;
        isNight = true;
        waveBudget = baseWave + currentNight * wavePerNight;
        fuelLeft = Math.max(0, fuelLeft - fuelPerNight);
        ammoLeft = Math.max(0, ammoLeft - ammoPerNight);
        // M7 escalation — spawn points creep closer each night.
        spawnRadius = Math.max(90f, 180f - currentNight * 14f);
        spawnWave();
        applyUpkeep();
        EnemyAI.clearAll();
        log("NightManager: NIGHT " + currentNight + " begins — wave " + waveBudget
                + ", fuel " + fuelLeft + ", ammo " + ammoLeft
                + ", spawnRadius " + (int) spawnRadius);
    }

    /** M7 night escalation: consume upkeep from repaired upgrade points. */
    private void applyUpkeep() {
        if (EngineContext.getActiveScene() == null) return;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            UpgradePoint up = go.GetComponent(UpgradePoint.class);
            if (up != null) up.onNightEnd(this);
        }
    }

    @Override
    public void Update(GameObject parent) {
        // Phase logic lives entirely in FixedUpdate.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!showDebug) return;
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        g2.setColor(isNight ? new Color(20, 20, 60) : new Color(255, 220, 120));
        String label = phase >= 0 && phase < PHASE_NAMES.length ? PHASE_NAMES[phase] : "?";
        g2.drawString(label + " " + currentNight, x, y);
        g2.setColor(Color.WHITE);
        g2.drawString("timeLeft " + String.format("%.1f", timeLeft), x, y + 14);
        g2.drawString("wave " + waveBudget + " | fuel " + fuelLeft + " | ammo " + ammoLeft, x, y + 28);
        if (flareActive) {
            g2.setColor(new Color(255, 80, 80));
            g2.drawString("FLARE HORDE " + String.format("%.1f", flareTimeLeft) + "s", x, y + 42);
        }
    }

    // ==========================================
    // SPAWNING (authority only)
    // ==========================================

    /**
     * Activates the horde: repositions and revives {@code waveBudget} pool
     * zombies at random spawn points, gated by the M7 type-unlock tiers.
     */
    private void spawnWave() {
        int placed = 0;
        for (GameObject z : poolZombies) {
            if (placed >= waveBudget) break;
            if (!tierUnlocked(z)) continue;          // M7 type gate
            HealthSystem hs = z.GetComponent(HealthSystem.class);
            if (hs != null) hs.Revive();
            placeAtRandomSpawn(z);
            EnemyAI ai = z.GetComponent(EnemyAI.class);
            if (ai != null && marchOnCamp) ai.marchTo(baseX, baseY);   // the horde heads for the camp
            dayRovers.remove(z);
            placed++;
        }
        for (int i = placed; i < poolZombies.size(); i++) {
            poolZombies.get(i).setGameObject_XPos(hiddenX);
            poolZombies.get(i).setGameObject_YPos(hiddenY);
        }
    }

    /**
     * Type gate: pool zombies are ordered walkers (idx 0-13) → runners (14-27)
     * → brutes (28-38) → spitters (39+). Unlocks scale with currentNight.
     */
    private boolean tierUnlocked(GameObject z) {
        int idx = poolZombies.indexOf(z);
        if (idx < 0) return true;
        if (idx <= 13) return currentNight >= unlockRunnerNight || idx < 14;   // walkers always
        if (idx <= 27) return currentNight >= unlockRunnerNight;              // runners
        if (idx <= 38) return currentNight >= unlockBruteNight;               // brutes
        return currentNight >= unlockSpitterNight;                            // spitters
    }

    private void placeAtRandomSpawn(GameObject z) {
        if (spawnPoints.isEmpty()) {
            z.setGameObject_XPos(hiddenX);
            z.setGameObject_YPos(hiddenY);
            return;
        }
        GameObject spawn = spawnPoints.get(MathUtils.randomRangeInt(0, spawnPoints.size() - 1));
        placeNear(z, spawn.getGameObject_XPos(), spawn.getGameObject_YPos(), (int) spawnRadius);
    }

    /**
     * Puts a zombie at a random open spot (on the map, not in a wall) within
     * {@code radius} of a point, or on the point itself when none is found,
     * and makes that spot its home.
     */
    private void placeNear(GameObject z, int cx, int cy, int radius) {
        int x = cx, y = cy;
        for (int tries = 0; tries < 12; tries++) {
            int tx = cx + MathUtils.randomRangeInt(-radius, radius);
            int ty = cy + MathUtils.randomRangeInt(-radius, radius);
            if (isOpen(tx, ty)) {
                x = tx;
                y = ty;
                break;
            }
        }
        z.setGameObject_XPos(x);
        z.setGameObject_YPos(y);
        EnemyAI ai = z.GetComponent(EnemyAI.class);
        if (ai != null) ai.setHome(x, y);
    }

    /** True when a world point is on the map and not inside a wall. */
    private boolean isOpen(int x, int y) {
        if (solidGrid == null) {
            if (EngineContext.getActiveScene() == null) return true;
            for (GameObject go : EngineContext.getActiveScene().getAllGameObjectsFlat()) {
                components.TilemapComponent tm = go.GetComponent(components.TilemapComponent.class);
                if (tm != null && tm.getCollisionGrid() != null) {
                    solidGrid = tm.getCollisionGrid();
                    tileSize = Math.max(1, tm.getTileWidth());
                    break;
                }
            }
            if (solidGrid == null) return true;   // no map: anywhere goes
        }
        int gx = Math.floorDiv(x, tileSize), gy = Math.floorDiv(y, tileSize);
        if (gx < 0 || gy < 0 || gx >= solidGrid.length || gy >= solidGrid[0].length) return false;
        return !solidGrid[gx][gy];
    }

    private transient boolean[][] solidGrid;
    private transient int tileSize = 32;

    private void cacheSpawns() {
        poolZombies = new ArrayList<>();
        spawnPoints = new ArrayList<>();
        daySpawnPoints = new ArrayList<>();
        dayRovers = new ArrayList<>();
        if (EngineContext.getActiveScene() == null) return;
        for (GameObject go : EngineContext.getActiveScene().getAllGameObjectsFlat()) {
            String name = go.Get_GameObjectName();
            if (name.startsWith(poolPrefix) || name.startsWith(dormantPrefix)) {
                poolZombies.add(go);
            } else if (name.startsWith(daySpawnPrefix)) {
                daySpawnPoints.add(go);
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

    // ==========================================
    // HELPERS (EnemyAI player-discovery pattern)
    // ==========================================

    private List<GameObject> gatherPlayers() {
        List<GameObject> players = new ArrayList<>();
        if (EngineContext.getServerNetwork() != null) {
            if (EngineContext.getActiveScene() != null) {
                for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
                    if (go.Get_GameObjectName().startsWith("ClientPlayer_")) {
                        players.add(go);
                    }
                }
            }
        } else {
            GameObject p = GameObject.Find("Player");
            if (p != null) players.add(p);
        }
        return players;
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