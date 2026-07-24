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

        /** Number of tile columns in the tileset image. */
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