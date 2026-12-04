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

    /**
     * Draw the map from prepared chunk images instead of tile by tile.
     * A still map then costs a few image copies per frame.
     */
    public boolean cacheChunks = true;

    // ==========================================
    // RUNTIME STATE (transient = hidden from inspector / Gson)
    // ==========================================

    /** Deserialized single-layer tilemap data, or null if not loaded (or layered). */
    public transient TilemapData tilemapData = null;

    /** Deserialized multi-layer tilemap data, or null if not loaded (or single-layer). */
    public transient TilemapLayeredData tilemapLayeredData = null;

    /** Cached tileset images for layered rendering: index in list matches layer index. */
    private transient BufferedImage[] layerTilesetImages = null;

    /** All layers' collision merged, built once per loaded map (see {@link #getCollisionGrid()}). */
    private transient boolean[][] mergedCollision = null;
    private transient TilemapLayeredData mergedFor = null;

    private transient int chunkBuilds = 0;

    /** How many chunk images have been prepared so far. */
    public int getChunkBuilds() {
        return chunkBuilds;
    }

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
     * Resolves a tilemap file path against multiple possible base directories.
     * Tries, in order:
     *  1. The path as-is (absolute or relative to CWD)
     *  2. Just the filename against engine.EngineSettings.tilemapConfigsDir
     *  3. The stripped path (without "assets/tilemap_configs/" prefix) against configsDir
     *  4. Relative to hardcoded "assets/tilemap_configs/"
     *
     * Handles cases where the stored path includes an "assets/" prefix that
     * duplicates the base directory (e.g. path="assets/tilemap_configs/x.json"
     * when configsDir="lib/app/assets/tilemap_configs/" in a jpackage export).
     *
     * @return the first existing File, or the raw path if none exist
     */
    private File resolveTilemapFile(String path) {
        if (path == null || path.isEmpty()) return null;

        // 1. Try as-is (absolute or relative to CWD)
        File f = new File(path);
        if (f.exists()) return f;

        String configsDir = engine.EngineSettings.tilemapConfigsDir;
        String justName = new java.io.File(path).getName();

        // 2. Try just the filename against the configured tilemap configs dir.
        //    This works for jpackage exports where configsDir is an absolute path
        //    like ".../lib/app/assets/tilemap_configs/" and we only have the filename.
        if (configsDir != null && !configsDir.isEmpty()) {
            f = new File(configsDir, justName);
            if (f.exists()) return f;
        }

        // 3. Strip "assets/tilemap_configs/" prefix (if present) and try against configsDir.
        //    Handles scene paths like "assets/tilemap_configs/file.json" when
        //    configsDir is already ".../tilemap_configs/".
        String stripped = path;
        if (stripped.startsWith("assets/tilemap_configs/")) {
            stripped = stripped.substring("assets/tilemap_configs/".length());
            if (configsDir != null && !configsDir.isEmpty()) {
                f = new File(configsDir, stripped);
                if (f.exists()) return f;
            }
        } else if (stripped.startsWith("assets/")) {
            // Just "assets/" prefix (different subdirectory)
            stripped = stripped.substring("assets/".length());
            f = new File("assets/" + stripped);
            if (f.exists()) return f;
        }

        // 4. Try relative to hardcoded assets/tilemap_configs/
        f = new File("assets/tilemap_configs/" + justName);
        if (f.exists()) return f;

        // Fall back to the original path (will fail with a clear error)
        return new File(path);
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
        chunks = null;

        if (tilemapFilePath == null || tilemapFilePath.isEmpty()) {
            lastLoadedPath = "";
            return;
        }

        // Record this path and its modification timestamp
        lastLoadedPath = tilemapFilePath;
        File tileFile = resolveTilemapFile(tilemapFilePath);
        lastModified = tileFile.lastModified();

        String resolvedPath = tileFile.getAbsolutePath();
        Gson gson = new Gson();
        try (FileReader reader = new FileReader(tileFile)) {
            // Try single-layer format first
            TilemapData data = gson.fromJson(reader, TilemapData.class);
            if (data != null && data.isValid()) {
                this.tilemapData = data;
                engine.EngineLog.info("TilemapComponent: Loaded single-layer tilemap from " + resolvedPath
                    + " (" + data.mapWidth + "x" + data.mapHeight + " tiles, "
                    + data.tileWidth + "x" + data.tileHeight + "px)");
                return;
            }
        } catch (IOException e) {
            engine.EngineLog.info("TilemapComponent: Failed to load tilemap file: " + resolvedPath
                + " — " + e.getMessage());
            this.tilemapData = null;
            return;
        }

        // Try layered format
        try (FileReader reader = new FileReader(tileFile)) {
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
                engine.EngineLog.info("TilemapComponent: Loaded layered tilemap from " + resolvedPath
                    + " (" + layeredData.layers.size() + " layers, "
                    + layeredData.mapWidth + "x" + layeredData.mapHeight + " tiles)");
                return;
            } else {
                engine.EngineLog.info("TilemapComponent: Invalid or empty layered tilemap data in " + resolvedPath);
            }
        } catch (IOException e) {
            engine.EngineLog.info("TilemapComponent: Failed to load layered tilemap file: " + resolvedPath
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
        if (path.startsWith("/") || path.startsWith("\\") || new File(path).isAbsolute()) {
            File file = new File(path);
            if (file.exists()) {
                try {
                    return ImageIO.read(file);
                } catch (IOException e) {
                    engine.EngineLog.info("TilemapComponent: Failed to load tileset (abs): " + path);
                }
            }
            return null;
        }

        // Relative path — try tilemaps dir first (textures live alongside the tilemap config)
        File tilemapsFile = new File(engine.EngineSettings.tilemapsDir + path);
        if (tilemapsFile.exists()) {
            try {
                return ImageIO.read(tilemapsFile);
            } catch (IOException e) {
                engine.EngineLog.info("TilemapComponent: Failed to load tileset (tilemaps): " + path);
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
        if (tilemapData == null && tilemapLayeredData == null) return;

        int mapW = getMapWidth();
        int mapH = getMapHeight();
        int drawW = getTileWidth();
        int drawH = getTileHeight();

        // Visible tile range (with camera culling when there is a camera)
        Camera cam = Camera.getCurrent();
        int startCol = 0, startRow = 0, endCol = mapW - 1, endRow = mapH - 1;
        if (cam != null) {
            Rectangle viewBounds = cam.getViewBounds();
            startCol = Math.max(0, viewBounds.x / drawW);
            startRow = Math.max(0, viewBounds.y / drawH);
            endCol = Math.min(endCol, (viewBounds.x + viewBounds.width) / drawW + 1);
            endRow = Math.min(endRow, (viewBounds.y + viewBounds.height) / drawH + 1);
        }
        if (endCol < startCol || endRow < startRow) return;

        if (cacheChunks) {
            renderChunks(g2, drawW, drawH, startCol, startRow, endCol, endRow);
        } else {
            drawTiles(g2, drawW, drawH, startCol, startRow, endCol, endRow);
        }
    }

    // ==========================================
    // PREPARED CHUNKS
    // ==========================================

    /** Chunks are this many tiles on a side. */
    private static final int CHUNK_TILES = 16;

    /** Prepared chunk images, [chunkCol][chunkRow]; null until drawn once. */
    private transient BufferedImage[][] chunks = null;
    private transient float chunkScale = -1f;

    /**
     * Draws the visible part of the map from prepared chunk images, preparing
     * any chunk the first time it comes into view. A chunk is the map drawn
     * tile by tile once; it is kept until the map is loaded again or its
     * scale changes. Chunks with no see-through pixels are kept opaque, which
     * makes drawing them a plain copy.
     */
    private void renderChunks(Graphics2D g2, int drawW, int drawH,
                              int startCol, int startRow, int endCol, int endRow) {
        int mapW = getMapWidth();
        int mapH = getMapHeight();
        int chunkCols = (mapW + CHUNK_TILES - 1) / CHUNK_TILES;
        int chunkRows = (mapH + CHUNK_TILES - 1) / CHUNK_TILES;
        if (chunks == null || chunkScale != scale
                || chunks.length != chunkCols || chunks[0].length != chunkRows) {
            chunks = new BufferedImage[chunkCols][chunkRows];
            chunkScale = scale;
        }
        int chunkW = CHUNK_TILES * drawW;
        int chunkH = CHUNK_TILES * drawH;
        for (int cc = startCol / CHUNK_TILES; cc <= endCol / CHUNK_TILES; cc++) {
            for (int cr = startRow / CHUNK_TILES; cr <= endRow / CHUNK_TILES; cr++) {
                BufferedImage chunk = chunks[cc][cr];
                if (chunk == null) {
                    chunk = buildChunk(cc, cr, drawW, drawH, mapW, mapH);
                    chunks[cc][cr] = chunk;
                }
                g2.drawImage(chunk, cc * chunkW, cr * chunkH, null);
            }
        }
    }

    private BufferedImage buildChunk(int cc, int cr, int drawW, int drawH, int mapW, int mapH) {
        int c0 = cc * CHUNK_TILES, r0 = cr * CHUNK_TILES;
        int c1 = Math.min(mapW - 1, c0 + CHUNK_TILES - 1);
        int r1 = Math.min(mapH - 1, r0 + CHUNK_TILES - 1);
        int w = (c1 - c0 + 1) * drawW, h = (r1 - r0 + 1) * drawH;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.translate(-c0 * drawW, -r0 * drawH);
            drawTiles(g, drawW, drawH, c0, r0, c1, r1);
        } finally {
            g.dispose();
        }
        chunkBuilds++;
        return isOpaque(img) ? toOpaque(img) : img;
    }

    private static boolean isOpaque(BufferedImage img) {
        int[] px = ((java.awt.image.DataBufferInt) img.getRaster().getDataBuffer()).getData();
        for (int p : px) {
            if ((p >>> 24) != 0xFF) return false;
        }
        return true;
    }

    private static BufferedImage toOpaque(BufferedImage img) {
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.drawImage(img, 0, 0, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    // ==========================================
    // TILE-BY-TILE DRAWING
    // ==========================================

    /** Draws the tiles in columns startCol..endCol and rows startRow..endRow, every layer. */
    private void drawTiles(Graphics2D g2, int drawW, int drawH,
                           int startCol, int startRow, int endCol, int endRow) {
        if (tilemapData != null) {
            drawSingleLayer(g2, drawW, drawH, startCol, startRow, endCol, endRow);
        } else if (tilemapLayeredData != null) {
            drawLayered(g2, drawW, drawH, startCol, startRow, endCol, endRow);
        }
    }

    /**
     * Draws a single-layer tilemap (backward compatible).
     */
    private void drawSingleLayer(Graphics2D g2, int drawW, int drawH,
                                 int startCol, int startRow, int endCol, int endRow) {
        BufferedImage tileSet = loadTilesetImage(tilemapData.tileSetTexturePath);
        if (tileSet == null) return;

        int tileW = tilemapData.tileWidth;
        int tileH = tilemapData.tileHeight;
        int cols = tilemapData.tileSetColumns;
        int[][] tiles = tilemapData.tiles;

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
     * Draws all layers bottom-to-top from a layered tilemap.
     * Each layer uses its own tileset.
     */
    private void drawLayered(Graphics2D g2, int drawW, int drawH,
                             int startCol, int startRow, int endCol, int endRow) {
        if (tilemapLayeredData.layers == null) return;
        int tileW = tilemapLayeredData.tileWidth;
        int tileH = tilemapLayeredData.tileHeight;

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

            int[][] tiles = layer.tiles;

            // Resolve source-rect parameters for this layer.
            // Layout (worldX/worldY) always uses the shared map grid (drawW/drawH),
            // but the tileset sampling rect may come from the layer's own slicing
            // config or per-layer tile size override.
            TilemapLayeredData.SlicingConfig slicing = layer.slicingConfig;
            int srcW = (slicing != null && slicing.frameWidth > 0) ? slicing.frameWidth
                    : (layer.tileWidth > 0 ? layer.tileWidth : tileW);
            int srcH = (slicing != null && slicing.frameHeight > 0) ? slicing.frameHeight
                    : (layer.tileHeight > 0 ? layer.tileHeight : tileH);

            int cols = resolveLayerTileSetColumns(layer);

            for (int col = startCol; col <= endCol; col++) {
                if (col >= tiles.length) break;
                int[] tileColumn = tiles[col];
                if (tileColumn == null) continue;

                int worldX = col * drawW;

                for (int row = startRow; row <= endRow; row++) {
                    if (row >= tileColumn.length) break;

                    int tileId = tileColumn[row];
                    if (tileId < 0) continue; // -1 = empty cell

                    int srcX;
                    int srcY;
                    if (cols > 0) {
                        // Fast path: perfectly grid-tileable tileset (no horizontal spacing)
                        srcX = (tileId % cols) * srcW;
                        srcY = (tileId / cols) * srcH;
                    } else {
                        // Explicit slicing grid (horizontal spacing or offset):
                        // compute each frame's source rect from the grid parameters.
                        int gridCols = Math.max(1, slicing != null ? slicing.columns : 1);
                        int gcol = tileId % gridCols;
                        int grow = tileId / gridCols;
                        int offX = slicing != null ? slicing.offsetX : 0;
                        int offY = slicing != null ? slicing.offsetY : 0;
                        int spX = slicing != null ? slicing.spacingX : 0;
                        int spY = slicing != null ? slicing.spacingY : 0;
                        srcX = offX + gcol * (srcW + spX);
                        srcY = offY + grow * (srcH + spY);
                    }
                    int worldY = row * drawH;

                    g2.drawImage(tileSet,
                        worldX, worldY, worldX + drawW, worldY + drawH,
                        srcX, srcY, srcX + srcW, srcY + srcH,
                        null);
                }
            }
        }
    }

    /**
     * Resolves the tileset column count a layer should use for source-rect
     * sampling.
     * <ul>
     *   <li>If the layer has a {@link TilemapLayeredData.SlicingConfig}, its
     *       computed value wins. A positive value means the grid is perfectly
     *       tileable column-wise; a negative value signals the renderer must
     *       use the explicit grid parameters instead.</li>
     *   <li>Otherwise the legacy {@code tileSetColumns} field is used.</li>
     * </ul>
     */
    private int resolveLayerTileSetColumns(TilemapLayeredData.Layer layer) {
        if (layer == null) return 1;
        if (layer.slicingConfig != null) {
            int computed = layer.slicingConfig.computeTileSetColumns();
            // Negative = explicit-grid mode (renderer branches on cols <= 0)
            return computed;
        }
        return Math.max(1, layer.tileSetColumns);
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
     * (backward compatible). The merged grid is built once per loaded map
     * and shared, so treat it as read-only.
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

        // Layered format: merge all layers' collision, once per loaded map.
        // Movement asks for the grid on every step, so it must not be rebuilt per call.
        if (tilemapLayeredData != null && tilemapLayeredData.layers != null) {
            if (mergedFor == tilemapLayeredData && mergedCollision != null) {
                return mergedCollision;
            }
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

            mergedCollision = merged;
            mergedFor = tilemapLayeredData;
            return merged;
        }

        return new boolean[][]{{false}};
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