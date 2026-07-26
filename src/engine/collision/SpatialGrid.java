package engine.collision;

import engine.math.BoundingBox;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Spatial grid for partitioning collision entries into cells.
 * <p>
 * Extracted from {@link engine.CollisionSystem} to separate the grid
 * partitioning logic from the collision orchestration.
 * </p>
 *
 * <p>Not thread-safe. Called from the main game thread only.</p>
 */
public final class SpatialGrid {

    /** Default spatial grid cell size (pixels). */
    private static final int DEFAULT_CELL_SIZE = 128;

    /** The spatial grid: maps cell key ("col,row") to list of entries. */
    private final Map<String, List<ColliderEntry>> grid = new HashMap<>();

    /** Cell size in pixels. */
    private final int cellSize;

    // ==========================================
    // CONSTRUCTION
    // ==========================================

    public SpatialGrid() {
        this(DEFAULT_CELL_SIZE);
    }

    public SpatialGrid(int cellSize) {
        this.cellSize = Math.max(16, cellSize);
    }

    // ==========================================
    // PUBLIC API
    // ==========================================

    /**
     * Clears all entries from the grid.
     */
    public void clear() {
        grid.clear();
    }

    /**
     * Bins an entry into the grid based on its current bounding box.
     */
    public void bin(ColliderEntry entry) {
        BoundingBox box = entry.box;
        int minCol = (int) (box.x / cellSize);
        int minRow = (int) (box.y / cellSize);
        int maxCol = (int) ((box.x + box.width - 1) / cellSize);
        int maxRow = (int) ((box.y + box.height - 1) / cellSize);
        for (int col = minCol; col <= maxCol; col++) {
            for (int row = minRow; row <= maxRow; row++) {
                String key = col + "," + row;
                grid.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
            }
        }
    }

    /**
     * Removes all occurrences of the given entry from the grid, then re-bins it
     * at its current position. Call after the entry's bounding box has been moved.
     */
    public void rebin(ColliderEntry entry) {
        // Remove from all cells
        for (List<ColliderEntry> cell : grid.values()) {
            cell.remove(entry);
        }
        // Re-insert at new position
        bin(entry);
    }

    /**
     * Returns all entries in cells that overlap the given bounding box.
     * Does NOT filter by overlap — returns all entries from intersected cells.
     */
    public List<ColliderEntry> getEntriesInRange(BoundingBox box) {
        List<ColliderEntry> result = new ArrayList<>();
        int minCol = (int) (box.x / cellSize);
        int minRow = (int) (box.y / cellSize);
        int maxCol = (int) ((box.x + box.width - 1) / cellSize);
        int maxRow = (int) ((box.y + box.height - 1) / cellSize);
        for (int col = minCol; col <= maxCol; col++) {
            for (int row = minRow; row <= maxRow; row++) {
                String key = col + "," + row;
                List<ColliderEntry> cell = grid.get(key);
                if (cell != null) {
                    result.addAll(cell);
                }
            }
        }
        return result;
    }

    /**
     * Returns all entries in cells that overlap the given bounding box,
     * excluding duplicates and the specified exclude object.
     */
    public List<ColliderEntry> getEntriesInRangeExcluding(BoundingBox box, Object exclude) {
        List<ColliderEntry> all = getEntriesInRange(box);
        List<ColliderEntry> result = new ArrayList<>();
        for (ColliderEntry e : all) {
            if (e.obj != exclude && !result.contains(e)) {
                result.add(e);
            }
        }
        return result;
    }

    public int getCellSize() {
        return cellSize;
    }
}