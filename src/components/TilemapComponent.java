package components;

import com.google.gson.Gson;
import engine.Camera;
import engine.GameObject;
import engine.ScriptObject;
import engine.TextureManager;
import engine.TilemapData;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import javax.imageio.ImageIO;
import main.SettingsManager;

/**
 * Renders a tiled map from grid data loaded from an external JSON file.
 * <p>
 * The tilemap is rendered with camera-culling: only tiles within the
 * active camera's view bounds are drawn, making large maps efficient.
 * </p>
 *
 * <h3>Usage</h3>
 * <ol>
 *   <li>Create a JSON tilemap file matching the {@link TilemapData} format.</li>
 *   <li>Attach this component to a GameObject.</li>
 *   <li>Set {@link #tilemapFilePath} to the path of your JSON file.</li>
 *   <li>Run the game — the tilemap loads automatically on first update
 *       and renders each frame, culled to the camera's visible area.</li>
 * </ol>
 *
 * <h3>Pathfinding integration</h3>
 * <p>Call {@link #getCollisionGrid()} from any script and pass the result
 * to {@link engine.Pathfinding#findPath(int, int, int, int, boolean[][])}.</p>
 *
 * <h3>Coordinate system</h3>
 * <ul>
 *   <li>World origin (0,0) maps to tile column 0, row 0.</li>
 *   <li>{@code tileToPixelX(col)} = {@code col * tileWidth}</li>
 *   <li>{@code pixelToTileX(px)} = {@code (int)(px / tileWidth)}</li>
 * </ul>
 *
 * <p>Inspector fields:</p>
 * <ul>
 *   <li><b>tilemapFilePath</b> — relative or absolute path to the JSON tilemap file</li>
 *   <li><b>visible</b> — whether to render the tilemap</li>
 * </ul>
 */
