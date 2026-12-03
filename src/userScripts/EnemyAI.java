package userScripts;

import components.TilemapComponent;
import engine.GameObject;
import engine.MathUtils;
import engine.Pathfinding;
import engine.ScriptObject;
import engine.PlayStopListener;
import engine.pathfinding.FlowField;
import engine.pathfinding.FlowField.Dir;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import engine.EngineContext;

/**
 * Zombie AI with separation, tile collision, and shared flow-field pathfinding.
 * <p>
 * Instead of running expensive per-enemy A*, all enemies read from a single
 * {@link FlowField} distance map computed from all player positions. Each
 * enemy follows the gradient downhill — O(1) per enemy, O(grid) total.
 * </p>
 *
 * <p>
 * Uses the engine's CollisionSystem for movement against tilemap and entities.
 * Uses {@link EngineContext#getDeltaSec()} for frame timing so it stays
 * consistent across both client (60 Hz) and server (20 Hz) ticks.
 * </p>
 */
public class EnemyAI implements ScriptObject, PlayStopListener {

    /** Draw the IDLE / WANDER / CHASE label above the enemy. */
    public boolean showDebug = true;

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================

    public int wanderSpeed = 1;
    public int chaseSpeed = 3;
    public float detectionRange = 200f;
    public float loseInterestRange = 300f;
    public int contactDamage = 5;
    public boolean showDetectionRadius = false;
    public boolean showPath = false;
    public String playerObjectName = "Player";

    // ==========================================
    // M10 — SPITTER RANGED ATTACK (scene-JSON config)
    // ==========================================

    /** Ranged damage per projectile/tick. 0 = melee-only. */
    public int rangedDamage = 0;

    /** Max range at which this enemy spits at the player. */
    public float attackRange = 0f;

    /** Seconds between ranged attacks. */
    public float rangedCooldown = 2.0f;

    /** Ranged projectile speed (px per FixedUpdate tick). 0 = line-of-sight damage tick. */
    public int projectileSpeed = 0;

    /** Ranged projectile color hex (default spitter magenta). */
    public String rangedHexColor = "#FF00FF";

    // ==========================================
    // M11 — NOISE/ALERT (gunfire/sprint aggro)
    // ==========================================

    /** Radius around this enemy that noise sources aggro it. */
    public float alertRadius = 320f;

    /** Seconds a noise keeps this enemy chasing the noise source. */
    public float alertDuration = 4f;

    // ==========================================
    // M7 — DORMANT BUILDING ZOMBIES
    // ==========================================

    /** If true, this zombie stays idle until a player is within wakeRadius. */
    public boolean dormant = false;

    /** Distance that wakes a dormant zombie. */
    public float wakeRadius = 180f;

    // Separation
    public float separationRadius = 20f;
    public float separationForce = 0.5f;

    // Flow-field recomputation
    public float flowFieldRecalcInterval = 0.5f;

    // Contact damage delay
    public float contactDelay;

    // ==========================================
    // NETWORK-SYNCED STATE
    // ==========================================

    /**
     * Current AI state index: 0=IDLE, 1=WANDER, 2=CHASE.
     * Auto-synced over network so remote clients can display the correct state.
     */
    public int aiState = 0;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient int spawnX, spawnY;
    private transient boolean spawnCaptured = false;

    // Marching on a point (the camp at night): a path worked out once, then followed
    private transient boolean marching = false;
    private transient int marchX, marchY;
    private transient List<Pathfinding.Point> marchPath;
    private transient int marchStep;
    private transient GameObject gameObject;

    private enum State { IDLE, WANDER, CHASE }
    private transient State state = State.IDLE;

    private transient int wanderTargetX, wanderTargetY;
    private transient float wanderTimer = 0f;
    private transient float wanderCooldown = 2f;

    private transient TilemapComponent tilemap;
    private transient boolean[][] walkableGrid;
    private transient int cellSize = 32;
    private transient boolean tilemapReady = false;

    private transient float deltaSec = 0f;
    private transient float contactTimer = 0f;

    // M10 — ranged attack
    private transient float rangedTimer = 0f;

