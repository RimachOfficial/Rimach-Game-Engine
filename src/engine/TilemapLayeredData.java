package engine;

import java.util.List;

/**
 * Pure-data container for a multi-layer tilemap loaded from an external JSON file.
 * <p>
 * This replaces the single-layer {@link TilemapData} format with support for
 * multiple named layers, each with its own tileset and per-tile collision grid.
 * All layers share the same tile dimensions and map dimensions.
 * </p>
 *
 * <h3>JSON format (example)</h3>
 * <pre>{@code
 * {
 *   "tileWidth": 32,
 *   "tileHeight": 32,
 *   "mapWidth": 20,
 *   "mapHeight": 15,
 *   "layers": [
 *     {
 *       "name": "Ground",
 *       "tiles": [[0,0,0,1,2,...], ...],
 *       "tileSetTexturePath": "terrain.png",
 *       "tileSetColumns": 8,
 *       "hasCollision": false,
 *       "collision": null
 *     },
 *     {
 *       "name": "Walls",
 *       "tiles": [[-1,-1,...], ...],
 *       "tileSetTexturePath": "walls.png",
 *       "tileSetColumns": 4,
 *       "hasCollision": false,
 *       "collision": [[false,false,true,true,...], ...]
 *     }
 *   ]
 * }
 * }</pre>
 *
 * <p><b>Tile ID convention:</b></p>
 * <ul>
 *   <li>{@code -1} = empty cell (nothing rendered)</li>
 *   <li>{@code 0} and above = index into the layer's tileset grid.</li>
 * </ul>
 *
 * <p><b>Per-layer tile size:</b> By default all layers share the file-level
 * {@code tileWidth}/{@code tileHeight}. A layer may override this with
 * {@link Layer#tileWidth}/{@link Layer#tileHeight} (0/absent = fall back to the
 * shared file-level size). Tiles on a layer that uses a different tile size are
 * still laid out on the shared map grid, so layers should normally use the same
 * tile size as the map grid.</p>
 *
 * <p><b>Per-layer slicing config:</b> Each layer stores its own manual slicing
 * grid so the editor can reproduce the exact tileset layout without fragile
 * auto-detection. The layer-level {@code tileSetColumns} is kept as a fast path;
 * if {@code slicingConfig} is present it takes precedence.</p>
 *
 * <p><b>Collision:</b> Each layer supports both a legacy {@code hasCollision}
 * boolean flag (layer-wide, all painted tiles blocked) and a per-tile
 * {@code collision} boolean grid {@code [col][row]}. If the per-tile grid is
 * non-null, it takes precedence over the layer-wide flag. During pathfinding,
 * a tile is blocked if <b>any</b> layer considers it blocked.</p>
 */
public class TilemapLayeredData {

    // ==========================================
    // SHARED DIMENSIONS (all layers use the same)
    // ==========================================

    /** Width of a single tile in world pixels. */
    public int tileWidth = 32;

    /** Height of a single tile in world pixels. */
    public int tileHeight = 32;

    /** Number of columns in the tile grid (map width in tiles). */
    public int mapWidth;

    /** Number of rows in the tile grid (map height in tiles). */
    public int mapHeight;

    // ==========================================
    // LAYER DATA
    // ==========================================

    /** Ordered list of layers (index 0 = bottom/background). */
    public List<Layer> layers;

    /**
     * A single tilemap layer with its own tileset and collision data.
     */
    public static class Layer {
        /** Display name for this layer (e.g. "Ground", "Walls", "Objects"). */
        public String name;

        /**
         * Tile ID grid stored as {@code [col][row]}.
         * A value of -1 indicates an empty cell.
         */
        public int[][] tiles;

        /**
         * Path to the tileset image for this layer.
         * Resolved relative to textures directory (same as TilemapData).
         */
        public String tileSetTexturePath;

        /** Number of tile columns in the tileset image (derived from the slicing grid). */
        public int tileSetColumns;

