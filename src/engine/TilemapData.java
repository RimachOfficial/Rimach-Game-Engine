package engine;

/**
 * Pure-data container for a tilemap loaded from an external JSON file.
 * <p>
 * This class is designed for direct Gson deserialization — all fields are
 * public and match the JSON keys exactly. It holds the grid data and tileset
 * metadata, but no rendering or game logic.
 * </p>
 *
 * <h3>JSON format (example)</h3>
 * <pre>{@code
 * {
 *   "tileWidth": 32,
 *   "tileHeight": 32,
 *   "mapWidth": 100,
 *   "mapHeight": 75,
 *   "tiles": [[0,0,0,1,2,...], ...],
 *   "collision": [[false,false,false,true,true,...], ...],
 *   "tileSetTexturePath": "tileset.png",
 *   "tileSetColumns": 8
 * }
 * }</pre>
 *
 * <p><b>Tile ID convention:</b></p>
 * <ul>
 *   <li>{@code -1} = empty cell (nothing rendered, not blocked)</li>
 *   <li>{@code 0} and above = index into the tileset grid. The source rect
 *       on the tileset is computed as:
 *       {@code srcX = (id % tileSetColumns) * tileWidth},
 *       {@code srcY = (id / tileSetColumns) * tileHeight}.</li>
 * </ul>
 *
 * <p><b>Path resolution:</b></p>
 * <ul>
 *   <li>{@code tileSetTexturePath} is resolved relative to
 *       {@link main.SettingsManager#texturesDir} by {@link TextureManager}.</li>
 * </ul>
 */
public class TilemapData {

    /** Width of a single tile in world pixels. */
    public int tileWidth = 32;

    /** Height of a single tile in world pixels. */
    public int tileHeight = 32;

    /** Number of columns in the tile grid (map width in tiles). */
    public int mapWidth;

    /** Number of rows in the tile grid (map height in tiles). */
    public int mapHeight;

    /**
     * Tile ID grid stored as {@code [col][row]}.
     * Outer array index = column (x-axis), inner array index = row (y-axis).
     * A value of -1 indicates an empty cell.
     */
    public int[][] tiles;

    /**
     * Relative path to the tileset image from the textures directory.
     * Example: {@code "tileset.png"} resolves to
     * {@code assets/textures/tileset.png}.
     */
    public String tileSetTexturePath;

    /** Number of tile columns in the tileset image (used for source-rect calculation). */
    public int tileSetColumns;

    /**
     * Collision grid stored as {@code [col][row]}.
     * {@code true} = blocked / impassable, {@code false} = walkable.
     * Dimensions must match {@code mapWidth x mapHeight}.
     */
    public boolean[][] collision;

    // ==========================================
    // VALIDATION
    // ==========================================

    /**
     * Returns true if the tilemap data is usable (non-null grids with
     * dimensions matching mapWidth x mapHeight, positive tile size).
     */
    public boolean isValid() {
        if (tileWidth <= 0 || tileHeight <= 0) return false;
        if (mapWidth <= 0 || mapHeight <= 0) return false;
        if (tiles == null || tiles.length < mapWidth) return false;
        if (collision == null || collision.length < mapWidth) return false;
        // Check first column's row count as a sanity check
        if (tiles.length > 0 && (tiles[0] == null || tiles[0].length < mapHeight)) return false;
        if (collision.length > 0 && (collision[0] == null || collision[0].length < mapHeight)) return false;
        return true;
    }
}