    // M11 — noise/alert
    private transient float noiseTimer = 0f;
    private transient GameObject noiseSource = null;

    // M7 — dormant wake (per-enemy, survives across FixedUpdate)
    private transient boolean woken = false;

    /** Global list of all active EnemyAI instances for separation behavior. */
    private static final List<EnemyAI> allZombies = new ArrayList<>();

    // ==========================================
    // SHARED FLOW FIELD (static — one for all enemies)
    // ==========================================

    /** The shared distance field, recomputed periodically from all player positions. */
    private static FlowField chaseField = null;

    /** Timer tracking when to recompute the flow field. */
    private static float flowFieldTimer = 0f;

    /** Cached list of player grid cells fed into the last recompute. */
    private static List<int[]> cachedPlayerCells = new ArrayList<>();

    /**
     * Clears the global zombie list AND the shared flow field. Call when the
     * game loop stops or a scene reloads (old instances are no longer valid —
     * without this they leak into separation logic and the chase field becomes
     * stale for the new scene's tilemap).
     */
    /** Clears the shared enemy state when play stops in the editor. */
    @Override
    public void onPlayStopped() {
        clearAll();
    }

    @Override
    public String debugState() {
        return "EnemyAI[aiState=" + aiState + "]";
    }

    public static void clearAll() {
        allZombies.clear();
        chaseField = null;
        cachedPlayerCells.clear();
        flowFieldTimer = 0f;
    }

    /**
     * Recomputes the shared flow field from all player grid positions.
     * Called once per frame by the first enemy that ticked.
     */
    private static void recomputeFlowField(int gridW, int gridH, Pathfinding.WalkableCallback isWalkable) {
        chaseField = FlowField.compute(cachedPlayerCells, isWalkable, gridW, gridH);
    }

    // ==========================================
    // LIFECYCLE
    // ==========================================

    @Override
    public void FixedUpdate(GameObject parent) {
        deltaSec = EngineContext.getDeltaSec();
        this.gameObject = parent;

        // The dead neither chase nor bite
        HealthSystem health = parent.GetComponent(HealthSystem.class);
        if (health != null && health.isDead) return;

        // Lazy init tilemap
        if (!tilemapReady) {
            tilemap = findTilemapComponent();
            if (tilemap != null) {
                cellSize = tilemap.getTileWidth();
                walkableGrid = invertCollisionGrid(tilemap.getCollisionGrid());
                tilemapReady = true;
            }
        }

        if (!spawnCaptured) {
            spawnX = parent.getGameObject_XPos();
            spawnY = parent.getGameObject_YPos();
            spawnCaptured = true;
        }

        if (!allZombies.contains(this)) {
            allZombies.add(this);
        }

        // Ensure tilemap is registered in collision system
        if (tilemap != null) {
            engine.CollisionSystem cs = EngineContext.getCollisionSystem();
            if (cs != null && cs.getTilemap() == null) {
                cs.setTilemap(tilemap);
            }
        }

        // Find all players.
        List<GameObject> players = new ArrayList<>();
        if (EngineContext.getServerNetwork() != null) {
            // Server mode: collect ALL remote players (ClientPlayer_N)
            for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
                if (go.Get_GameObjectName().startsWith("ClientPlayer_")) {
                    players.add(go);
                }
            }
        } else {
            // Client or standalone mode: find player by name
            GameObject p = GameObject.Find(playerObjectName);
            if (p != null) players.add(p);
        }

        // Find the nearest player for detection/state decisions
        GameObject nearestPlayer = null;
        float nearestDist = Float.MAX_VALUE;
        for (GameObject p : players) {
            float d = MathUtils.distance(parent, p);
            if (d < nearestDist) {
                nearestDist = d;
                nearestPlayer = p;
            }
        }

