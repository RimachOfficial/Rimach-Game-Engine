package userScripts;

import components.TilemapComponent;
import components.UIColliderComponent;
import engine.BoundingBox;
import engine.GameObject;
import engine.MathUtils;
import engine.Pathfinding;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import main.ConsolePanel;

/**
 * Enemy AI Script — Patrol & Chase Behavior
 * 
 * Properly integrated with the tile system:
 *   - Patrol waypoints snapped to tile grid via TilemapComponent coordinate helpers
 *   - Walkability grid cached once from TilemapComponent.getCollisionGrid() (inverted)
 *   - Tile collision handled automatically by UIColliderComponent (attach it to the enemy
 *     in the scene so per-axis slide resolution just works)
 *   - Pathfinding runs on the full tile grid, not a local window
 *   - Dynamic obstacles (other colliders) are marked on each path recalc (every 0.25s)
 *   - Movement uses framerate-independent lerp for smooth, jitter-free motion
 * 
 * SETUP INSTRUCTIONS (attach to enemy GameObject):
 *   1. Add this EnemyAI script
 *   2. Add a UIColliderComponent (enableTileCollision = true, checkCorners = true)
 *   3. Add a SpriteComponent if you want a visual
 *   4. Make sure the scene has a GameObject with a TilemapComponent
 *   5. Set playerObjectName to the name of your player GameObject
 */
