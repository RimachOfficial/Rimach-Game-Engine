package userScripts;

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
 * Demonstrates:
 *   - Patrol mode: move between two waypoints
 *   - Chase mode: detect player within range and pursue using A* pathfinding
 *   - Collision with player deals damage (via SendMessage)
 *   - Visual state indicator (patrol = blue, chase = red)
 * 
 * DEMO 1: Patrol between two waypoints
 * DEMO 2: Detection radius — chase player when close
 * DEMO 3: Pathfinding — navigate around obstacles toward the player
 * DEMO 4: Deal damage on contact with player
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

    // ==========================================
    // RUNTIME STATE
    // ==========================================
    private transient int waypointIndex = 0;
    private transient int waypointX1, waypointY1;
    private transient int waypointX2, waypointY2;
    private transient boolean waypointsInitialized = false;
    private transient List<Pathfinding.Point> currentPath = null;
    private transient int pathIndex = 0;
    private transient float contactTimer = 0f;

    @Override
    public void Update(GameObject parent) {
        // ---------------------------------------------------------------
        // DEMO 1: Initialize patrol waypoints around the enemy's start position
        // ---------------------------------------------------------------
        if (!waypointsInitialized) {
            waypointX1 = parent.getGameObject_XPos() - 100;
            waypointY1 = parent.getGameObject_YPos();
            waypointX2 = parent.getGameObject_XPos() + 100;
            waypointY2 = parent.getGameObject_YPos();
            waypointsInitialized = true;
            ConsolePanel.writeLine("EnemyAI: Patrol waypoints set for '" + parent.Get_GameObjectName() + "'.");
        }

        // Find the player
        GameObject player = GameObject.Find(playerObjectName);
        if (player == null) {
            // No player in scene — just patrol
            patrolMovement(parent);
            return;
        }

        // ---------------------------------------------------------------
        // DEMO 2: Calculate distance to player
        // ---------------------------------------------------------------
        float distToPlayer = MathUtils.distance(parent, player);

        if (distToPlayer <= detectionRange) {
            // ---------------------------------------------------------------
            // DEMO 3: CHASE MODE — use pathfinding if possible
            // ---------------------------------------------------------------
            chasePlayer(parent, player);
        } else {
            // PATROL MODE
            patrolMovement(parent);
        }

        // ---------------------------------------------------------------
        // DEMO 4: Deal contact damage while overlapping the player
        // ---------------------------------------------------------------
        UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
        if (collider != null && collider.isOverlapping(parent, player)) {
            contactTimer += 1f / 60f; // ~1 frame at 60 FPS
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

        // Draw state indicator
        GameObject player = GameObject.Find(playerObjectName);
        boolean isChasing = player != null && MathUtils.distance(parent, player) <= detectionRange;

        if (isChasing) {
            g2.setColor(Color.RED);
            g2.drawString("CHASING", x - 18, y - 30);
        } else {
            g2.setColor(Color.BLUE);
            g2.drawString("PATROL", x - 18, y - 30);
        }

        // Draw detection radius
        if (showDetectionRadius) {
            g2.setColor(new Color(255, 0, 0, 40));
            g2.fillOval((int) (x - detectionRange), (int) (y - detectionRange),
                         (int) (detectionRange * 2), (int) (detectionRange * 2));
            g2.setColor(new Color(255, 0, 0, 100));
            g2.drawOval((int) (x - detectionRange), (int) (y - detectionRange),
                         (int) (detectionRange * 2), (int) (detectionRange * 2));
        }

        // Draw path waypoints (if chasing with a path)
        if (currentPath != null && isChasing) {
            g2.setColor(Color.YELLOW);
            for (Pathfinding.Point p : currentPath) {
                g2.fillRect(p.x - 2, p.y - 2, 4, 4);
            }
        }
    }

    // ==========================================
    // PRIVATE BEHAVIORS
    // ==========================================

    /**
     * Moves between two waypoints in a straight line.
     */
    private void patrolMovement(GameObject parent) {
        int targetX = (waypointIndex == 0) ? waypointX1 : waypointX2;
        int targetY = (waypointIndex == 0) ? waypointY1 : waypointY2;

        int dx = Integer.signum(targetX - parent.getGameObject_XPos());
        int dy = Integer.signum(targetY - parent.getGameObject_YPos());

        // Move toward the current waypoint
        parent.setGameObject_XPos(parent.getGameObject_XPos() + dx * patrolSpeed);
        parent.setGameObject_YPos(parent.getGameObject_YPos() + dy * patrolSpeed);

        // Check if we've reached the waypoint (within 10px)
        float dist = MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(), targetX, targetY);
        if (dist < 10f) {
            waypointIndex = 1 - waypointIndex; // Toggle between 0 and 1
        }
    }

    /**
     * Chases the player using A* pathfinding on a dynamically built grid.
     * Falls back to direct movement if pathfinding fails.
     */
    private void chasePlayer(GameObject parent, GameObject player) {
        // Build a simple walkability grid around the enemy
        // Grid size: 40 cells x 30 cells, 20px per cell
        int cellSize = 20;
        int gridW = 40;
        int gridH = 30;

        boolean[][] grid = new boolean[gridW][gridH];
        // Default: everything walkable
        for (int i = 0; i < gridW; i++) {
            for (int j = 0; j < gridH; j++) {
                grid[i][j] = true;
            }
        }

        // Mark other collider objects as obstacles (simple approach)
        if (main.Main.activeScene != null) {
            for (GameObject obj : main.Main.activeScene.getAllGameObjectsFlat()) {
                if (obj == parent || obj == player) continue;
                UIColliderComponent otherCollider = obj.GetComponent(UIColliderComponent.class);
                if (otherCollider != null) {
                    int gx = obj.getGameObject_XPos() / cellSize;
                    int gy = obj.getGameObject_YPos() / cellSize;
                    if (gx >= 0 && gx < gridW && gy >= 0 && gy < gridH) {
                        grid[gx][gy] = false;
                    }
                }
            }
        }

        // Try to find a path
        List<Pathfinding.Point> path = Pathfinding.findPath(parent, player, grid, cellSize);

        if (path != null && !path.isEmpty()) {
            // Follow the path
            currentPath = path;
            pathIndex = 0;

            Pathfinding.Point nextWaypoint = path.get(pathIndex);
            int dx = Integer.signum(nextWaypoint.x - parent.getGameObject_XPos());
            int dy = Integer.signum(nextWaypoint.y - parent.getGameObject_YPos());

            parent.setGameObject_XPos(parent.getGameObject_XPos() + dx * chaseSpeed);
            parent.setGameObject_YPos(parent.getGameObject_YPos() + dy * chaseSpeed);

            // Advance waypoint when close
            if (MathUtils.distance(parent.getGameObject_XPos(), parent.getGameObject_YPos(),
                                    nextWaypoint.x, nextWaypoint.y) < cellSize) {
                pathIndex++;
            }
        } else {
            // Fallback: direct movement toward player
            currentPath = null;
            int dx = Integer.signum(player.getGameObject_XPos() - parent.getGameObject_XPos());
            int dy = Integer.signum(player.getGameObject_YPos() - parent.getGameObject_YPos());
            parent.setGameObject_XPos(parent.getGameObject_XPos() + dx * chaseSpeed);
            parent.setGameObject_YPos(parent.getGameObject_YPos() + dy * chaseSpeed);
        }
    }

    @Override
    public int getExecutionOrder() { return 0; }

    @Override
    public int getRenderOrder() { return 3; }
}