        // ==========================================
        // UPDATE SHARED FLOW FIELD (done once, not per enemy)
        // ==========================================
        if (walkableGrid != null) {
            flowFieldTimer += deltaSec;
            boolean needsRecalc = flowFieldTimer >= flowFieldRecalcInterval;

            // Check if any player moved to a new grid cell
            if (!needsRecalc && cachedPlayerCells.size() == players.size()) {
                for (int i = 0; i < players.size(); i++) {
                    GameObject p = players.get(i);
                    int px = pixelToTileXStatic(p.getGameObject_XPos(), cellSize);
                    int py = pixelToTileYStatic(p.getGameObject_YPos(), cellSize);
                    int[] cached = cachedPlayerCells.get(i);
                    if (cached[0] != px || cached[1] != py) {
                        needsRecalc = true;
                        break;
                    }
                }
            } else if (players.size() != cachedPlayerCells.size()) {
                needsRecalc = true;
            }

            if (needsRecalc) {
                flowFieldTimer = 0f;
                cachedPlayerCells.clear();
                int gridW = walkableGrid.length;
                int gridH = walkableGrid[0].length;
                for (GameObject p : players) {
                    int px = clampStatic(pixelToTileXStatic(p.getGameObject_XPos(), cellSize), 0, gridW - 1);
                    int py = clampStatic(pixelToTileYStatic(p.getGameObject_YPos(), cellSize), 0, gridH - 1);
                    cachedPlayerCells.add(new int[]{px, py});
                }

                Pathfinding.WalkableCallback cb = (x, y) -> {
                    if (x < 0 || x >= gridW || y < 0 || y >= gridH) return false;
                    return walkableGrid[x][y];
                };
                recomputeFlowField(gridW, gridH, cb);
            }
        }

        // ==========================================
        // MARCH (sent somewhere): walk the path there unless a player is seen on the way
        // ==========================================
        if (marching) {
            if (nearestPlayer != null && nearestDist <= detectionRange) {
                marching = false;          // a player: the normal chase takes over
                state = State.CHASE;
            } else {
                march(parent);
                return;
            }
        }

        // ==========================================
        // STATE MACHINE (no RETURN — zombies just wander when they lose interest)
        // ==========================================
        if (nearestPlayer == null) {
            if (state != State.IDLE) {
                state = State.IDLE;
            }
            if (state == State.IDLE || state == State.WANDER) {
                updateWander(parent);
            }
        } else {
            switch (state) {
                case IDLE:
                case WANDER:
                    if (nearestDist <= detectionRange) {
                        state = State.CHASE;
                    } else {
                        updateWander(parent);
                    }
                    break;

                case CHASE:
                    if (nearestDist > loseInterestRange) {
                        // Lost interest — go back to wandering around spawn
                        state = State.IDLE;
                        wanderTimer = 0f; // pick a new wander target next tick
                    } else {
                        chasePlayer(parent, nearestPlayer);
                    }
                    break;
            }
        }

        // ==========================================
        // M7 — DORMANT WAKE (building zombies)
        // ==========================================
        if (dormant && !woken) {
            if (nearestPlayer != null && nearestDist <= wakeRadius) {
                woken = true;
                state = State.CHASE;
                logWake(parent);
            } else if (state == State.CHASE) {
                state = State.IDLE;   // not yet woken — do not chase
            }
        }

        // ==========================================
        // M11 — NOISE/ALERT TIMER (gunfire aggro)
        // ==========================================
        if (noiseTimer > 0f) {
            noiseTimer -= deltaSec;
            if (noiseTimer > 0f) {
                state = State.CHASE;   // keep chasing the noise origin
                chaseToward(parent, noiseOriginX, noiseOriginY);
            } else {
                noiseTimer = 0f;
                noiseSource = null;
            }
        } else if (!dormant || woken) {
            // ==========================================
            // M10 — SPITTER RANGED ATTACK
            // ==========================================
            if (state == State.CHASE && rangedDamage > 0
                    && attackRange > 0f && nearestPlayer != null
                    && nearestDist <= attackRange) {
                rangedTimer -= deltaSec;
                if (rangedTimer <= 0f) {
                    rangedTimer = rangedCooldown;
                    spitterAttack(nearestPlayer);
                }
            } else {
                rangedTimer = Math.min(rangedTimer, rangedCooldown * 0.5f);
            }
        }