        /**
         * Layer-wide collision flag (legacy).
         * When true and {@link #collision} is null, all painted tiles on this
         * layer are considered blocked.
         */
        public boolean hasCollision;

        /**
         * Per-tile collision grid {@code [col][row]}.
         * <code>true</code> = blocked, <code>false</code> = passable.
         * When non-null, this takes precedence over {@link #hasCollision}.
         * When null, the layer-wide flag is used instead.
         */
        public boolean[][] collision;

        /**
         * Optional per-layer tile width override.
         * 0 (or absent) = fall back to the shared file-level {@code tileWidth}.
         * Each layer normally paints on the shared map grid, so this should
         * normally match the map's tile size.
         */
        public int tileWidth;

        /**
         * Optional per-layer tile height override.
         * 0 (or absent) = fall back to the shared file-level {@code tileHeight}.
         */
        public int tileHeight;

        /**
         * Optional manual slicing grid for the layer's tileset, mirroring the
         * Sprite Sheet Editor ({@code columns, rows, frameWidth, frameHeight,
         * offsetX, offsetY, spacingX, spacingY, columnsOverride}).
         * When present, this full grid definition takes precedence over
         * {@link #tileSetColumns}. Absent (null) = legacy column-only format.
         */
        public SlicingConfig slicingConfig;
    }

    /**
     * A manual slicing grid for a layer's tileset, matching the Sprite Sheet
     * Editor's grid model. Tile ID N maps to frame N in row-major order.
     */
    public static class SlicingConfig {
        /** Number of columns in the tileset grid. */
        public int columns;

        /** Number of rows in the tileset grid. */
        public int rows;

        /** Tile/frame width in pixels (source rect width on the tileset). */
        public int frameWidth;

        /** Tile/frame height in pixels (source rect height on the tileset). */
        public int frameHeight;

        /** Horizontal pixel offset before the first tile column. */
        public int offsetX;

        /** Vertical pixel offset before the first tile row. */
        public int offsetY;

        /** Horizontal gap between tile columns. */
        public int spacingX;

        /** Vertical gap between tile rows. */
        public int spacingY;

        /**
         * Legacy fast-path columns value. When set > 0, the runtime renderer can
         * use it directly; otherwise it is recomputed from the grid definition
         * as {@code (spacingX == 0) ? gridColumns : -1} (see renderer contract).
         */
        public int columnsOverride;

        public SlicingConfig() {}

        /**
         * Computes how many columns tile ID N uses in the tileset.
         * When spacingX == 0 the grid is perfectly tileable column-wise, so the
         * runtime uses {@code gridColumns}; otherwise frames are explicitly
         * defined and the renderer must compute each frame's source rect from
         * the grid parameters (columnsOverride < 0 signals that mode).
         *
         * @return the tileSetColumns value the runtime renderer should use
         */
        public int computeTileSetColumns() {
            // Explicit-grid mode: the renderer/editor must compute each frame's
            // source rect from the grid parameters. A stale columnsOverride must
            // never force the legacy fast path when horizontal spacing is set,
            // or tile IDs would wrap by the wrong column count and sample
            // out-of-range/clipped source rects.
            if (spacingX != 0) return -1;
            if (columnsOverride > 0) return columnsOverride;
            return Math.max(1, columns);
        }
    }

    // ==========================================
    // VALIDATION
    // ==========================================

    /**
     * Returns true if the layered tilemap data is usable.
     */
    public boolean isValid() {
        if (tileWidth <= 0 || tileHeight <= 0) return false;
        if (mapWidth <= 0 || mapHeight <= 0) return false;
        if (layers == null || layers.isEmpty()) return false;

        for (Layer layer : layers) {
            if (layer.tiles == null || layer.tiles.length < mapWidth) return false;
            if (layer.tiles.length > 0 && (layer.tiles[0] == null || layer.tiles[0].length < mapHeight)) return false;
        }
        return true;
    }
}