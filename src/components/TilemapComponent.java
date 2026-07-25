package components;

import com.google.gson.Gson;
import engine.Camera;
import engine.GameObject;
import engine.ScriptObject;
import engine.TextureManager;
import engine.TilemapData;
import engine.TilemapLayeredData;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.List;
import javax.imageio.ImageIO;
import main.SettingsManager;

/**
 * Renders a tiled map from grid data loaded from an external JSON file.
 * <p>
 * Supports both the single-layer {@link TilemapData} format and the
 * multi-layer {@link TilemapLayeredData} format. When a layered file is loaded,
 * all layers are rendered bottom-to-top, each with its own tileset.
 * </p>
 *
 * <h3>Usage</h3>
 * <ol>
 *   <li>Create a JSON tilemap file (single-layer or layered format).</li>
 *   <li>Attach this component to a GameObject.</li>
 *   <li>Set {@link #tilemapFilePath} to the path of your JSON file.</li>
 *   <li>Run the game — the tilemap loads automatically on first update
 *       and renders each frame, culled to the camera's visible area.</li>
 * </ol>
 *
 * <h3>Layered format</h3>
 * <p>When a {@link TilemapLayeredData} JSON is loaded, all layers are rendered
 * in order (layer 0 = bottom/background). Each layer can have its own tileset
 * and a layer-wide collision flag. If <b>any</b> layer has collision enabled,
 * that tile position is considered blocked for pathfinding.</p>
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
 *   <li><b>scale</b> — uniform scale multiplier</li>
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

    /** Deserialized single-layer tilemap data, or null if not loaded (or layered). */
    public transient TilemapData tilemapData = null;

    /** Deserialized multi-layer tilemap data, or null if not loaded (or single-layer). */
    public transient TilemapLayeredData tilemapLayeredData = null;

    /** Cached tileset images for layered rendering: index in list matches layer index. */
    private transient BufferedImage[] layerTilesetImages = null;

    /** Tracks the last path we attempted to load, so we can detect changes and hot-reload. */
    private transient String lastLoadedPath = null;

    /** Last modified timestamp of the tilemap file (for hot-reload on content change). */
    private transient long lastModified = 0L;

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
        lastLoadedPath = null; // Force reload on next Update()/Render()
        internalLoad();
    }

    /**
     * Internal load that reads the JSON file via Gson and populates
     * {@link #tilemapData} or {@link #tilemapLayeredData}.
     * <p>
     * Tries single-layer format first, then layered format.
     * Errors are logged to the console.
     * </p>
     */
    private void internalLoad() {
        tilemapData = null;
        tilemapLayeredData = null;
        layerTilesetImages = null;

        if (tilemapFilePath == null || tilemapFilePath.isEmpty()) {
            lastLoadedPath = "";
            return;
        }

        // Record this path and its modification timestamp
        lastLoadedPath = tilemapFilePath;
        File tileFile = new File(tilemapFilePath);
        lastModified = tileFile.lastModified();

        Gson gson = new Gson();
        try (FileReader reader = new FileReader(tilemapFilePath)) {
            // Try single-layer format first
            TilemapData data = gson.fromJson(reader, TilemapData.class);
            if (data != null && data.isValid()) {
                this.tilemapData = data;
                main.ConsolePanel.writeLine("TilemapComponent: Loaded single-layer tilemap from " + tilemapFilePath
                    + " (" + data.mapWidth + "x" + data.mapHeight + " tiles, "
                    + data.tileWidth + "x" + data.tileHeight + "px)");
                return;
            }
        } catch (IOException e) {
            main.ConsolePanel.writeLine("TilemapComponent: Failed to load tilemap file: " + tilemapFilePath
                + " — " + e.getMessage());
            this.tilemapData = null;
            return;
        }

        // Try layered format
        try (FileReader reader = new FileReader(tilemapFilePath)) {
            TilemapLayeredData layeredData = gson.fromJson(reader, TilemapLayeredData.class);
            if (layeredData != null && layeredData.isValid()) {
                this.tilemapLayeredData = layeredData;
                // Pre-load tileset images for all layers
                if (layeredData.layers != null) {
                    layerTilesetImages = new BufferedImage[layeredData.layers.size()];
                    for (int i = 0; i < layeredData.layers.size(); i++) {
                        layerTilesetImages[i] = loadTilesetImage(layeredData.layers.get(i).tileSetTexturePath);
                    }
                }
                main.ConsolePanel.writeLine("TilemapComponent: Loaded layered tilemap from " + tilemapFilePath
                    + " (" + layeredData.layers.size() + " layers, "
                    + layeredData.mapWidth + "x" + layeredData.mapHeight + " tiles)");
                return;
            } else {
                main.ConsolePanel.writeLine("TilemapComponent: Invalid or empty layered tilemap data in " + tilemapFilePath);
            }
        } catch (IOException e) {
            main.ConsolePanel.writeLine("TilemapComponent: Failed to load layered tilemap file: " + tilemapFilePath
                + " — " + e.getMessage());
        }

        this.tilemapLayeredData = null;
        this.layerTilesetImages = null;
    }

    // ==========================================
    // ScriptObject — Lazy Load & Update
    // ==========================================

    /**
     * Returns true if the tilemap needs to be reloaded — either because the
     * file path changed, or because the file content changed on disk since
     * the last load.
     */
    private boolean shouldReload() {
        // Path changed
        if (!java.util.Objects.equals(tilemapFilePath, lastLoadedPath)) {
            return true;
        }
        // Same path, but file modified on disk (editor save, external edit, etc.)
        if (tilemapFilePath != null && !tilemapFilePath.isEmpty()) {
            File f = new File(tilemapFilePath);
            long mod = f.lastModified();
            if (mod != 0L && mod != lastModified) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void Update(GameObject parent) {
        // Hot-reload: if the path was changed externally (e.g. via the editor's
        // property panel or a script), or if the file content changed on disk,
        // reload the tilemap automatically.
        if (shouldReload()) {
            internalLoad();
        }
    }

    // ==========================================
    // CAMERA-CULLED RENDERING
    // ==========================================

    /**
     * Loads a tileset image from the given path, handling both absolute paths
     * and paths relative to the textures/tilemaps directories.
     */
    private BufferedImage loadTilesetImage(String tileSetTexturePath) {
        if (tileSetTexturePath == null || tileSetTexturePath.isEmpty()) {
            return null;
        }
        String path = tileSetTexturePath;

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

        // Relative path — try tilemaps dir first (textures live alongside the tilemap config)
        File tilemapsFile = new File(SettingsManager.tilemapsDir + path);
        if (tilemapsFile.exists()) {
            try {
                return ImageIO.read(tilemapsFile);
            } catch (IOException e) {
                main.ConsolePanel.writeLine("TilemapComponent: Failed to load tileset (tilemaps): " + path);
            }
        }

        // Fallback: try TextureManager (assets/textures/ dir)
        BufferedImage img = TextureManager.getOrLoadTexture(path);
        if (img != null) return img;

        return null;
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Hot-reload (also handles first load in editor view where Update() is never called)
        if (shouldReload()) {
            internalLoad();
        }

        if (!visible) return;

        if (tilemapData != null) {
            renderSingleLayer(g2);
        } else if (tilemapLayeredData != null) {
            renderLayered(g2);
        }
    }

    /**
     * Renders a single-layer tilemap (backward compatible).
     */
    private void renderSingleLayer(Graphics2D g2) {
        if (tilemapData == null) return;

        BufferedImage tileSet = loadTilesetImage(tilemapData.tileSetTexturePath);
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

    /**
     * Renders all layers bottom-to-top from a layered tilemap.
     * Each layer uses its own tileset.
     */
    private void renderLayered(Graphics2D g2) {
        if (tilemapLayeredData == null || tilemapLayeredData.layers == null) return;

        int tileW = tilemapLayeredData.tileWidth;
        int tileH = tilemapLayeredData.tileHeight;
        int drawW = Math.max(1, Math.round(tileW * scale));
        int drawH = Math.max(1, Math.round(tileH * scale));
        int mapW = tilemapLayeredData.mapWidth;
        int mapH = tilemapLayeredData.mapHeight;

        // Calculate visible tile range for culling
        Camera cam = Camera.getCurrent();
        int startCol = 0, startRow = 0, endCol = mapW - 1, endRow = mapH - 1;
        if (cam != null) {
            Rectangle viewBounds = cam.getViewBounds();
            startCol = Math.max(0, viewBounds.x / drawW);
            startRow = Math.max(0, viewBounds.y / drawH);
            endCol = Math.min(endCol, (viewBounds.x + viewBounds.width) / drawW + 1);
            endRow = Math.min(endRow, (viewBounds.y + viewBounds.height) / drawH + 1);
        }

        // Render layers bottom-to-top
        List<TilemapLayeredData.Layer> layerList = tilemapLayeredData.layers;
        for (int layerIdx = 0; layerIdx < layerList.size(); layerIdx++) {
            TilemapLayeredData.Layer layer = layerList.get(layerIdx);

            if (layer.tiles == null) continue;

            BufferedImage tileSet;
            if (layerTilesetImages != null && layerIdx < layerTilesetImages.length) {
                tileSet = layerTilesetImages[layerIdx];
            } else {
                tileSet = loadTilesetImage(layer.tileSetTexturePath);
            }
            if (tileSet == null) continue;

            int cols = Math.max(1, layer.tileSetColumns);
            int[][] tiles = layer.tiles;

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
     * <p>
     * For layered tilemaps, a cell is blocked if <b>any</b> layer considers
     * it blocked. Each layer checks first its per-tile {@code collision}
     * grid if present, otherwise falls back to the layer-wide
     * {@code hasCollision} flag (all painted tiles blocked).
     * For single-layer tilemaps, the per-tile collision grid is returned
     * (backward compatible).
     * </p>
     *
     * @return a merged collision boolean[][] derived from all layers,
     *         or the single-layer collision grid, or an empty 1x1 grid
     *         (all passable) if no tilemap is loaded
     */
    public boolean[][] getCollisionGrid() {
        // Single-layer format
        if (tilemapData != null && tilemapData.collision != null) {
            return tilemapData.collision;
        }

        // Layered format: merge all layers' collision
        if (tilemapLayeredData != null && tilemapLayeredData.layers != null) {
            int w = tilemapLayeredData.mapWidth;
            int h = tilemapLayeredData.mapHeight;
            boolean[][] merged = new boolean[w][h];

            for (TilemapLayeredData.Layer layer : tilemapLayeredData.layers) {
                if (layer.tiles == null) continue;
                
                if (layer.collision != null) {
                    // Per-tile collision grid takes precedence
                    for (int col = 0; col < w && col < layer.collision.length; col++) {
                        boolean[] collColumn = layer.collision[col];
                        if (collColumn == null) continue;
                        for (int row = 0; row < h && row < collColumn.length; row++) {
                            if (collColumn[row]) {
                                merged[col][row] = true;
                            }
                        }
                    }
                } else if (layer.hasCollision) {
                    // Layer-wide collision fallback: all painted tiles blocked
                    for (int col = 0; col < w && col < layer.tiles.length; col++) {
                        int[] tileColumn = layer.tiles[col];
                        if (tileColumn == null) continue;
                        for (int row = 0; row < h && row < tileColumn.length; row++) {
                            if (tileColumn[row] >= 0) {
                                merged[col][row] = true;
                            }
                        }
                    }
                }
            }

            return merged;
        }

        return new boolean[][]{{false}};
    }

    /**
     * Returns whether the given world-space position is on a blocked tile.
     * <p>
     * If the position is outside the map bounds, it is considered blocked
     * (returning {@code true}) to keep entities within the map.
     * </p>
     * <p>
     * For layered tilemaps, a position is blocked if <b>any</b> layer
     * considers it blocked. Each layer checks first its per-tile
     * {@code collision} grid if present, otherwise falls back to the
     * layer-wide {@code hasCollision} flag.
     * For single-layer tilemaps, the per-tile collision grid is checked.
     * </p>
     *
     * @param pixelX world-space X position
     * @param pixelY world-space Y position
     * @return true if the tile at this position is blocked or out of bounds
     */
    public boolean isBlocked(float pixelX, float pixelY) {
        int tw = getTileWidth();
        int th = getTileHeight();
        int mw = getMapWidth();
        int mh = getMapHeight();
        if (tw <= 0 || th <= 0) return false;

        int col = (int) Math.floor(pixelX / tw);
        int row = (int) Math.floor(pixelY / th);
        if (col < 0 || col >= mw) return true;
        if (row < 0 || row >= mh) return true;

        // Single-layer format
        if (tilemapData != null && tilemapData.collision != null) {
            if (col >= tilemapData.collision.length) return true;
            boolean[] collisionColumn = tilemapData.collision[col];
            if (collisionColumn == null || row >= collisionColumn.length) return true;
            return collisionColumn[row];
        }

        // Layered format: a position is blocked if any layer considers it blocked
        if (tilemapLayeredData != null && tilemapLayeredData.layers != null) {
            for (TilemapLayeredData.Layer layer : tilemapLayeredData.layers) {
                if (layer.tiles == null) continue;
                // Check if this cell has a tile painted
                boolean hasTile = col >= 0 && col < layer.tiles.length
                    && layer.tiles[col] != null && row >= 0 && row < layer.tiles[col].length
                    && layer.tiles[col][row] >= 0;
                if (!hasTile) continue;

                if (layer.collision != null) {
                    // Per-tile collision grid takes precedence
                    if (col < layer.collision.length && layer.collision[col] != null
                        && row < layer.collision[col].length && layer.collision[col][row]) {
                        return true;
                    }
                } else if (layer.hasCollision) {
                    // Layer-wide flag fallback
                    return true;
                }
            }
        }

        return false;
    }

    // ==========================================
    // COORDINATE CONVERSION
    // ==========================================

    /** Returns the tile width from whichever data format is loaded, factoring in scale. */
    public int getTileWidth() {
        int baseW;
        if (tilemapData != null) baseW = tilemapData.tileWidth;
        else if (tilemapLayeredData != null) baseW = tilemapLayeredData.tileWidth;
        else baseW = 32;
        return Math.max(1, Math.round(baseW * scale));
    }

    /** Returns the tile height from whichever data format is loaded, factoring in scale. */
    public int getTileHeight() {
        int baseH;
        if (tilemapData != null) baseH = tilemapData.tileHeight;
        else if (tilemapLayeredData != null) baseH = tilemapLayeredData.tileHeight;
        else baseH = 32;
        return Math.max(1, Math.round(baseH * scale));
    }

    /** Returns the map width in tiles from whichever data format is loaded. */
    public int getMapWidth() {
        if (tilemapData != null) return tilemapData.mapWidth;
        if (tilemapLayeredData != null) return tilemapLayeredData.mapWidth;
        return 0;
    }

    /** Returns the map height in tiles from whichever data format is loaded. */
    public int getMapHeight() {
        if (tilemapData != null) return tilemapData.mapHeight;
        if (tilemapLayeredData != null) return tilemapLayeredData.mapHeight;
        return 0;
    }

    /**
     * Returns the total pixel width of the tilemap (getMapWidth() * getTileWidth()).
     * Returns 0 if no tilemap is loaded.
     */
    public int getMapPixelWidth() {
        return getMapWidth() * getTileWidth();
    }

    /**
     * Returns the total pixel height of the tilemap (getMapHeight() * getTileHeight()).
     * Returns 0 if no tilemap is loaded.
     */
    public int getMapPixelHeight() {
        return getMapHeight() * getTileHeight();
    }

    /**
     * Converts a world-space X coordinate to the corresponding tile column index.
     *
     * @param pixelX world-space X position
     * @return the tile column (0-based), or -1 if outside the map bounds
     */
    public int pixelToTileX(float pixelX) {
        int tw = getTileWidth();
        if (tw <= 0) return -1;
        int col = (int) Math.floor(pixelX / tw);
        if (col < 0 || col >= getMapWidth()) return -1;
        return col;
    }

    /**
     * Converts a world-space Y coordinate to the corresponding tile row index.
     *
     * @param pixelY world-space Y position
     * @return the tile row (0-based), or -1 if outside the map bounds
     */
    public int pixelToTileY(float pixelY) {
        int th = getTileHeight();
        if (th <= 0) return -1;
        int row = (int) Math.floor(pixelY / th);
        if (row < 0 || row >= getMapHeight()) return -1;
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
        return tileX * getTileWidth();
    }

    /**
     * Converts a tile row index to the world-space Y coordinate of the
     * tile's top edge.
     *
     * @param tileY the tile row (0-based)
     * @return the world Y position of the tile's top edge
     */
    public float tileToPixelY(int tileY) {
        return tileY * getTileHeight();
    }

    // ==========================================
    // TILE QUERIES
    // ==========================================

    /**
     * Returns the tile ID at the given world-space position.
     * <p>
     * For layered tilemaps, this returns the tile ID from the <b>topmost</b>
     * layer that has a non-empty tile at this position. If all layers are empty
     * at this position, returns -1.
     * </p>
     *
     * @param pixelX world-space X position
     * @param pixelY world-space Y position
     * @return the tile ID from the topmost non-empty layer, or -1 if empty or out of bounds
     */
    public int getTileIdAt(float pixelX, float pixelY) {
        // Single-layer format
        if (tilemapData != null && tilemapData.tiles != null) {
            int col = pixelToTileX(pixelX);
            int row = pixelToTileY(pixelY);
            if (col < 0 || row < 0) return -1;
            if (col >= tilemapData.tiles.length) return -1;
            int[] tileColumn = tilemapData.tiles[col];
            if (tileColumn == null || row >= tileColumn.length) return -1;
            return tileColumn[row];
        }

        // Layered format: check layers top-to-bottom, return first non-empty
        if (tilemapLayeredData != null && tilemapLayeredData.layers != null) {
            int col = pixelToTileX(pixelX);
            int row = pixelToTileY(pixelY);
            if (col < 0 || row < 0) return -1;

            for (int i = tilemapLayeredData.layers.size() - 1; i >= 0; i--) {
                TilemapLayeredData.Layer layer = tilemapLayeredData.layers.get(i);
                if (layer.tiles == null || col >= layer.tiles.length) continue;
                int[] tileColumn = layer.tiles[col];
                if (tileColumn == null || row >= tileColumn.length) continue;
                if (tileColumn[row] >= 0) {
                    return tileColumn[row];
                }
            }
        }

        return -1;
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