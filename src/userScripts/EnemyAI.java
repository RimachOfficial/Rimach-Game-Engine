package userScripts;

import components.TilemapComponent;
import components.UIColliderComponent;
import engine.GameObject;
import engine.MathUtils;
import engine.Pathfinding;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;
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
    
    /** Name of the player GameObject to chase. */
    public String playerObjectName = "Player";
    
    /**
     * Number of tiles the enemy patrols left/right of its starting tile column.
     * Patrol happens on the same tile row as the enemy's start position.
     */
    public int patrolTileRange = 3;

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

        // --- Lazy init patrol waypoints in TILE coords ---
        if (!waypointsInitialized) {
            initPatrolWaypoints(parent);
            waypointsInitialized = true;
        }

        // --- Find the player ---
        GameObject player = GameObject.Find(playerObjectName);
        if (player == null) {
            patrolMovement(parent);
            return;
        }

        // --- Decide mode: patrol or chase ---
        float distToPlayer = MathUtils.distance(parent, player);

        if (distToPlayer <= detectionRange) {
            chasePlayer(parent, player);
        } else {
            currentPath = null;
            patrolMovement(parent);
        }

        // --- Contact damage (DEMO 4) ---
        long now = System.nanoTime();
        cachedDeltaSec = Math.min((now - lastFrameNanos) / 1_000_000_000f, 0.1f);
        lastFrameNanos = now;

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
        if (currentPath != null && isChasing) {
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
    // PATROL (tile-based)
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
     * Moves toward the current patrol waypoint (in tile pixel centers).
     */
    private void patrolMovement(GameObject parent) {
        int targetTileX = (waypointIndex == 0) ? patrolTileX1 : patrolTileX2;
        int targetTileY = patrolTileY1;

        int targetPixelX = tileToPixelCenterX(targetTileX);
        int targetPixelY = tileToPixelCenterY(targetTileY);

        int dx = Integer.signum(targetPixelX - parent.getGameObject_XPos());
        int dy = Integer.signum(targetPixelY - parent.getGameObject_YPos());

        parent.setGameObject_XPos(parent.getGameObject_XPos() + dx * patrolSpeed);
        parent.setGameObject_YPos(parent.getGameObject_YPos() + dy * patrolSpeed);

        float dist = MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(),
                                        targetPixelX, targetPixelY);
        if (dist < cellSize / 2f) {
            waypointIndex = 1 - waypointIndex;
        }
    }

    // ==========================================
    // CHASE WITH A* PATHFINDING
    // ==========================================

    /**
     * Chases the player using A* pathfinding on the tile grid.
     * Walkability grid is cached from the tilemap; dynamic obstacles
     * (other colliders) are marked on each recalc.
     * Tile collision is delegated to UIColliderComponent.
     */
    private void chasePlayer(GameObject parent, GameObject player) {
        recalculatePathTimer += cachedDeltaSec;

        boolean needsRecalc = (currentPath == null || currentPathIndex >= currentPath.size());
        if (!needsRecalc && recalculatePathTimer >= PATH_RECALC_INTERVAL) {
            needsRecalc = true;
        }

        if (needsRecalc) {
            recalculatePathTimer = 0f;
            currentPathIndex = 0;

            // If no walkability grid is available, fall back to direct movement
            if (walkableGrid == null || tilemap == null) {
                currentPath = null;
                moveDirectlyToward(parent, player);
                return;
            }

            int gridW = walkableGrid.length;
            int gridH = walkableGrid[0].length;

            // Clone the walkability grid so we can mark dynamic obstacles without
            // corrupting the cached base grid
            boolean[][] grid = new boolean[gridW][gridH];
            for (int i = 0; i < gridW; i++) {
                System.arraycopy(walkableGrid[i], 0, grid[i], 0, gridH);
            }

            // --- Mark other collider objects as obstacles ---
            if (main.Main.activeScene != null) {
                for (GameObject obj : main.Main.activeScene.getAllGameObjectsFlat()) {
                    if (obj == parent || obj == player) continue;
                    UIColliderComponent otherCollider = obj.GetComponent(UIColliderComponent.class);
                    if (otherCollider != null) {
                        engine.BoundingBox box = otherCollider.getBoundingBox(obj);
                        int minGX = Math.max(0, pixelToTileX(box.x));
                        int minGY = Math.max(0, pixelToTileY(box.y));
                        int maxGX = Math.min(gridW - 1, pixelToTileX(box.x + box.width - 1));
                        int maxGY = Math.min(gridH - 1, pixelToTileY(box.y + box.height - 1));
                        for (int gx = minGX; gx <= maxGX; gx++) {
                            for (int gy = minGY; gy <= maxGY; gy++) {
                                grid[gx][gy] = false;
                            }
                        }
                    }
                }
            }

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
            followPath(parent, player);
        } else {
            currentPath = null;
            moveDirectlyToward(parent, player);
        }
    }

    /**
     * Follows the current path pixel-by-pixel toward the next waypoint.
     */
    private void followPath(GameObject parent, GameObject player) {
        Pathfinding.Point target = currentPath.get(currentPathIndex);
        float distToTarget = MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(),
                                                 target.x, target.y);

        if (distToTarget <= 1.5f || distToTarget < chaseSpeed) {
            parent.setGameObject_XPos(target.x);
            parent.setGameObject_YPos(target.y);
            currentPathIndex++;
        }

        if (currentPathIndex < currentPath.size()) {
            target = currentPath.get(currentPathIndex);
            int dx = Integer.signum(target.x - parent.getGameObject_XPos());
            int dy = Integer.signum(target.y - parent.getGameObject_YPos());
            parent.setGameObject_XPos(parent.getGameObject_XPos() + dx * chaseSpeed);
            parent.setGameObject_YPos(parent.getGameObject_YPos() + dy * chaseSpeed);
        }
    }

    /**
     * Direct line-of-sight movement toward the player (fallback when no path exists).
     */
    private void moveDirectlyToward(GameObject parent, GameObject player) {
        int dx = Integer.signum(player.getGameObject_XPos() - parent.getGameObject_XPos());
        int dy = Integer.signum(player.getGameObject_YPos() - parent.getGameObject_YPos());
        parent.setGameObject_XPos(parent.getGameObject_XPos() + dx * chaseSpeed);
        parent.setGameObject_YPos(parent.getGameObject_YPos() + dy * chaseSpeed);
    }

    // ==========================================
    // ScriptObject DEFAULTS
    // ==========================================

    @Override
    public int getExecutionOrder() { return 0; }

    @Override
    public int getRenderOrder() { return 3; }
}