public class TilemapComponent implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================

    /** Path to the tilemap JSON file (relative to working directory or absolute). */
    public String tilemapFilePath = "";

    /** Uniform scale multiplier. A value of 1.0 draws tiles at their original tileWidth × tileHeight. */
    public float scale = 1.0f;

    /** Whether the tilemap is rendered. */
    public boolean visible = true;

    // ==========================================
    // RUNTIME STATE (transient = hidden from inspector / Gson)
    // ==========================================

    /** Deserialized tilemap data, or null if not yet loaded. */
    public transient TilemapData tilemapData = null;

    /** Prevents repeated failed load attempts each frame. */
    private transient boolean loadAttempted = false;

    // ==========================================
    // JSON LOADING
    // ==========================================

    /**
     * Loads or reloads the tilemap from the given JSON file path.
     * <p>
     * The path is resolved relative to the current working directory.
     * After loading, {@link #tilemapFilePath} is updated to the new path.
     * </p>
     *
     * @param filePath the path to the JSON tilemap file
     */
    public void loadTilemap(String filePath) {
        this.tilemapFilePath = filePath;
        loadAttempted = false; // Allow retry
        internalLoad();
    }

    /**
     * Internal load that reads the JSON file via Gson and populates
     * {@link #tilemapData}. Errors are logged to the console.
     */
    private void internalLoad() {
        if (tilemapFilePath == null || tilemapFilePath.isEmpty()) {
            tilemapData = null;
            return;
        }

        Gson gson = new Gson();
        try (FileReader reader = new FileReader(tilemapFilePath)) {
            TilemapData data = gson.fromJson(reader, TilemapData.class);
            if (data != null && data.isValid()) {
                this.tilemapData = data;
                main.ConsolePanel.writeLine("TilemapComponent: Loaded tilemap from " + tilemapFilePath
                    + " (" + data.mapWidth + "x" + data.mapHeight + " tiles, "
                    + data.tileWidth + "x" + data.tileHeight + "px)");
            } else {
                main.ConsolePanel.writeLine("TilemapComponent: Invalid or empty tilemap data in " + tilemapFilePath);
                this.tilemapData = null;
            }
        } catch (IOException e) {
            main.ConsolePanel.writeLine("TilemapComponent: Failed to load tilemap file: " + tilemapFilePath
                + " — " + e.getMessage());
            this.tilemapData = null;
        }
    }

    // ==========================================
    // ScriptObject — Lazy Load & Update
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        // Lazy-load the tilemap on the first update after the game starts.
        // This keeps scene loading fast — the heavy JSON + texture I/O
        // happens at runtime when Play is pressed.
        if (tilemapData == null && !loadAttempted) {
            loadAttempted = true;
            internalLoad();
        }
    }

    // ==========================================
    // CAMERA-CULLED RENDERING
    // ==========================================

    /**
     * Loads the tileset image for this component, handling both absolute paths
     * and paths relative to the textures/tilemaps directories.
     */
    private BufferedImage loadTilesetImage() {
        if (tilemapData == null || tilemapData.tileSetTexturePath == null
                || tilemapData.tileSetTexturePath.isEmpty()) {
            return null;
        }
        String path = tilemapData.tileSetTexturePath;

        // Absolute path — load directly from disk
        if (path.startsWith("/") || path.startsWith("\\")) {
            File file = new File(path);
            if (file.exists()) {
                try {
                    return ImageIO.read(file);
                } catch (IOException e) {
                    main.ConsolePanel.writeLine("TilemapComponent: Failed to load tileset (abs): " + path);
                }
            }
            return null;
        }

        // Relative path — try TextureManager (textures dir), then tilemaps dir
        BufferedImage img = TextureManager.getOrLoadTexture(path);
        if (img != null) return img;

        // Fallback: try tilemaps dir
        File tilemapsFile = new File(SettingsManager.tilemapsDir + path);
        if (tilemapsFile.exists()) {
            try {
                return ImageIO.read(tilemapsFile);
            } catch (IOException e) {
                main.ConsolePanel.writeLine("TilemapComponent: Failed to load tileset (tilemaps): " + path);
            }
        }
        return null;
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Lazy-load the tilemap on first render as well, so it works in the
        // editor view where Update() is never called.
        if (tilemapData == null && !loadAttempted) {
            loadAttempted = true;
            internalLoad();
        }
        if (!visible || tilemapData == null) return;

        // Load the tileset texture (handles absolute paths and relative paths)
        BufferedImage tileSet = loadTilesetImage();
        if (tileSet == null) return;

        int tileW = tilemapData.tileWidth;
        int tileH = tilemapData.tileHeight;
        int drawW = Math.max(1, Math.round(tileW * scale));
        int drawH = Math.max(1, Math.round(tileH * scale));
        int cols = tilemapData.tileSetColumns;
        int[][] tiles = tilemapData.tiles;
        int mapW = tilemapData.mapWidth;
        int mapH = tilemapData.mapHeight;

        // Calculate visible tile range (with optional camera culling)
        Camera cam = Camera.getCurrent();
        int startCol = 0, startRow = 0, endCol = mapW - 1, endRow = mapH - 1;
        if (cam != null) {
            Rectangle viewBounds = cam.getViewBounds();
            startCol = Math.max(0, viewBounds.x / drawW);
            startRow = Math.max(0, viewBounds.y / drawH);
            endCol = Math.min(endCol, (viewBounds.x + viewBounds.width) / drawW + 1);
            endRow = Math.min(endRow, (viewBounds.y + viewBounds.height) / drawH + 1);
        }

        // Batch render only the visible tiles
        for (int col = startCol; col <= endCol; col++) {
            if (col >= tiles.length) break;
            int[] tileColumn = tiles[col];
            if (tileColumn == null) continue;

            int worldX = col * drawW;

            for (int row = startRow; row <= endRow; row++) {
                if (row >= tileColumn.length) break;

                int tileId = tileColumn[row];
                if (tileId < 0) continue; // -1 = empty cell

                int srcX = (tileId % cols) * tileW;
                int srcY = (tileId / cols) * tileH;
                int worldY = row * drawH;

                g2.drawImage(tileSet,
                    worldX, worldY, worldX + drawW, worldY + drawH,
                    srcX, srcY, srcX + tileW, srcY + tileH,
                    null);
            }
        }
    }

    // ==========================================
    // COLLISION GRID (Pathfinding Integration)
    // ==========================================

    /**
     * Returns the collision grid for pathfinding.
     * <p>
     * The returned grid is {@code [col][row]} with the same dimensions as
     * the tilemap: {@code mapWidth x mapHeight}. A value of {@code true}
     * means the cell is blocked.
     * </p>
     *
     * @return the raw collision boolean[][] from the loaded tilemap data,
     *         or an empty 1x1 grid (all passable) if no tilemap is loaded
     */
    public boolean[][] getCollisionGrid() {
        if (tilemapData == null || tilemapData.collision == null) {
            return new boolean[][]{{false}};
        }
        return tilemapData.collision;
    }

    // ==========================================
    // COORDINATE CONVERSION
    // ==========================================

    /**
     * Converts a world-space X coordinate to the corresponding tile column index.
     *
     * @param pixelX world-space X position
     * @return the tile column (0-based), or -1 if outside the map bounds
     */
    public int pixelToTileX(float pixelX) {
        if (tilemapData == null) return -1;
        int col = (int) (pixelX / tilemapData.tileWidth);
        if (col < 0 || col >= tilemapData.mapWidth) return -1;
        return col;
    }

    /**
     * Converts a world-space Y coordinate to the corresponding tile row index.
     *
     * @param pixelY world-space Y position
     * @return the tile row (0-based), or -1 if outside the map bounds
     */
    public int pixelToTileY(float pixelY) {
        if (tilemapData == null) return -1;
        int row = (int) (pixelY / tilemapData.tileHeight);
        if (row < 0 || row >= tilemapData.mapHeight) return -1;
        return row;
    }

    /**
     * Converts a tile column index to the world-space X coordinate of the
     * tile's left edge.
     *
     * @param tileX the tile column (0-based)
     * @return the world X position of the tile's left edge
     */
    public float tileToPixelX(int tileX) {
        if (tilemapData == null) return 0f;
        return tileX * tilemapData.tileWidth;
    }

    /**
     * Converts a tile row index to the world-space Y coordinate of the
     * tile's top edge.
     *
     * @param tileY the tile row (0-based)
     * @return the world Y position of the tile's top edge
     */
    public float tileToPixelY(int tileY) {
        if (tilemapData == null) return 0f;
        return tileY * tilemapData.tileHeight;
    }

    // ==========================================
    // TILE QUERIES
    // ==========================================

    /**
     * Returns the tile ID at the given world-space position.
     *
     * @param pixelX world-space X position
     * @param pixelY world-space Y position
     * @return the tile ID, or -1 if the position is outside the map bounds
     *         or the cell is empty
     */
    public int getTileIdAt(float pixelX, float pixelY) {
        if (tilemapData == null || tilemapData.tiles == null) return -1;
        int col = pixelToTileX(pixelX);
        int row = pixelToTileY(pixelY);
        if (col < 0 || row < 0) return -1;
        if (col >= tilemapData.tiles.length) return -1;
        int[] tileColumn = tilemapData.tiles[col];
        if (tileColumn == null || row >= tileColumn.length) return -1;
        return tileColumn[row];
    }

    /**
     * Returns whether the given world-space position is on a blocked tile.
     * <p>
     * If the position is outside the map bounds, it is considered blocked
     * (returning {@code true}) to keep entities within the map.
     * </p>
     *
     * @param pixelX world-space X position
     * @param pixelY world-space Y position
     * @return true if the tile at this position is blocked or out of bounds
     */
    public boolean isBlocked(float pixelX, float pixelY) {
        if (tilemapData == null || tilemapData.collision == null) return false;
        int col = (int) (pixelX / tilemapData.tileWidth);
        int row = (int) (pixelY / tilemapData.tileHeight);
        if (col < 0 || col >= tilemapData.mapWidth) return true;
        if (row < 0 || row >= tilemapData.mapHeight) return true;
        if (col >= tilemapData.collision.length) return true;
        boolean[] collisionColumn = tilemapData.collision[col];
        if (collisionColumn == null || row >= collisionColumn.length) return true;
        return collisionColumn[row];
    }

    // ==========================================
    // ScriptObject LIFE CYCLE (defaults)
    // ==========================================

    /**
     * Very low render order so the tilemap appears behind all sprites and entities.
     */
    @Override
    public int getRenderOrder() {
        return -100;
    }

    @Override
    public int getExecutionOrder() {
        return 0;
    }

    @Override
    public void EarlyUpdate(GameObject parent) {
        // Not needed
    }

    @Override
    public void LateUpdate(GameObject parent) {
        // Not needed
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // Not needed
    }
}