        // Sync the public aiState field from the private enum for network broadcast
        aiState = state.ordinal();

        // Contact damage via CollisionSystem — damage ALL overlapping players
        engine.CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs != null && !players.isEmpty()) {
            List<GameObject> overlapping = cs.getOverlapping(parent);
            boolean anyPlayerOverlapping = false;
            for (GameObject p : players) {
                if (overlapping.contains(p)) {
                    anyPlayerOverlapping = true;
                    contactTimer += deltaSec;
                    if (contactTimer >= contactDelay) {
                        contactTimer = 0f;
                        p.SendMessage("TakeDamage", contactDamage);
                    }
                }
            }
            if (!anyPlayerOverlapping) {
                contactTimer = 0f;
            }
        }
    }

    // ==========================================
    // M10 — SPITTER RANGED ATTACK
    // ==========================================

    /** Fires a projectile or applies a line-of-sight damage tick to the player. */
    private void spitterAttack(GameObject player) {
        // Line-of-sight simple check: nothing between spitter and target (walls).
        if (!hasLineOfSight(player)) return;
        player.SendMessage("TakeDamage", rangedDamage);
        logRanged(player);
    }

    private boolean hasLineOfSight(GameObject player) {
        if (tilemap == null || walkableGrid == null) return true;
        // Bresenham through the walkable grid; any wall tile blocks the spit.
        int x0 = pixelToTileX(gameObject.getGameObject_XPos());
        int y0 = pixelToTileY(gameObject.getGameObject_YPos());
        int x1 = pixelToTileX(player.getGameObject_XPos());
        int y1 = pixelToTileY(player.getGameObject_YPos());
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        while (true) {
            if ((x0 != x1 || y0 != y1) && !isWalkableTile(x0, y0)) {
                return false;   // wall in the way
            }
            if (x0 == x1 && y0 == y1) return true;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x0 += sx; }
            if (e2 < dx) { err += dx; y0 += sy; }
        }
    }

    private void logRanged(GameObject player) {
        try {
            main.ConsolePanel.writeLine("EnemyAI: " + gameObject.Get_GameObjectName()
                    + " spits at " + player.Get_GameObjectName() + " for " + rangedDamage);
        } catch (Exception ignored) {
            // Headless tests
        }
    }

    // ==========================================
    // M11 — NOISE/ALERT (gunfire/sprint aggro)
    // ==========================================

    /**
     * Server-authoritative noise alert: every EnemyAI within {@code radius}
     * of (noiseX, noiseY) is forced into CHASE toward the noise origin for
     * {@link #alertDuration} seconds. Called by BulletController when a shot
     * fires (and could be called by a sprint/shout system).
     */
    public static void alertNoise(float noiseX, float noiseY, float radius) {
        for (EnemyAI z : allZombies) {
            if (z.gameObject == null) continue;
            float d = MathUtils.distance(
                    z.gameObject.getGameObject_XPos(),
                    z.gameObject.getGameObject_YPos(), noiseX, noiseY);
            if (d <= radius) {
                z.noiseTimer = z.alertDuration;
                z.noiseSource = z.gameObject;   // non-null marker: noise active
                z.state = State.CHASE;
                z.noiseOriginX = noiseX;
                z.noiseOriginY = noiseY;
            }
        }
    }

    private transient float noiseOriginX;
    private transient float noiseOriginY;

    /**
     * Sends this zombie to a point, such as the camp when night falls. It
     * walks there around walls (the path is worked out once), and stops to
     * chase a player it sees on the way. Once there, that is its new home.
     */
    public void marchTo(int x, int y) {
        marching = true;
        marchX = x;
        marchY = y;
        marchPath = null;
        marchStep = 0;
        state = State.CHASE;
    }

    /** @return true while the zombie is on its way to a point given by {@link #marchTo} */
    public boolean isMarching() {
        return marching;
    }

    /** Makes a point this zombie's home, where it wanders when it has nothing to chase. */
    public void setHome(int x, int y) {
        spawnX = x;
        spawnY = y;
        spawnCaptured = true;
        wanderTimer = 0f;
        state = State.IDLE;
    }

    private void march(GameObject parent) {
        if (marchPath == null) {
            marchPath = walkableGrid == null || cellSize <= 0 ? java.util.Collections.emptyList()
                : Pathfinding.findPath(pixelToTileX(parent.getGameObject_XPos()), pixelToTileY(parent.getGameObject_YPos()),
                    pixelToTileX(marchX), pixelToTileY(marchY), walkableGrid);
            marchStep = 0;
        }
        int tx = marchX, ty = marchY;
        while (marchStep < marchPath.size()) {
            Pathfinding.Point wp = marchPath.get(marchStep);
            tx = tileToPixelCenterX(wp.x);
            ty = tileToPixelCenterY(wp.y);
            if (MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(), tx, ty) > 3f) break;
            marchStep++;
            tx = marchX;
            ty = marchY;
        }
        chaseToward(parent, tx, ty);
        if (MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(), marchX, marchY) <= Math.max(16, cellSize)) {
            marching = false;
            setHome(parent.getGameObject_XPos(), parent.getGameObject_YPos());
        }
    }

    private void chaseToward(GameObject parent, float tx, float ty) {
        int mx = getMoveX(parent, (int) tx, (int) ty, chaseSpeed);
        int my = getMoveY(parent, (int) tx, (int) ty, chaseSpeed);
        applyCombinedMovement(parent, mx, my);
    }

    private void logWake(GameObject parent) {
        try {
            main.ConsolePanel.writeLine("EnemyAI: " + parent.Get_GameObjectName()
                    + " wakes from dormancy!");
        } catch (Exception ignored) {
            // Headless tests
        }
    }

    @Override
    public void Update(GameObject parent) {
        // Gameplay logic — collision, physics and movement are handled in FixedUpdate
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();

        // Use the public aiState for rendering so remote clients (where the state
        // machine doesn't run) show the correct state synced from the server.
        String stateLabel;
        Color stateColor;
        switch (aiState) {
            case 2:
                stateLabel = "CHASE";
                stateColor = Color.RED;
                break;
            case 1:
                stateLabel = "WANDER";
                stateColor = Color.BLUE;
                break;
            default:
                stateLabel = "IDLE";
                stateColor = Color.BLUE;
                break;
        }
        if (showDebug) {
            g2.setColor(stateColor);
            g2.drawString(stateLabel, x - 15, y - 25);
        }

        if (showDetectionRadius) {
            g2.setColor(new Color(255, 0, 0, 30));
            g2.fillOval((int)(x - detectionRange), (int)(y - detectionRange),
                        (int)(detectionRange * 2), (int)(detectionRange * 2));
        }

        if (showPath && chaseField != null && state == State.CHASE) {
            // Visualize the local gradient direction as a small arrow
            int gx = pixelToTileX(x);
            int gy = pixelToTileY(y);
            Dir dir = chaseField.getDirection(gx, gy);
            if (dir != null) {
                g2.setColor(Color.YELLOW);
                int arrowLen = 12;
                g2.drawLine(x, y, x + dir.dx * arrowLen, y + dir.dy * arrowLen);
            }
        }
    }

    // ==========================================
    // WANDER
    // ==========================================
    private void updateWander(GameObject parent) {
        wanderTimer -= deltaSec;
        if (wanderTimer <= 0f) {
            int spawnGX = pixelToTileX(spawnX);
            int spawnGY = pixelToTileY(spawnY);
            int range = 3;
            for (int tries = 0; tries < 10; tries++) {
                int tx = spawnGX + (int)(Math.random() * range * 2) - range;
                int ty = spawnGY + (int)(Math.random() * range * 2) - range;
                if (isWalkableTile(tx, ty)) {
                    wanderTargetX = tileToPixelCenterX(tx);
                    wanderTargetY = tileToPixelCenterY(ty);
                    wanderTimer = wanderCooldown;
                    state = State.WANDER;
                    return;
                }
            }
            state = State.IDLE;
            wanderTimer = 1f;
            return;
        }

        if (state == State.WANDER) {
            int mx = getMoveX(parent, wanderTargetX, wanderTargetY, wanderSpeed);
            int my = getMoveY(parent, wanderTargetX, wanderTargetY, wanderSpeed);
            applyCombinedMovement(parent, mx, my);
            if (MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(),
                                   wanderTargetX, wanderTargetY) < 4f) {
                state = State.IDLE;
                wanderTimer = wanderCooldown;
            }
        }
    }

    // ==========================================
    // CHASE (flow-field gradient following)
    // ==========================================
    private void chasePlayer(GameObject parent, GameObject player) {
        // Use the shared flow field to find the downhill direction
        if (chaseField != null && chaseField.isValid() && walkableGrid != null) {
            int gx = pixelToTileX(parent.getGameObject_XPos());
            int gy = pixelToTileY(parent.getGameObject_YPos());
            Dir dir = chaseField.getDirection(gx, gy);
            if (dir != null) {
                // Move one grid step in the flow field direction
                int targetX = tileToPixelCenterX(gx + dir.dx);
                int targetY = tileToPixelCenterY(gy + dir.dy);
                int mx = getMoveX(parent, targetX, targetY, chaseSpeed);
                int my = getMoveY(parent, targetX, targetY, chaseSpeed);
                applyCombinedMovement(parent, mx, my);
                return;
            }
        }

        // Fallback: direct movement toward player whenever flow field is stale
        // or the enemy is already at a source cell
        int mx = getMoveX(parent, player.getGameObject_XPos(), player.getGameObject_YPos(), chaseSpeed);
        int my = getMoveY(parent, player.getGameObject_XPos(), player.getGameObject_YPos(), chaseSpeed);
        applyCombinedMovement(parent, mx, my);
    }

    // ==========================================
    // SEPARATION — returns displacement vector (pixels, floats)
    // ==========================================
    private float computeSeparationX(GameObject parent) {
        float sep = 0;
        float myX = parent.getGameObject_XPos();
        float myY = parent.getGameObject_YPos();
        for (EnemyAI other : allZombies) {
            if (other == this || other.gameObject == null) continue;
            float dx = myX - other.gameObject.getGameObject_XPos();
            float dy = myY - other.gameObject.getGameObject_YPos();
            float dist = (float)Math.sqrt(dx*dx + dy*dy);
            if (dist < separationRadius && dist > 0.001f) {
                float force = (separationRadius - dist) / separationRadius * separationForce;
                sep += (dx / dist) * force;
            }
        }
        return sep;
    }
    private float computeSeparationY(GameObject parent) {
        float sep = 0;
        float myX = parent.getGameObject_XPos();
        float myY = parent.getGameObject_YPos();
        for (EnemyAI other : allZombies) {
            if (other == this || other.gameObject == null) continue;
            float dx = myX - other.gameObject.getGameObject_XPos();
            float dy = myY - other.gameObject.getGameObject_YPos();
            float dist = (float)Math.sqrt(dx*dx + dy*dy);
            if (dist < separationRadius && dist > 0.001f) {
                float force = (separationRadius - dist) / separationRadius * separationForce;
                sep += (dy / dist) * force;
            }
        }
        return sep;
    }

    // ==========================================
    // MOVEMENT — combined chase/wander + separation through collision system
    //
    // IMPORTANT: Both getMoveX/getMoveY clamp to the remaining distance
    // so the enemy never overshoots its target. Without this clamp, the enemy
    // would oscillate past the target and back each frame (the "teleport" jitter).
    // ==========================================

    /** Computes the raw per-axis X displacement toward (targetX, targetY) at the given speed,
     *  clamped to not overshoot the remaining X distance. */
    private int getMoveX(GameObject parent, int targetX, int targetY, int speed) {
        float dx = targetX - parent.getGameObject_XPos();
        float dy = targetY - parent.getGameObject_YPos();
        float dist = (float)Math.sqrt(dx*dx + dy*dy);
        if (dist < 0.5f) return 0;
        int move = Math.round(dx / dist * speed);
        // Clamp to remaining distance so we never overshoot
        return (int)Math.min(Math.abs(move), Math.abs(dx)) * (move < 0 ? -1 : 1);
    }
    /** Computes the raw per-axis Y displacement toward (targetX, targetY) at the given speed,
     *  clamped to not overshoot the remaining Y distance. */
    private int getMoveY(GameObject parent, int targetX, int targetY, int speed) {
        float dx = targetX - parent.getGameObject_XPos();
        float dy = targetY - parent.getGameObject_YPos();
        float dist = (float)Math.sqrt(dx*dx + dy*dy);
        if (dist < 0.5f) return 0;
        int move = Math.round(dy / dist * speed);
        // Clamp to remaining distance so we never overshoot
        return (int)Math.min(Math.abs(move), Math.abs(dy)) * (move < 0 ? -1 : 1);
    }

    /** Applies combined movement (chase/wander + separation) through collision system in one step. */
    private void applyCombinedMovement(GameObject parent, int moveX, int moveY) {
        float sepX = computeSeparationX(parent);
        float sepY = computeSeparationY(parent);
        int totalX = moveX + Math.round(sepX);
        int totalY = moveY + Math.round(sepY);
        if (totalX == 0 && totalY == 0) return;
        if (totalX != 0) {
            // Face the way we walk
            components.SpriteComponent sprite = parent.GetComponent(components.SpriteComponent.class);
            if (sprite != null) sprite.flipX = totalX < 0;
        }

        engine.CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs != null) {
            cs.moveAndCollide(parent, totalX, totalY);
        } else {
            parent.setGameObject_XPos(parent.getGameObject_XPos() + totalX);
            parent.setGameObject_YPos(parent.getGameObject_YPos() + totalY);
        }
    }

    /**
     * Returns a diagnostic status string for this enemy's current state.
     */
    public String getDiagnosticSummary() {
        return String.format(
            "EnemyAI[state=%s, pos=(%d,%d), spawn=(%d,%d), tilemapReady=%s, hasCollision=%s]",
            state,
            gameObject != null ? gameObject.getGameObject_XPos() : -1,
            gameObject != null ? gameObject.getGameObject_YPos() : -1,
            spawnX, spawnY,
            tilemapReady,
            EngineContext.getCollisionSystem() != null
        );
    }

    // ==========================================
    // HELPERS
    // ==========================================
    private boolean isWalkableTile(int gx, int gy) {
        if (walkableGrid == null) return true;
        if (gx < 0 || gx >= walkableGrid.length || gy < 0 || gy >= walkableGrid[0].length) return false;
        return walkableGrid[gx][gy];
    }

    private int pixelToTileX(float pixelX) { return (int)Math.floor(pixelX / cellSize); }
    private int pixelToTileY(float pixelY) { return (int)Math.floor(pixelY / cellSize); }
    private int tileToPixelCenterX(int tileX) { return tileX * cellSize + cellSize / 2; }
    private int tileToPixelCenterY(int tileY) { return tileY * cellSize + cellSize / 2; }

    private static int pixelToTileXStatic(float pixelX, int cs) { return (int)Math.floor(pixelX / cs); }
    private static int pixelToTileYStatic(float pixelY, int cs) { return (int)Math.floor(pixelY / cs); }
    private static int clampStatic(int val, int min, int max) { return Math.max(min, Math.min(max, val)); }

    private boolean[][] invertCollisionGrid(boolean[][] collision) {
        if (collision == null) return null;
        int w = collision.length, h = collision[0].length;
        boolean[][] walk = new boolean[w][h];
        for (int i = 0; i < w; i++)
            for (int j = 0; j < h; j++)
                walk[i][j] = !collision[i][j];
        return walk;
    }

    private TilemapComponent findTilemapComponent() {
        if (EngineContext.getActiveScene() == null) return null;
        for (GameObject obj : EngineContext.getActiveScene().getAllGameObjectsFlat()) {
            TilemapComponent tm = obj.GetComponent(TilemapComponent.class);
            if (tm != null) return tm;
        }
        return null;
    }

    @Override public int getExecutionOrder() { return 0; }
    @Override public int getRenderOrder() { return 3; }
}