public class EnemyAI implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public int patrolSpeed = 2;
    public int chaseSpeed = 4;
    
    /** Distance in pixels at which the enemy starts chasing the player. */
    public float detectionRange = 150f;
    
    /** Damage dealt to the player on contact per second. */
    public int contactDamage = 10;
    
    /** Whether to draw the detection radius for debugging. */
    public boolean showDetectionRadius = true;
    
    /** Whether to draw the A* path waypoints for debugging. */
    public boolean showPath = true;
    
    /** Name of the player GameObject to chase. */
    public String playerObjectName = "Player";
    
    /**
     * Number of tiles the enemy patrols left/right of its starting tile column.
     * Patrol happens on the same tile row as the enemy's start position.
     */
    public int patrolTileRange = 3;

    /**
     * How quickly the enemy eases toward its target.
     * Higher = snappier, lower = floatier. 0.5f is a good default.
     */
    public float lerpSmoothFactor = 0.5f;

    // ==========================================
    // RUNTIME STATE (transient = not serialized)
    // ==========================================
    private transient int waypointIndex = 0;
    private transient int patrolTileX1, patrolTileY1;   // left patrol bound (tile coords)
    private transient int patrolTileX2, patrolTileY2;   // right patrol bound (tile coords)
    private transient boolean waypointsInitialized = false;
    private transient List<Pathfinding.Point> currentPath = null;
    private transient int currentPathIndex = 0;
    private transient float contactTimer = 0f;
    private transient long lastFrameNanos = System.nanoTime();
    private transient float cachedDeltaSec = 1f / 60f;
    private transient float recalculatePathTimer = 0f;
    private static final float PATH_RECALC_INTERVAL = 0.25f;
    
    // ---- Spawn position ----
    /** Pixel position where this enemy was spawned (used for pathfinding back). */
    private transient boolean spawnCaptured = false;
    private transient int spawnX, spawnY;
    private static final float RETURN_TO_SPAWN_DIST = 32f;  // pixels — close enough to resume patrol

    // ---- Path recalculation throttling — distance-based trigger ----
    /** Tracks the last target position that triggered a path recalc. */
    private transient int lastPathTargetX = Integer.MIN_VALUE;
    private transient int lastPathTargetY = Integer.MIN_VALUE;
    /** Minimum distance the target must move before a path recalc is forced (pixels). */
    private static final float PATH_RECALC_DIST_THRESHOLD = 32f;
    /** Distance tolerance for arriving at a waypoint (avoids exact-equality jitter). */
    private static final float WAYPOINT_ARRIVAL_TOLERANCE = 3.5f;

    // ---- Separation steering constants ----
    /** Radius for separation force (pixels). */
    private static final float SEPARATION_RADIUS = 40f;
    /** Strength of the separation repulsion force (pixels/sec). */
    private static final float SEPARATION_STRENGTH = 30f;

    // ---- Return-to-spawn pathfinding ----
    private transient List<Pathfinding.Point> returnToSpawnPath = null;
    private transient int returnToSpawnPathIndex = 0;
    private transient float returnPathRecalcTimer = 0f;
    private transient boolean isReturningToSpawn = false;

    // ---- Tilemap integration ----
    private transient TilemapComponent tilemap = null;
    private transient boolean[][] walkableGrid = null;  // true = walkable (inverted from collision)
    private transient int cellSize = 32;                // cached tile width/height
    private transient boolean tilemapInitAttempted = false;

    // ==========================================
    // ScriptObject LIFECYCLE
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        // --- Compute delta time FIRST so all movement methods can use it ---
        long now = System.nanoTime();
        cachedDeltaSec = Math.min((now - lastFrameNanos) / 1_000_000_000f, 0.1f);
        lastFrameNanos = now;

        // --- Lazy init tilemap reference ---
        if (!tilemapInitAttempted) {
            tilemap = findTilemapComponent();
            if (tilemap != null) {
                cellSize = tilemap.getTileWidth(); // TilemapComponent uses tile dimensions
                cacheWalkabilityGrid();
                ConsolePanel.writeLine("EnemyAI: Tilemap found, cell size = " + cellSize);
            }
            tilemapInitAttempted = true;
        }

        // --- Capture spawn position (first Update) ---
        if (!spawnCaptured) {
            spawnX = parent.getGameObject_XPos();
            spawnY = parent.getGameObject_YPos();
            spawnCaptured = true;
            ConsolePanel.writeLine("EnemyAI: Spawn captured at (" + spawnX + ", " + spawnY + ")");
        }

        // --- Lazy init patrol waypoints in TILE coords ---
        if (!waypointsInitialized) {
            initPatrolWaypoints(parent);
            waypointsInitialized = true;
        }

        // --- Find the player ---
        GameObject player = GameObject.Find(playerObjectName);
        if (player == null) {
            returnToSpawn(parent);
            return;
        }

        // --- Decide mode: chase or return to spawn ---
        float distToPlayer = MathUtils.distance(parent, player);

        if (distToPlayer <= detectionRange) {
            // In range — chase the player
            isReturningToSpawn = false;
            currentPath = null;
            chasePlayer(parent, player);
        } else if (isReturningToSpawn) {
            // Already returning — continue pathfinding back
            returnToSpawn(parent);
        } else {
            // Player out of range — start returning to spawn
            float distToSpawn = MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(), spawnX, spawnY);
            if (distToSpawn > RETURN_TO_SPAWN_DIST) {
                isReturningToSpawn = true;
                currentPath = null;
                returnToSpawn(parent);
            } else {
                // Already at spawn zone — normal patrol
                currentPath = null;
                patrolMovement(parent);
            }
        }

        // --- Contact damage (DEMO 4) ---
        UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
        if (collider != null && collider.isOverlapping(parent, player)) {
            contactTimer += cachedDeltaSec;
            if (contactTimer >= 1.0f) {
                contactTimer = 0f;
                player.SendMessage("TakeDamage", contactDamage);
                ConsolePanel.writeLine("EnemyAI: Dealt " + contactDamage + " damage to player!");
            }
        } else {
            contactTimer = 0f;
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();

        GameObject player = GameObject.Find(playerObjectName);
        boolean isChasing = player != null && MathUtils.distance(parent, player) <= detectionRange;

        g2.setColor(isChasing ? Color.RED : Color.BLUE);
        g2.drawString(isChasing ? "CHASING" : "PATROL", x - 18, y - 30);

        // Detection radius
        if (showDetectionRadius) {
            g2.setColor(new Color(255, 0, 0, 40));
            g2.fillOval((int) (x - detectionRange), (int) (y - detectionRange),
                         (int) (detectionRange * 2), (int) (detectionRange * 2));
            g2.setColor(new Color(255, 0, 0, 100));
            g2.drawOval((int) (x - detectionRange), (int) (y - detectionRange),
                         (int) (detectionRange * 2), (int) (detectionRange * 2));
        }

        // Path waypoints
        if (showPath && currentPath != null && isChasing) {
            g2.setColor(Color.YELLOW);
            for (Pathfinding.Point p : currentPath) {
                g2.fillRect(p.x - 2, p.y - 2, 4, 4);
            }
        }
    }

    // ==========================================
    // TILEMAP INTEGRATION
    // ==========================================

    /**
     * Finds the first TilemapComponent in the active scene.
     */
    private TilemapComponent findTilemapComponent() {
        if (main.Main.activeScene == null) return null;
        for (GameObject obj : main.Main.activeScene.getAllGameObjectsFlat()) {
            TilemapComponent tm = obj.GetComponent(TilemapComponent.class);
            if (tm != null) return tm;
        }
        return null;
    }

    /**
     * Loads the collision grid from the tilemap and inverts it
     * (collision=true → blocked, we need walkable=true).
     */
    private void cacheWalkabilityGrid() {
        if (tilemap == null) return;
        boolean[][] collision = tilemap.getCollisionGrid();
        if (collision == null || collision.length == 0) return;

        int w = collision.length;
        int h = collision[0].length;
        walkableGrid = new boolean[w][h];
        for (int col = 0; col < w; col++) {
            for (int row = 0; row < h; row++) {
                walkableGrid[col][row] = !collision[col][row];
            }
        }
    }

    /**
     * Converts a world pixel position to tile column.
     */
    private int pixelToTileX(float pixelX) {
        return (int) (pixelX / cellSize);
    }

    /**
     * Converts a world pixel position to tile row.
     */
    private int pixelToTileY(float pixelY) {
        return (int) (pixelY / cellSize);
    }

    /**
     * Converts a tile column to the pixel center of that tile.
     */
    private int tileToPixelCenterX(int tileX) {
        return tileX * cellSize + cellSize / 2;
    }

    /**
     * Converts a tile row to the pixel center of that tile.
     */
    private int tileToPixelCenterY(int tileY) {
        return tileY * cellSize + cellSize / 2;
    }

    // ==========================================
    // UTILITY — Framerate-independent lerp coefficient
    // ==========================================

    /**
     * Returns a framerate-independent lerp coefficient for exponential ease-toward.
     * 
     * Formula: t = 1 - 0.5^(speed * delta * factor)
     * 
     * This gives smooth movement that naturally slows as it approaches the target,
     * without any visible snapping when the target changes mid-frame.
     *
     * @param speed  the configured movement speed (pixels/second conceptually)
     * @param factor the smoothness factor (higher = snappier)
     * @return a value in [0, 1) suitable for MathUtils.lerp()
     */
    private float lerpCoeff(int speed, float factor) {
        return 1.0f - (float) Math.pow(0.5f, speed * cachedDeltaSec * factor);
    }

    // ==========================================
    // PATROL (tile-based, lerp-smoothed)
    // ==========================================

    /**
     * Initializes patrol waypoints from the enemy's starting pixel position,
     * snapped to the nearest tile and spanning patrolTileRange tiles left/right
     * along the same row.
     */
    private void initPatrolWaypoints(GameObject parent) {
        // Snap start position to tile grid
        int startTileX = pixelToTileX(parent.getGameObject_XPos());
        int startTileY = pixelToTileY(parent.getGameObject_YPos());

        patrolTileX1 = startTileX - patrolTileRange;
        patrolTileY1 = startTileY;
        patrolTileX2 = startTileX + patrolTileRange;
        patrolTileY2 = startTileY;

        // Clamp to map bounds
        if (tilemap != null) {
            int mapW = tilemap.getMapWidth();
            int mapH = tilemap.getMapHeight();
            patrolTileX1 = Math.max(0, Math.min(mapW - 1, patrolTileX1));
            patrolTileX2 = Math.max(0, Math.min(mapW - 1, patrolTileX2));
            patrolTileY1 = Math.max(0, Math.min(mapH - 1, patrolTileY1));
            patrolTileY2 = Math.max(0, Math.min(mapH - 1, patrolTileY2));
        }

        waypointIndex = 0;
        ConsolePanel.writeLine("EnemyAI: Patrol tile bounds — X [" + patrolTileX1 + ".." + patrolTileX2
            + "], Y=" + patrolTileY1);
    }

    /**
     * Smoothly eases toward the current patrol waypoint (tile pixel-center).
     * Once close enough, flips to the next patrol waypoint.
     */
    private void patrolMovement(GameObject parent) {
        int targetTileX = (waypointIndex == 0) ? patrolTileX1 : patrolTileX2;
        int targetTileY = patrolTileY1;

        int targetPixelX = tileToPixelCenterX(targetTileX);
        int targetPixelY = tileToPixelCenterY(targetTileY);

        float cx = parent.getGameObject_XPos();
        float cy = parent.getGameObject_YPos();

        float t = lerpCoeff(patrolSpeed, lerpSmoothFactor);
        float nx = MathUtils.lerp(cx, targetPixelX, t);
        float ny = MathUtils.lerp(cy, targetPixelY, t);

        parent.setGameObject_XPos(Math.round(nx));
        parent.setGameObject_YPos(Math.round(ny));

        float dist = MathUtils.distance(nx, ny, targetPixelX, targetPixelY);
        if (dist < cellSize / 2f) {
            waypointIndex = 1 - waypointIndex;
        }
    }

    // ==========================================
    // CHASE WITH A* PATHFINDING (lerp-smoothed)
    // ==========================================

    /**
     * Chases the player using A* pathfinding on the tile grid.
     * Walkability grid is cached from the tilemap; dynamic obstacles
     * (other colliders) are marked on each recalc.
     * Tile collision is delegated to UIColliderComponent.
     * Movement uses framerate-independent lerp to avoid jitter.
     */
    private void chasePlayer(GameObject parent, GameObject player) {
        recalculatePathTimer += cachedDeltaSec;

        boolean needsRecalc = (currentPath == null || currentPathIndex >= currentPath.size());
        if (!needsRecalc && recalculatePathTimer >= PATH_RECALC_INTERVAL) {
            needsRecalc = true;
        }
        // Distance-based trigger: recalculate if player moved significantly
        if (!needsRecalc) {
            int playerGX = player.getGameObject_XPos();
            int playerGY = player.getGameObject_YPos();
            float d = MathUtils.distance(lastPathTargetX, lastPathTargetY, playerGX, playerGY);
            if (d > PATH_RECALC_DIST_THRESHOLD) {
                needsRecalc = true;
            }
        }

        if (needsRecalc) {
            recalculatePathTimer = 0f;
            currentPathIndex = 0;
            lastPathTargetX = player.getGameObject_XPos();
            lastPathTargetY = player.getGameObject_YPos();

            // If no walkability grid is available, fall back to direct movement
            if (walkableGrid == null || tilemap == null) {
                currentPath = null;
                moveDirectlyToward(parent, player);
                return;
            }

            // Build grid with dynamic obstacles via shared Pathfinding helper (DRY)
            List<BoundingBox> obstacles = collectObstacleBoxes(parent, player);
            boolean[][] grid = Pathfinding.buildGridWithObstacles(walkableGrid, obstacles, cellSize);
            int gridW = grid.length;
            int gridH = grid[0].length;

            // Convert pixel positions to tile coords, clamped to grid
            int startGX = Math.max(0, Math.min(gridW - 1, pixelToTileX(parent.getGameObject_XPos())));
            int startGY = Math.max(0, Math.min(gridH - 1, pixelToTileY(parent.getGameObject_YPos())));
            int endGX   = Math.max(0, Math.min(gridW - 1, pixelToTileX(player.getGameObject_XPos())));
            int endGY   = Math.max(0, Math.min(gridH - 1, pixelToTileY(player.getGameObject_YPos())));

            // A* in tile coords
            List<Pathfinding.Point> tilePath = Pathfinding.findPath(startGX, startGY, endGX, endGY, grid);

            if (tilePath != null && !tilePath.isEmpty()) {
                // Convert tile coords to world pixel centers
                currentPath = new java.util.ArrayList<>(tilePath.size());
                for (Pathfinding.Point p : tilePath) {
                    currentPath.add(new Pathfinding.Point(
                        tileToPixelCenterX(p.x),
                        tileToPixelCenterY(p.y)
                    ));
                }
            } else {
                currentPath = null;
            }
        }

        // Follow path or fall back to direct movement
        if (currentPath != null && currentPathIndex < currentPath.size()) {
            followPath(parent);
        } else {
            currentPath = null;
            // FIX: Do not forcefully move directly if the path is blocked.
            // If the player is unreachable, the AI should wait/idle instead of
            // violently lerping into solid walls.
            // REMOVED: moveDirectlyToward(parent, player);
        }
    }

    /**
     * Smoothly eases toward the next waypoint in the current path.
     * Advances to the next waypoint when the enemy is close enough.
     * Uses distance tolerance to prevent node overshooting jitter,
     * and adds separation steering to prevent enemy stacking.
     */
    private void followPath(GameObject parent) {
        if (currentPath == null || currentPathIndex >= currentPath.size()) return;

        Pathfinding.Point target = currentPath.get(currentPathIndex);

        float cx = parent.getGameObject_XPos();
        float cy = parent.getGameObject_YPos();

        // --- Apply separation steering force (anti-stacking) ---
        float sepX = 0f, sepY = 0f;
        if (main.Main.activeScene != null) {
            for (GameObject other : main.Main.activeScene.getAllGameObjectsFlat()) {
                if (other == parent) continue;
                // Only separate from other enemies (objects with EnemyAI)
                if (other.GetComponent(EnemyAI.class) == null) continue;

                float dx = parent.getGameObject_XPos() - other.getGameObject_XPos();
                float dy = parent.getGameObject_YPos() - other.getGameObject_YPos();
                float dist = MathUtils.distance(0, 0, dx, dy);
                if (dist > 0 && dist < SEPARATION_RADIUS) {
                    float strength = (1f - dist / SEPARATION_RADIUS) * SEPARATION_STRENGTH * cachedDeltaSec;
                    sepX += (dx / dist) * strength;
                    sepY += (dy / dist) * strength;
                }
            }
        }

        float t = lerpCoeff(chaseSpeed, lerpSmoothFactor);
        float nx = MathUtils.lerp(cx, target.x + sepX, t);
        float ny = MathUtils.lerp(cy, target.y + sepY, t);

        parent.setGameObject_XPos(Math.round(nx));
        parent.setGameObject_YPos(Math.round(ny));

        // Distance-tolerance arrival check — prevents oscillation jitter
        float distToTarget = MathUtils.distance(nx, ny, target.x, target.y);
        if (distToTarget <= WAYPOINT_ARRIVAL_TOLERANCE) {
            currentPathIndex++;
        }
    }

    /**
     * Direct line-of-sight movement toward the player (fallback when no path exists).
     * Uses lerp for smooth motion.
     */
    private void moveDirectlyToward(GameObject parent, GameObject player) {
        float cx = parent.getGameObject_XPos();
        float cy = parent.getGameObject_YPos();

        float t = lerpCoeff(chaseSpeed, lerpSmoothFactor);
        float nx = MathUtils.lerp(cx, player.getGameObject_XPos(), t);
        float ny = MathUtils.lerp(cy, player.getGameObject_YPos(), t);

        parent.setGameObject_XPos(Math.round(nx));
        parent.setGameObject_YPos(Math.round(ny));
    }

    // ==========================================
    // RETURN TO SPAWN WITH A* PATHFINDING (lerp-smoothed)
    // ==========================================

    /**
     * Pathfinds back to the spawn position using A*, same grid logic as chasePlayer.
     * Once close enough to spawn, resumes normal patrol mode.
     * Movement uses framerate-independent lerp.
     */
    private void returnToSpawn(GameObject parent) {
        returnPathRecalcTimer += cachedDeltaSec;
        boolean needsRecalc = (returnToSpawnPath == null || returnToSpawnPathIndex >= returnToSpawnPath.size());
        if (!needsRecalc && returnPathRecalcTimer >= PATH_RECALC_INTERVAL) {
            needsRecalc = true;
        }

        // Check if we've arrived at spawn
        float distToSpawn = MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(), spawnX, spawnY);
        if (distToSpawn <= RETURN_TO_SPAWN_DIST) {
            // Arrived — snap precisely and resume patrol
            parent.setGameObject_XPos(spawnX);
            parent.setGameObject_YPos(spawnY);
            isReturningToSpawn = false;
            returnToSpawnPath = null;
            ConsolePanel.writeLine("EnemyAI: Returned to spawn, resuming patrol.");
            return;
        }

        if (needsRecalc) {
            returnPathRecalcTimer = 0f;
            returnToSpawnPathIndex = 0;

            // Fallback if no walkability grid
            if (walkableGrid == null || tilemap == null) {
                returnToSpawnPath = null;
                moveDirectlyTowardPoint(parent, spawnX, spawnY, patrolSpeed);
                return;
            }

            // Build grid with dynamic obstacles via shared Pathfinding helper (DRY)
            List<BoundingBox> obstacles = collectObstacleBoxes(parent, null);
            boolean[][] grid = Pathfinding.buildGridWithObstacles(walkableGrid, obstacles, cellSize);
            int gridW = grid.length;
            int gridH = grid[0].length;

            // Convert positions to tile coords
            int startGX = Math.max(0, Math.min(gridW - 1, pixelToTileX(parent.getGameObject_XPos())));
            int startGY = Math.max(0, Math.min(gridH - 1, pixelToTileY(parent.getGameObject_YPos())));
            int endGX   = Math.max(0, Math.min(gridW - 1, pixelToTileX(spawnX)));
            int endGY   = Math.max(0, Math.min(gridH - 1, pixelToTileY(spawnY)));

            List<Pathfinding.Point> tilePath = Pathfinding.findPath(startGX, startGY, endGX, endGY, grid);

            if (tilePath != null && !tilePath.isEmpty()) {
                returnToSpawnPath = new java.util.ArrayList<>(tilePath.size());
                for (Pathfinding.Point p : tilePath) {
                    returnToSpawnPath.add(new Pathfinding.Point(
                        tileToPixelCenterX(p.x),
                        tileToPixelCenterY(p.y)
                    ));
                }
            } else {
                returnToSpawnPath = null;
            }
        }

        // Follow the path or fallback to direct movement
        if (returnToSpawnPath != null && returnToSpawnPathIndex < returnToSpawnPath.size()) {
            returnToSpawnFollowPath(parent);
        } else {
            returnToSpawnPath = null;
            // FIX: Prevent blind wall-ramming when returning to spawn.
            // REMOVED: moveDirectlyTowardPoint(parent, spawnX, spawnY, patrolSpeed);
        }
    }

    /**
     * Smoothly eases toward the next waypoint on the return-to-spawn path.
     */
    private void returnToSpawnFollowPath(GameObject parent) {
        if (returnToSpawnPath == null || returnToSpawnPathIndex >= returnToSpawnPath.size()) return;

        Pathfinding.Point target = returnToSpawnPath.get(returnToSpawnPathIndex);

        float cx = parent.getGameObject_XPos();
        float cy = parent.getGameObject_YPos();

        float t = lerpCoeff(patrolSpeed, lerpSmoothFactor);
        float nx = MathUtils.lerp(cx, target.x, t);
        float ny = MathUtils.lerp(cy, target.y, t);

        parent.setGameObject_XPos(Math.round(nx));
        parent.setGameObject_YPos(Math.round(ny));

        float distToTarget = MathUtils.distance(nx, ny, target.x, target.y);
        if (distToTarget <= 1.5f) {
            returnToSpawnPathIndex++;
        }
    }

    /**
     * Direct line-of-sight movement toward a target pixel position (fallback).
     * Uses lerp for smooth motion.
     */
    private void moveDirectlyTowardPoint(GameObject parent, int targetX, int targetY, int speed) {
        float cx = parent.getGameObject_XPos();
        float cy = parent.getGameObject_YPos();

        float t = lerpCoeff(speed, lerpSmoothFactor);
        float nx = MathUtils.lerp(cx, targetX, t);
        float ny = MathUtils.lerp(cy, targetY, t);

        parent.setGameObject_XPos(Math.round(nx));
        parent.setGameObject_YPos(Math.round(ny));
    }

    // ==========================================
    // SHARED HELPERS
    // ==========================================

    /**
     * Collects the world-space bounding boxes of all objects in the active scene
     * that have a UIColliderComponent, excluding {@code parent} itself.
     * When {@code player} is non-null, it is also excluded (e.g. during chase).
     * Used by both chasePlayer() and returnToSpawn() via Pathfinding.buildGridWithObstacles().
     *
     * @param parent the enemy GameObject (excluded from obstacles)
     * @param player the player GameObject (excluded from obstacles, may be null)
     * @return a list of BoundingBoxes of collider objects to treat as blocked
     */
    private List<BoundingBox> collectObstacleBoxes(GameObject parent, GameObject player) {
        List<BoundingBox> boxes = new ArrayList<>();
        if (main.Main.activeScene == null) return boxes;

        for (GameObject obj : main.Main.activeScene.getAllGameObjectsFlat()) {
            if (obj == parent) continue;
            if (player != null && obj == player) continue;
            UIColliderComponent otherCollider = obj.GetComponent(UIColliderComponent.class);
            if (otherCollider != null) {
                boxes.add(otherCollider.getBoundingBox(obj));
            }
        }
        return boxes;
    }

    // ==========================================
    // ScriptObject DEFAULTS
    // ==========================================

    @Override
    public int getExecutionOrder() { return 0; }

    @Override
    public int getRenderOrder() { return 3; }
}
