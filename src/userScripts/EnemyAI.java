package userScripts;

import components.TilemapComponent;
import engine.GameObject;
import engine.math.BoundingBox;
import engine.MathUtils;
import engine.Pathfinding;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import engine.EngineContext;

/**
 * Zombie AI with separation, tile collision, and A* pathfinding.
 * <p>
 * Uses the engine's CollisionSystem for movement against tilemap and entities.
 * Uses {@link EngineContext#getDeltaSec()} for frame timing so it stays
 * consistent across both client (60 Hz) and server (20 Hz) ticks.
 * </p>
 */
public class EnemyAI implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================

    public int wanderSpeed = 1;
    public int chaseSpeed = 3;
    public int returnSpeed = 2;
    public float detectionRange = 200f;
    public float loseInterestRange = 300f;
    public int contactDamage = 5;
    public boolean showDetectionRadius = false;
    public boolean showPath = false;
    public String playerObjectName = "Player";

    // Separation
    public float separationRadius = 20f;
    public float separationForce = 0.5f;

    // Path recalculation
    public float pathRecalcInterval = 0.5f;
    public float playerMoveThreshold = 64f;

    // Return to spawn
    public float spawnArrivalDist = 16f;

    // Movement smoothing
    public float lerpSmoothFactor = 0.5f;

    //contact damage delay 
    public float contactDelay;

    // ==========================================
    // NETWORK-SYNCED STATE
    // ==========================================
    // 
    // This is synced to clients via COMPONENT_STATE packets
    // from the server. The client uses it for render/debug info.
    // ==========================================

    /**
     * Current AI state index: 0=IDLE, 1=WANDER, 2=CHASE, 3=RETURN.
     * Auto-synced over network so remote clients can display the correct state.
     */
    public int aiState = 0;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================

    private transient int spawnX, spawnY;
    private transient boolean spawnCaptured = false;
    private transient List<Pathfinding.Point> currentPath = null;
    private transient int pathIndex = 0;
    private transient float pathRecalcTimer = 0f;
    private transient int lastPlayerGridX = -1;
    private transient int lastPlayerGridY = -1;
    private transient List<Pathfinding.Point> returnPath = null;
    private transient int returnPathIndex = 0;

    private enum State { IDLE, WANDER, CHASE, RETURN }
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

    /** Global list of all active EnemyAI instances for separation behavior. */
    private static final List<EnemyAI> allZombies = new ArrayList<>();

    /**
     * Clears the global zombie list. Call when the game loop stops
     * and old instances are no longer valid (e.g. scene reload).
     */
    public static void clearAll() {
        allZombies.clear();
    }
    private transient GameObject gameObject;

    // ==========================================
    // LIFECYCLE
    // ==========================================

    @Override
    public void FixedUpdate(GameObject parent) {
        // ---------------------------------------------------------------
        // PHYSICS & COLLISION — runs in FixedUpdate before Update
        // ---------------------------------------------------------------
        deltaSec = EngineContext.getDeltaSec();

        this.gameObject = parent;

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
        // On the server, remote player objects are named "ClientPlayer_N"
        // (the original "Player" GameObject is stationary — it was already
        // stripped from the server scene). On the client, the player is
        // named as configured in inspector (e.g. "Player").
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

        // Find the nearest player for movement/chase decisions
        GameObject nearestPlayer = null;
        float nearestDist = Float.MAX_VALUE;
        for (GameObject p : players) {
            float d = MathUtils.distance(parent, p);
            if (d < nearestDist) {
                nearestDist = d;
                nearestPlayer = p;
            }
        }

        if (nearestPlayer == null) {
            // No players exist at all (e.g. empty server, or single-player scene
            // without player object) — stay at spawn in IDLE state
            if (state != State.IDLE) {
                state = State.IDLE;
                currentPath = null;
                returnPath = null;
            }
            // Still wander around spawn if idle
            if (state == State.IDLE || state == State.WANDER) {
                updateWander(parent);
            }
        } else {
            // State machine driven by distance to nearest player
            switch (state) {
                case IDLE:
                case WANDER:
                    if (nearestDist <= detectionRange) {
                        state = State.CHASE;
                        currentPath = null;
                        pathRecalcTimer = 0f;
                    } else {
                        updateWander(parent);
                    }
                    break;

                case CHASE:
                    if (nearestDist > loseInterestRange) {
                        state = State.RETURN;
                        currentPath = null;
                        returnPath = null;
                        returnPathIndex = 0;
                    } else {
                        chasePlayer(parent, nearestPlayer);
                    }
                    break;

                case RETURN:
                    float distToSpawn = MathUtils.distance(
                        parent.getGameObject_XPos(), parent.getGameObject_YPos(), spawnX, spawnY);
                    if (distToSpawn <= spawnArrivalDist) {
                        parent.setGameObject_XPos(spawnX);
                        parent.setGameObject_YPos(spawnY);
                        engine.CollisionSystem cs = EngineContext.getCollisionSystem();
                        if (cs != null) cs.syncColliderPosition(parent);
                        state = State.IDLE;
                        returnPath = null;
                    } else {
                        returnToSpawn(parent);
                    }
                    break;
            }
        }

        // Sync the public aiState field from the private enum for network broadcast
        aiState = state.ordinal();

        // Apply separation
        applySeparation(parent);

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
            case 3:
                stateLabel = "RETURN";
                stateColor = Color.ORANGE;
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
        g2.setColor(stateColor);
        g2.drawString(stateLabel, x - 15, y - 25);

        if (showDetectionRadius) {
            g2.setColor(new Color(255, 0, 0, 30));
            g2.fillOval((int)(x - detectionRange), (int)(y - detectionRange),
                        (int)(detectionRange * 2), (int)(detectionRange * 2));
        }

        if (showPath && currentPath != null && state == State.CHASE) {
            g2.setColor(Color.YELLOW);
            for (Pathfinding.Point p : currentPath) {
                g2.fillRect(p.x - 2, p.y - 2, 4, 4);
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
            moveToward(parent, wanderTargetX, wanderTargetY, wanderSpeed);
            if (MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(),
                                   wanderTargetX, wanderTargetY) < 4f) {
                state = State.IDLE;
                wanderTimer = wanderCooldown;
            }
        }
    }

    // ==========================================
    // CHASE
    // ==========================================
    private void chasePlayer(GameObject parent, GameObject player) {
        if (walkableGrid == null) {
            moveToward(parent, player.getGameObject_XPos(), player.getGameObject_YPos(), chaseSpeed);
            return;
        }

        pathRecalcTimer += deltaSec;
        int pGX = pixelToTileX(player.getGameObject_XPos());
        int pGY = pixelToTileY(player.getGameObject_YPos());
        boolean playerMoved = (pGX != lastPlayerGridX || pGY != lastPlayerGridY);
        if (playerMoved) {
            lastPlayerGridX = pGX;
            lastPlayerGridY = pGY;
        }

        boolean recalc = (currentPath == null || pathIndex >= currentPath.size());
        if (!recalc && (pathRecalcTimer >= pathRecalcInterval || playerMoved)) {
            recalc = true;
        }

        if (recalc) {
            pathRecalcTimer = 0f;
            pathIndex = 0;

            List<BoundingBox> obstacles = collectZombieObstacles(parent);
            boolean[][] grid = Pathfinding.buildGridWithObstacles(walkableGrid, obstacles, cellSize);
            int gridW = grid.length;
            int gridH = grid[0].length;

            int startGX = clamp(pixelToTileX(parent.getGameObject_XPos()), 0, gridW-1);
            int startGY = clamp(pixelToTileY(parent.getGameObject_YPos()), 0, gridH-1);
            int endGX   = clamp(pGX, 0, gridW-1);
            int endGY   = clamp(pGY, 0, gridH-1);

            List<Pathfinding.Point> tilePath = Pathfinding.findPath(startGX, startGY, endGX, endGY, grid);
            if (tilePath != null && !tilePath.isEmpty()) {
                currentPath = new ArrayList<>(tilePath.size());
                for (Pathfinding.Point p : tilePath) {
                    currentPath.add(new Pathfinding.Point(tileToPixelCenterX(p.x), tileToPixelCenterY(p.y)));
                }
            } else {
                currentPath = null;
            }
        }

        if (currentPath != null && pathIndex < currentPath.size()) {
            Pathfinding.Point wp = currentPath.get(pathIndex);
            moveToward(parent, wp.x, wp.y, chaseSpeed);
            if (MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(), wp.x, wp.y) <= 2f) {
                pathIndex++;
            }
        } else {
            if (isLineOfSightClear(parent.getGameObject_XPos(), parent.getGameObject_YPos(),
                                   player.getGameObject_XPos(), player.getGameObject_YPos())) {
                moveToward(parent, player.getGameObject_XPos(), player.getGameObject_YPos(), chaseSpeed);
            }
        }
    }

    // ==========================================
    // RETURN TO SPAWN
    // ==========================================
    private void returnToSpawn(GameObject parent) {
        if (walkableGrid == null) {
            moveToward(parent, spawnX, spawnY, returnSpeed);
            return;
        }

        if (returnPath == null || returnPathIndex >= returnPath.size()) {
            List<BoundingBox> obstacles = collectZombieObstacles(parent);
            boolean[][] grid = Pathfinding.buildGridWithObstacles(walkableGrid, obstacles, cellSize);
            int gridW = grid.length;
            int gridH = grid[0].length;

            int startGX = clamp(pixelToTileX(parent.getGameObject_XPos()), 0, gridW-1);
            int startGY = clamp(pixelToTileY(parent.getGameObject_YPos()), 0, gridH-1);
            int endGX   = clamp(pixelToTileX(spawnX), 0, gridW-1);
            int endGY   = clamp(pixelToTileY(spawnY), 0, gridH-1);

            List<Pathfinding.Point> tilePath = Pathfinding.findPath(startGX, startGY, endGX, endGY, grid);
            if (tilePath != null && !tilePath.isEmpty()) {
                returnPath = new ArrayList<>(tilePath.size());
                for (Pathfinding.Point p : tilePath) {
                    returnPath.add(new Pathfinding.Point(tileToPixelCenterX(p.x), tileToPixelCenterY(p.y)));
                }
                returnPathIndex = 0;
            } else {
                returnPath = null;
            }
        }

        if (returnPath != null && returnPathIndex < returnPath.size()) {
            Pathfinding.Point wp = returnPath.get(returnPathIndex);
            moveToward(parent, wp.x, wp.y, returnSpeed);
            if (MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(), wp.x, wp.y) <= 2f) {
                returnPathIndex++;
            }
        } else {
            if (isLineOfSightClear(parent.getGameObject_XPos(), parent.getGameObject_YPos(), spawnX, spawnY)) {
                moveToward(parent, spawnX, spawnY, returnSpeed);
            }
        }
    }

    // ==========================================
    // SEPARATION
    // ==========================================
    private void applySeparation(GameObject parent) {
        float sepX = 0, sepY = 0;
        int count = 0;
        float myX = parent.getGameObject_XPos();
        float myY = parent.getGameObject_YPos();

        for (EnemyAI other : allZombies) {
            if (other == this || other.gameObject == null) continue;
            float dx = myX - other.gameObject.getGameObject_XPos();
            float dy = myY - other.gameObject.getGameObject_YPos();
            float dist = (float)Math.sqrt(dx*dx + dy*dy);
            if (dist < separationRadius && dist > 0.001f) {
                float force = (separationRadius - dist) / separationRadius * separationForce;
                sepX += (dx / dist) * force;
                sepY += (dy / dist) * force;
                count++;
            }
        }

        if (count > 0) {
            parent.setGameObject_XPos(Math.round(parent.getGameObject_XPos() + sepX));
            parent.setGameObject_YPos(Math.round(parent.getGameObject_YPos() + sepY));

            // Sync collider position after direct position change
            engine.CollisionSystem cs = EngineContext.getCollisionSystem();
            if (cs != null) cs.syncColliderPosition(parent);
        }
    }

    // ==========================================
    // MOVEMENT (uses CollisionSystem)
    // ==========================================
    private void moveToward(GameObject parent, int tx, int ty, int speed) {
        float dx = tx - parent.getGameObject_XPos();
        float dy = ty - parent.getGameObject_YPos();
        float dist = (float)Math.sqrt(dx*dx + dy*dy);
        if (dist < 0.5f) return;

        int moveX = Math.round(dx / dist * speed);
        int moveY = Math.round(dy / dist * speed);

        engine.CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs != null) {
            cs.moveAndCollide(parent, moveX, moveY);
        } else {
            // Fallback if no collision system: move directly
            parent.setGameObject_XPos(parent.getGameObject_XPos() + moveX);
            parent.setGameObject_YPos(parent.getGameObject_YPos() + moveY);
        }
    }

    /**
     * Returns a diagnostic status string for this enemy's current state.
     * Useful for export validation and debugging.
     */
    public String getDiagnosticSummary() {
        return String.format(
            "EnemyAI[state=%s, pos=(%d,%d), spawn=(%d,%d), tilemapReady=%s, hasCollision=%s, pathPoints=%d]",
            state,
            gameObject != null ? gameObject.getGameObject_XPos() : -1,
            gameObject != null ? gameObject.getGameObject_YPos() : -1,
            spawnX, spawnY,
            tilemapReady,
            EngineContext.getCollisionSystem() != null,
            currentPath != null ? currentPath.size() : 0
        );
    }

    private void moveAlongReturnPath(GameObject parent) {
        if (returnPath != null && returnPathIndex < returnPath.size()) {
            moveToward(parent, returnPath.get(returnPathIndex).x, returnPath.get(returnPathIndex).y, returnSpeed);
        }
    }

    // ==========================================
    // HELPERS
    // ==========================================
    private boolean isLineOfSightClear(float x0, float y0, float x1, float y1) {
        if (walkableGrid == null) return true;
        int gx0 = pixelToTileX(x0), gy0 = pixelToTileY(y0);
        int gx1 = pixelToTileX(x1), gy1 = pixelToTileY(y1);
        int dx = Math.abs(gx1 - gx0), dy = -Math.abs(gy1 - gy0);
        int sx = gx0 < gx1 ? 1 : -1, sy = gy0 < gy1 ? 1 : -1;
        int err = dx + dy;
        int maxSteps = 200; // safety limit to prevent infinite loop
        while (maxSteps-- > 0) {
            if (gx0 < 0 || gy0 < 0) return false; // off-grid → blocked
            if (!isWalkableTile(gx0, gy0)) return false;
            if (gx0 == gx1 && gy0 == gy1) break;
            int e2 = 2 * err;
            if (e2 >= dy) { err += dy; gx0 += sx; }
            if (e2 <= dx) { err += dx; gy0 += sy; }
        }
        return true;
    }

    private boolean isWalkableTile(int gx, int gy) {
        if (walkableGrid == null) return true;
        if (gx < 0 || gx >= walkableGrid.length || gy < 0 || gy >= walkableGrid[0].length) return false;
        return walkableGrid[gx][gy];
    }

    private int pixelToTileX(float pixelX) { return (int)Math.floor(pixelX / cellSize); }
    private int pixelToTileY(float pixelY) { return (int)Math.floor(pixelY / cellSize); }
    private int tileToPixelCenterX(int tileX) { return tileX * cellSize + cellSize / 2; }
    private int tileToPixelCenterY(int tileY) { return tileY * cellSize + cellSize / 2; }
    private int clamp(int val, int min, int max) { return Math.max(min, Math.min(max, val)); }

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

    private List<BoundingBox> collectZombieObstacles(GameObject self) {
        if (EngineContext.getActiveScene() == null) return new ArrayList<>();
        List<BoundingBox> boxes = new ArrayList<>();
        for (EnemyAI z : allZombies) {
            if (z == this || z.gameObject == null) continue;
            GameObject go = z.gameObject;
            boxes.add(new BoundingBox(
                go.getGameObject_XPos() - 16, go.getGameObject_YPos() - 16, 32, 32));
        }
        return boxes;
    }

    @Override public int getExecutionOrder() { return 0; }
    @Override public int getRenderOrder() { return 3; }
}