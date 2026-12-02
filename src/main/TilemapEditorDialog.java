package main;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import engine.TextureManager;
import engine.TilemapData;
import engine.TilemapLayeredData;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.event.ListSelectionEvent;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * A visual multi-layer tilemap editor that lets users paint tiles onto a grid
 * across multiple layers, each with its own tileset and layer-wide collision flag.
 * <p>
 * Accessible from Tools → Tilemap Editor in the main menu.
 * </p>
 *
 * <h3>Workflow</h3>
 * <ol>
 *   <li>Use "Add Layer" to create a new layer, then load a tileset for it.</li>
 *   <li>Select a layer from the list. Its tileset appears in the palette panel.</li>
 *   <li>Click a tile in the palette to select the brush.</li>
 *   <li>Click or drag on the map canvas to paint onto the active layer.</li>
 *   <li>Right-click to erase on the active layer, or use the "Erase" toggle button to erase with the left button.</li>
 *   <li>Toggle the layer collision checkbox to make the entire layer blocked.</li>
 *   <li>"Import Config to Layer" loads an existing single-layer tilemap_configs JSON.</li>
 *   <li>Save/Open uses the layered JSON format ({@link TilemapLayeredData}).</li>
 * </ol>
 */
@SuppressWarnings("this-escape")
public class TilemapEditorDialog extends JDialog {
    private static final long serialVersionUID = 1L;

    // ==========================================
    // CONSTANTS
    // ==========================================
    private static final int CANVAS_WIDTH = 600;
    private static final int CANVAS_HEIGHT = 450;
    private static final int PALETTE_TILE_SIZE = 48;
    private static final int DEFAULT_MAP_W = 20;
    private static final int DEFAULT_MAP_H = 15;
    private static final String TEXTURES_DIR = engine.EngineSettings.texturesDir;
    private static final String TILEMAP_CONFIGS_DIR = engine.EngineSettings.tilemapConfigsDir;

    // ==========================================
    // LAYER DATA CLASS
    // ==========================================

    /**
     * Runtime layer data used by the editor. Each layer has its own tile grid,
     * tileset image reference, a layer-wide collision flag, and an optional
     * per-tile collision grid.
     */
    private static class EditorLayer {
        String name;
        int[][] tiles;               // [col][row], -1 = empty
        String tileSetTexturePath;    // path relative to textures dir
        BufferedImage tileSetImage;   // runtime tileset image (transient)
        int tileSetColumns;           // columns in the tileset spritesheet
        boolean hasCollision;         // layer-wide collision flag (fallback)
        boolean[][] collision;        // per-tile collision grid [col][row], null = use hasCollision

        /**
         * Optional per-layer tile size override (0 = use the map's global tile size).
         * Source-rect sampling uses this; the on-grid layout still uses the map size.
         */
        int tileWidthOverride;
        int tileHeightOverride;

        /**
         * Optional manual slicing grid (mirrors SpriteSheetEditorDialog).
         * When null, the legacy {@link #tileSetColumns} fast path is used.
         */
        TilemapLayeredData.SlicingConfig slicingConfig;

        EditorLayer(String name, int mapW, int mapH) {
            this.name = name;
            this.tiles = new int[mapW][mapH];
            for (int col = 0; col < mapW; col++) {
                for (int row = 0; row < mapH; row++) {
                    this.tiles[col][row] = -1; // empty by default
                }
            }
            this.tileSetTexturePath = "";
            this.tileSetImage = null;
            this.tileSetColumns = 4;
            this.hasCollision = false;
            this.collision = null; // null = use layer-wide hasCollision
            this.tileWidthOverride = 0;
            this.tileHeightOverride = 0;
            this.slicingConfig = null;
        }

        /** Returns whether the tile at (col, row) is blocked. */
        boolean isTileBlocked(int col, int row) {
            if (col < 0 || col >= tiles.length || row < 0 || row >= tiles[col].length) return false;
            if (tiles[col][row] < 0) return false; // empty = not blocked
            if (collision != null) {
                // Per-tile grid takes precedence
                if (col < collision.length && collision[col] != null && row < collision[col].length) {
                    return collision[col][row];
                }
                return false;
            }
            // Layer-wide fallback
            return hasCollision;
        }

        /** Effective source-rect width for a tile, falling back to the map tile size. */
        int effSrcWidth(int mapTileW) {
            if (slicingConfig != null && slicingConfig.frameWidth > 0) return slicingConfig.frameWidth;
            if (tileWidthOverride > 0) return tileWidthOverride;
            return mapTileW;
        }

        /** Effective source-rect height for a tile, falling back to the map tile size. */
        int effSrcHeight(int mapTileH) {
            if (slicingConfig != null && slicingConfig.frameHeight > 0) return slicingConfig.frameHeight;
            if (tileHeightOverride > 0) return tileHeightOverride;
            return mapTileH;
        }

        /**
         * Computes the source rect {srcX, srcY, srcW, srcH} for a tile ID,
         * honoring the layer's slicing config (or legacy columns fast path).
         */
        int[] sourceRectFor(int tileId, int mapTileW, int mapTileH) {
            int srcW = effSrcWidth(mapTileW);
            int srcH = effSrcHeight(mapTileH);

            int cols;
            if (slicingConfig != null) {
                cols = slicingConfig.computeTileSetColumns();
            } else {
                cols = Math.max(1, tileSetColumns);
            }

            // Fast path only applies to perfectly grid-tileable tilesets.
            // If the grid has horizontal spacing (explicit-grid mode), always
            // compute the source rect from the grid parameters — even when a
            // stale columnsOverride happens to be > 0.
            if (cols > 0 && (slicingConfig == null || slicingConfig.spacingX == 0)) {
                return new int[]{(tileId % cols) * srcW, (tileId / cols) * srcH, srcW, srcH};
            }

            // Explicit slicing grid: compute each frame's source rect from grid params
            int gridCols = Math.max(1, slicingConfig != null ? slicingConfig.columns : 1);
            int gcol = tileId % gridCols;
            int grow = tileId / gridCols;
            int offX = slicingConfig != null ? slicingConfig.offsetX : 0;
            int offY = slicingConfig != null ? slicingConfig.offsetY : 0;
            int spX = slicingConfig != null ? slicingConfig.spacingX : 0;
            int spY = slicingConfig != null ? slicingConfig.spacingY : 0;
            return new int[]{offX + gcol * (srcW + spX), offY + grow * (srcH + spY), srcW, srcH};
        }

        /** Number of tiles to show in the palette, derived from config or image dims. */
        int paletteTileCount(int mapTileW, int mapTileH) {
            if (tileSetImage == null) return 0;
            if (slicingConfig != null && slicingConfig.columns > 0 && slicingConfig.rows > 0) {
                int srcW = Math.max(1, effSrcWidth(mapTileW));
                int srcH = Math.max(1, effSrcHeight(mapTileH));
                int maxFitCols = tileSetImage.getWidth() / srcW;
                int maxFitRows = tileSetImage.getHeight() / srcH;
                return Math.max(0, Math.min(slicingConfig.columns * slicingConfig.rows, maxFitCols * maxFitRows));
            }
            return Math.max(0, (tileSetImage.getWidth() / mapTileW) * (tileSetImage.getHeight() / mapTileH));
        }

        /**
         * Number of columns used to lay out the palette, matching the tileset's
         * own grid order. This keeps the palette numbering identical to the
         * "Configure Grid..." preview instead of wrapping by panel width.
         */
        int paletteGridColumns() {
            if (slicingConfig != null && slicingConfig.columns > 0) return slicingConfig.columns;
            return Math.max(1, tileSetColumns);
        }

    }

    // ==========================================
    // DATA STATE
    // ==========================================
    private int tileWidth = 32;
    private int tileHeight = 32;
    private int mapWidth = DEFAULT_MAP_W;
    private int mapHeight = DEFAULT_MAP_H;

    /** Ordered list of layers (index 0 = bottom/background). */
    private final transient List<EditorLayer> layers = new ArrayList<>();

    /** Index of the currently active (selected) layer. -1 if no layers. */
    private int activeLayerIndex = -1;

    /** Currently selected tile ID in the palette (0-based). */
    private int brushTileId = 0;

    /** When true, left-click/drag erases tiles instead of painting them. */
    private boolean eraseMode = false;

    // ==========================================
    // UI COMPONENTS
    // ==========================================
    private JTextField mapWidthField;
    private JTextField mapHeightField;
    private JTextField tileWField;
    private JTextField tileHField;
    private JLabel brushPreviewLabel;

    /** Layer-wide collision checkbox — replaces per-tile collision. */
    private JCheckBox layerCollisionCheckBox;

    /** Layer name text field (edits the active layer's name). */
    private JTextField layerNameField;

    /** The tileset path field for the active layer. */
    private JTextField tilesetPathField;

    private JPanel mapCanvas;
    private JPanel palettePanel;
    private JScrollPane paletteScroll;
    private double paletteZoom = 1.0;
    private JButton paletteZoomOutButton;
    private JButton paletteZoomInButton;
    private JButton paletteZoomFitButton;
    private JLabel paletteGridInfoLabel;

    /** Layer list UI. */
    private JList<String> layerList;
    private DefaultListModel<String> layerListModel;

    private JButton browseButton;
    private JButton loadTilesetButton;
    private JButton configureGridButton;
    private JButton addLayerButton;
    private JButton removeLayerButton;
    private JButton importLayerButton;
    private JButton moveLayerUpButton;
    private JButton moveLayerDownButton;
    private JButton newButton;
    private JButton openButton;
    private JButton saveButton;
    private JButton resizeButton;
    private JButton clearButton;
    private JButton fillButton;
    private JButton eraseButton;

    // ==========================================
    // PAN & ZOOM STATE
    // ==========================================
    private double zoom = 1.0;
    private int panX = 0;
    private int panY = 0;
    private boolean isPanning = false;
    private int lastPanMX, lastPanMY;

    // ==========================================
    // CONSTRUCTOR
    // ==========================================

    public TilemapEditorDialog(JFrame owner) {
        super(owner, "Tilemap Editor (Layered)", false);
        setSize(SettingsManager.getScaledSize(1024), SettingsManager.getScaledSize(700));
        setLocationRelativeTo(owner);
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        ((JPanel) getContentPane()).setBorder(new EmptyBorder(8, 8, 8, 8));

        initEmptyMap();
        initUI();
        initListeners();
        refreshAll();
    }

    // ==========================================
    // MAP DATA INIT
    // ==========================================

    private void initEmptyMap() {
        layers.clear();
        activeLayerIndex = -1;
        // Start with one default layer
        EditorLayer defaultLayer = new EditorLayer("Layer 1", mapWidth, mapHeight);
        defaultLayer.tileSetTexturePath = "";
        defaultLayer.tileSetImage = null;
        defaultLayer.tileSetColumns = 4;
        defaultLayer.hasCollision = false;
        layers.add(defaultLayer);
        activeLayerIndex = 0;
    }

    // ==========================================
    // ACTIVE LAYER GETTER
    // ==========================================

    private EditorLayer getActiveLayer() {
        if (activeLayerIndex < 0 || activeLayerIndex >= layers.size()) return null;
        return layers.get(activeLayerIndex);
    }

    // ==========================================
    // UI SETUP
    // ==========================================

    private void initUI() {
        // ---- TOP: Toolbar with layer management + tileset loading + file operations ----
        JPanel topPanel = new JPanel(new BorderLayout(6, 0));
        topPanel.setBorder(new EmptyBorder(0, 0, 6, 0));

        // Layer management row
        JPanel layerRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        layerRow.setOpaque(false);
        JLabel layerLabel = new JLabel("Layers:");
        layerLabel.setForeground(Color.WHITE);
        layerRow.add(layerLabel);

        DefaultListModel<String> defaultModel = new DefaultListModel<>();
        layerList = new JList<>(defaultModel);
        layerListModel = defaultModel;
        layerList.setBackground(new Color(50, 50, 55));
        layerList.setForeground(Color.WHITE);
        layerList.setSelectionBackground(Color.GRAY);
        layerList.setFixedCellWidth(SettingsManager.getScaledSize(140));
        layerList.setVisibleRowCount(3);
        JScrollPane layerScroll = new JScrollPane(layerList);
        layerScroll.setPreferredSize(new Dimension(SettingsManager.getScaledSize(160), SettingsManager.getScaledSize(60)));
        layerScroll.setBorder(BorderFactory.createLineBorder(Color.GRAY));
        layerRow.add(layerScroll);

        addLayerButton = new JButton("+");
        addLayerButton.setToolTipText("Add a new empty layer");
        layerRow.add(addLayerButton);

        removeLayerButton = new JButton("-");
        removeLayerButton.setToolTipText("Remove the selected layer");
        layerRow.add(removeLayerButton);

        moveLayerUpButton = new JButton("▲");
        moveLayerUpButton.setToolTipText("Move layer up (renders on top)");
        layerRow.add(moveLayerUpButton);

        moveLayerDownButton = new JButton("▼");
        moveLayerDownButton.setToolTipText("Move layer down (renders behind)");
        layerRow.add(moveLayerDownButton);

        importLayerButton = new JButton("Import Config to Layer");
        importLayerButton.setToolTipText("Load an existing tilemap_configs .json into the selected layer");
        layerRow.add(importLayerButton);

        // Layer name + collision row
        JPanel layerPropsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        layerPropsRow.setOpaque(false);
        JLabel nameLabel = new JLabel("Layer Name:");
        nameLabel.setForeground(Color.WHITE);
        layerPropsRow.add(nameLabel);

        layerNameField = new JTextField();
        layerNameField.setPreferredSize(new Dimension(SettingsManager.getScaledSize(120), 24));
        layerNameField.setToolTipText("Rename the active layer");
        layerPropsRow.add(layerNameField);

        JLabel collLabel = new JLabel("Layer Collision:");
        collLabel.setForeground(Color.WHITE);
        layerPropsRow.add(collLabel);

        layerCollisionCheckBox = new JCheckBox();
        layerCollisionCheckBox.setOpaque(false);
        layerCollisionCheckBox.setForeground(Color.WHITE);
        layerCollisionCheckBox.setToolTipText("When checked, the ENTIRE layer is blocked (collision layer-wide)");
        layerPropsRow.add(layerCollisionCheckBox);

        // Tileset path row for the active layer
        JPanel pathRow = new JPanel(new BorderLayout(6, 0));
        pathRow.setOpaque(false);
        JLabel pathLabel = new JLabel("Tileset (for active layer):");
        pathLabel.setForeground(Color.WHITE);
        pathRow.add(pathLabel, BorderLayout.WEST);

        tilesetPathField = new JTextField();
        tilesetPathField.setToolTipText("e.g. terrain.png (relative to textures dir)");
        pathRow.add(tilesetPathField, BorderLayout.CENTER);

        browseButton = new JButton("Browse...");
        pathRow.add(browseButton, BorderLayout.WEST);

        loadTilesetButton = new JButton("Load to Layer");
        pathRow.add(loadTilesetButton, BorderLayout.EAST);

        configureGridButton = new JButton("Configure Grid...");
        configureGridButton.setToolTipText("Manually set the slicing grid for the active layer's tileset (columns, rows, frame size, offsets, spacing)");
        pathRow.add(configureGridButton, BorderLayout.SOUTH);

        // File action buttons row
        JPanel fileBtnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        fileBtnRow.setOpaque(false);
        newButton = new JButton("New");
        openButton = new JButton("Open Layered...");
        saveButton = new JButton("Save Layered...");
        fileBtnRow.add(newButton);
        fileBtnRow.add(openButton);
        fileBtnRow.add(saveButton);

        JPanel topNorth = new JPanel(new BorderLayout(4, 2));
        topNorth.setOpaque(false);
        topNorth.add(layerRow, BorderLayout.NORTH);
        topNorth.add(layerPropsRow, BorderLayout.SOUTH);

        topPanel.add(topNorth, BorderLayout.NORTH);
        topPanel.add(pathRow, BorderLayout.CENTER);
        topPanel.add(fileBtnRow, BorderLayout.SOUTH);

        add(topPanel, BorderLayout.NORTH);

        // ---- CENTER: Split pane (map canvas left, palette + settings right) ----
        JSplitPane centerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        centerSplit.setResizeWeight(0.70);
        centerSplit.setBorder(null);

        // Left: map canvas
        JPanel canvasWrapper = new JPanel(new BorderLayout());
        canvasWrapper.setBorder(BorderFactory.createTitledBorder(
                new LineBorder(Color.GRAY), "Map Canvas", 0, 0, null, Color.WHITE));

        mapCanvas = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                drawMap(g);
            }
        };
        mapCanvas.setPreferredSize(new Dimension(
                SettingsManager.getScaledSize(CANVAS_WIDTH),
                SettingsManager.getScaledSize(CANVAS_HEIGHT)));
        mapCanvas.setBackground(new Color(40, 40, 40));
        mapCanvas.setDoubleBuffered(true);

        JScrollPane canvasScroll = new JScrollPane(mapCanvas);
        canvasScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        canvasScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        canvasWrapper.add(canvasScroll, BorderLayout.CENTER);
        centerSplit.setLeftComponent(canvasWrapper);

        // Right: palette + settings
        JPanel rightPanel = new JPanel(new BorderLayout(4, 4));
        rightPanel.setOpaque(false);

        // Palette
        JPanel paletteWrapper = new JPanel(new BorderLayout());
        paletteWrapper.setBorder(BorderFactory.createTitledBorder(
                new LineBorder(Color.GRAY), "Tileset Palette (active layer)", 0, 0, null, Color.WHITE));

        // Palette toolbar: zoom controls + grid info
        JPanel paletteToolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        paletteToolbar.setOpaque(false);
        paletteZoomOutButton = new JButton("\u2212");
        paletteZoomOutButton.setToolTipText("Zoom out the tileset palette");
        paletteZoomInButton = new JButton("+");
        paletteZoomInButton.setToolTipText("Zoom in the tileset palette");
        paletteZoomFitButton = new JButton("Fit");
        paletteZoomFitButton.setToolTipText("Fit the whole tileset grid in the palette viewport");
        paletteGridInfoLabel = new JLabel("Grid: \u2014");
        paletteGridInfoLabel.setForeground(Color.WHITE);
        paletteToolbar.add(paletteZoomOutButton);
        paletteToolbar.add(paletteZoomInButton);
        paletteToolbar.add(paletteZoomFitButton);
        paletteToolbar.add(paletteGridInfoLabel);
        paletteWrapper.add(paletteToolbar, BorderLayout.NORTH);

        palettePanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                drawPalette(g);
            }
        };
        palettePanel.setPreferredSize(new Dimension(
                SettingsManager.getScaledSize(220),
                SettingsManager.getScaledSize(200)));
        palettePanel.setBackground(new Color(30, 30, 30));
        palettePanel.setDoubleBuffered(true);

        paletteScroll = new JScrollPane(palettePanel);
        paletteScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        paletteScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        paletteWrapper.add(paletteScroll, BorderLayout.CENTER);
        rightPanel.add(paletteWrapper, BorderLayout.CENTER);

        // Settings panel (bottom right)
        JPanel settingsWrapper = new JPanel(new BorderLayout());
        settingsWrapper.setBorder(BorderFactory.createTitledBorder(
                new LineBorder(Color.GRAY), "Map Settings", 0, 0, null, Color.WHITE));

        JPanel settingsGrid = new JPanel(new GridLayout(5, 2, 4, 4));
        settingsGrid.setOpaque(false);

        tileWField = addSettingField(settingsGrid, "Tile W:", String.valueOf(tileWidth));
        tileHField = addSettingField(settingsGrid, "Tile H:", String.valueOf(tileHeight));
        mapWidthField = addSettingField(settingsGrid, "Map Width:", String.valueOf(mapWidth));
        mapHeightField = addSettingField(settingsGrid, "Map Height:", String.valueOf(mapHeight));

        // Brush preview
        JLabel brushLabel = new JLabel("Brush ID:");
        brushLabel.setForeground(Color.WHITE);
        brushPreviewLabel = new JLabel(String.valueOf(brushTileId));
        brushPreviewLabel.setForeground(Color.CYAN);
        settingsGrid.add(brushLabel);
        settingsGrid.add(brushPreviewLabel);

        settingsWrapper.add(settingsGrid, BorderLayout.NORTH);

        // Action buttons
        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        actionPanel.setOpaque(false);

        resizeButton = new JButton("Resize");
        resizeButton.setToolTipText("Resize map to new dimensions (preserves existing tiles across all layers)");
        clearButton = new JButton("Clear Active Layer");
        clearButton.setToolTipText("Set all tiles in the active layer to empty (-1)");
        fillButton = new JButton("Fill Active Layer");
        fillButton.setToolTipText("Fill all empty tiles in the active layer with the current brush tile");

        eraseButton = new JButton("Erase");
        eraseButton.setToolTipText("Toggle erase mode: left-click/drag removes tiles (right-click always erases)");
        actionPanel.add(eraseButton);
        actionPanel.add(resizeButton);
        actionPanel.add(clearButton);
        actionPanel.add(fillButton);
        settingsWrapper.add(actionPanel, BorderLayout.SOUTH);

        rightPanel.add(settingsWrapper, BorderLayout.SOUTH);

        centerSplit.setRightComponent(rightPanel);
        add(centerSplit, BorderLayout.CENTER);

        // ---- Theme ----
        Color bg = new Color(45, 45, 50);
        setBackground(bg);
        for (Component c : getContentPane().getComponents()) {
            setDarkTheme(c, bg, Color.WHITE);
        }
    }

    private JTextField addSettingField(JPanel grid, String label, String defaultValue) {
        JLabel jl = new JLabel(label);
        jl.setForeground(Color.WHITE);
        JTextField tf = new JTextField(defaultValue);
        tf.setPreferredSize(new Dimension(SettingsManager.getScaledSize(60), 24));
        grid.add(jl);
        grid.add(tf);
        return tf;
    }

    private void setDarkTheme(Component c, Color bg, Color fg) {
        if (c instanceof JPanel || c instanceof JScrollPane) {
            c.setBackground(bg);
        }
        if (c instanceof JLabel) {
            c.setForeground(fg);
        }
        if (c instanceof Container) {
            for (Component child : ((Container) c).getComponents()) {
                setDarkTheme(child, bg, fg);
            }
        }
    }

    // ==========================================
    // LISTENERS
    // ==========================================

    private void initListeners() {
        // Layer list selection
        layerList.addListSelectionListener(this::onLayerSelected);

        addLayerButton.addActionListener(e -> addLayer());
        removeLayerButton.addActionListener(e -> removeLayer());
        moveLayerUpButton.addActionListener(e -> moveLayerUp());
        moveLayerDownButton.addActionListener(e -> moveLayerDown());
        importLayerButton.addActionListener(e -> importConfigToLayer());

        browseButton.addActionListener(e -> browseTileset());
        loadTilesetButton.addActionListener(e -> loadTilesetToActiveLayer());
        configureGridButton.addActionListener(e -> configureTilesetGrid());

        newButton.addActionListener(e -> newMap());
        openButton.addActionListener(e -> openLayeredTilemap());
        saveButton.addActionListener(e -> saveLayeredTilemap());

        resizeButton.addActionListener(e -> resizeMap());
        clearButton.addActionListener(e -> clearActiveLayer());
        fillButton.addActionListener(e -> fillActiveLayer());
        eraseButton.addActionListener(e -> toggleEraseMode());

        layerCollisionCheckBox.addActionListener(e -> {
            EditorLayer layer = getActiveLayer();
            if (layer != null) {
                layer.hasCollision = layerCollisionCheckBox.isSelected();
                mapCanvas.repaint();
            }
        });

        // Layer name field auto-apply
        layerNameField.addActionListener(e -> applyLayerName());
        layerNameField.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent evt) {
                applyLayerName();
            }
        });

        // --- Map canvas mouse listeners (paint, erase, pan) ---
        mapCanvas.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON2) {
                    // Middle-click pan
                    isPanning = true;
                    lastPanMX = e.getX();
                    lastPanMY = e.getY();
                    return;
                }

                EditorLayer layer = getActiveLayer();
                if (layer == null || layer.tileSetImage == null) return;

                // Convert to tile coordinates
                int col = screenToTileX(e.getX());
                int row = screenToTileY(e.getY());
                if (col < 0 || col >= mapWidth || row < 0 || row >= mapHeight) return;

                if (e.getButton() == MouseEvent.BUTTON1) {
                    // Left click: paint (or erase when erase mode is active)
                    if (eraseMode) {
                        eraseTile(col, row);
                    } else {
                        paintTile(col, row);
                    }
                } else if (e.getButton() == MouseEvent.BUTTON3) {
                    // Right click: erase
                    eraseTile(col, row);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON2) {
                    isPanning = false;
                }
            }
        });

        mapCanvas.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseDragged(MouseEvent e) {
                if (isPanning) {
                    panX += (e.getX() - lastPanMX);
                    panY += (e.getY() - lastPanMY);
                    lastPanMX = e.getX();
                    lastPanMY = e.getY();
                    mapCanvas.repaint();
                    return;
                }

                EditorLayer layer = getActiveLayer();
                if (layer == null || layer.tileSetImage == null) return;

                int col = screenToTileX(e.getX());
                int row = screenToTileY(e.getY());
                if (col < 0 || col >= mapWidth || row < 0 || row >= mapHeight) return;

                if ((e.getModifiersEx() & MouseEvent.BUTTON1_DOWN_MASK) != 0) {
                    if (eraseMode) {
                        eraseTile(col, row);
                    } else {
                        paintTile(col, row);
                    }
                } else if ((e.getModifiersEx() & MouseEvent.BUTTON3_DOWN_MASK) != 0) {
                    eraseTile(col, row);
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                // no-op
            }
        });

        mapCanvas.addMouseWheelListener(e -> {
            if (e.getWheelRotation() < 0) {
                zoom *= 1.15;
            } else {
                zoom *= 0.85;
            }
            zoom = Math.max(0.2, Math.min(zoom, 5.0));
            mapCanvas.repaint();
        });

        // --- Palette mouse listener ---
        palettePanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                EditorLayer layer = getActiveLayer();
                if (layer == null || layer.tileSetImage == null) return;

                int gridCols = layer.paletteGridColumns();
                int cellSize = Math.max(8, (int) (PALETTE_TILE_SIZE * paletteZoom));
                int col = e.getX() / cellSize;
                int row = e.getY() / cellSize;
                int index = row * gridCols + col;
                int maxTile = layer.paletteTileCount(tileWidth, tileHeight);
                if (index >= 0 && index < maxTile) {
                    brushTileId = index;
                    if (eraseMode) {
                        // Selecting a brush tile exits erase mode
                        eraseMode = false;
                        if (eraseButton != null) {
                            eraseButton.setBackground(null);
                            eraseButton.setText("Erase");
                        }
                    }
                    brushPreviewLabel.setText(String.valueOf(brushTileId));
                    palettePanel.repaint();
                    mapCanvas.repaint();
                }
            }
        });

        // Palette zoom controls
        paletteZoomOutButton.addActionListener(e -> {
            paletteZoom = Math.max(0.25, paletteZoom / 1.25);
            refreshAll();
        });
        paletteZoomInButton.addActionListener(e -> {
            paletteZoom = Math.min(4.0, paletteZoom * 1.25);
            refreshAll();
        });
        paletteZoomFitButton.addActionListener(e -> fitPaletteZoom());

        // Ctrl+wheel zooms the palette; plain wheel scrolls (default scroll pane behavior)
        palettePanel.addMouseWheelListener(e -> {
            if (e.isControlDown()) {
                double factor = e.getPreciseWheelRotation() < 0 ? 1.18 : 1 / 1.18;
                paletteZoom = Math.max(0.25, Math.min(4.0, paletteZoom * factor));
                refreshAll();
                e.consume();
            }
        });

        // Auto-apply on tile dimension fields
        registerFieldSubmit(tileWField, this::readSettingsAndRefresh);
        registerFieldSubmit(tileHField, this::readSettingsAndRefresh);

        // Auto-apply on map dimension fields (resizes grids, preserves existing tiles)
        registerFieldSubmit(mapWidthField, this::applyMapSizeFromFields);
        registerFieldSubmit(mapHeightField, this::applyMapSizeFromFields);
    }

    private void registerFieldSubmit(JTextField field, Runnable action) {
        field.addActionListener(e -> action.run());
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent evt) {
                action.run();
            }
        });
    }

    /**
     * Called when the user selects a different layer from the layer list.
     */
    private void onLayerSelected(ListSelectionEvent e) {
        if (e.getValueIsAdjusting()) return;
        int sel = layerList.getSelectedIndex();
        if (sel >= 0 && sel < layers.size()) {
            activeLayerIndex = sel;
            syncLayerUI();
            refreshAll();
        }
    }

    /**
     * Synchronises the UI controls (name field, collision checkbox, tileset path,
     * palette) to reflect the current active layer's state.
     */
    private void syncLayerUI() {
        EditorLayer layer = getActiveLayer();
        if (layer != null) {
            layerNameField.setText(layer.name);
            layerCollisionCheckBox.setSelected(layer.hasCollision);
            tilesetPathField.setText(layer.tileSetTexturePath);
        } else {
            layerNameField.setText("");
            layerCollisionCheckBox.setSelected(false);
            tilesetPathField.setText("");
        }
        layerNameField.setEnabled(layer != null);
        layerCollisionCheckBox.setEnabled(layer != null);
        tilesetPathField.setEnabled(layer != null);
        browseButton.setEnabled(layer != null);
        loadTilesetButton.setEnabled(layer != null);
        configureGridButton.setEnabled(layer != null);
    }

    /**
     * Rebuilds the layer list model from the layers list and updates selection.
     */
    private void rebuildLayerList() {
        layerListModel.clear();
        for (EditorLayer layer : layers) {
            layerListModel.addElement(layer.name);
        }
        if (activeLayerIndex >= 0 && activeLayerIndex < layers.size()) {
            layerList.setSelectedIndex(activeLayerIndex);
        } else if (!layers.isEmpty()) {
            activeLayerIndex = 0;
            layerList.setSelectedIndex(0);
        } else {
            activeLayerIndex = -1;
        }
        syncLayerUI();
    }

    private void applyLayerName() {
        EditorLayer layer = getActiveLayer();
        if (layer != null) {
            String newName = layerNameField.getText().trim();
            if (!newName.isEmpty() && !newName.equals(layer.name)) {
                layer.name = newName;
                rebuildLayerList();
            }
        }
    }

    // ==========================================
    // LAYER MANAGEMENT
    // ==========================================

    private void addLayer() {
        String name = JOptionPane.showInputDialog(this, "Enter layer name:", "New Layer", JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.trim().isEmpty()) {
            name = "Layer " + (layers.size() + 1);
        }
        EditorLayer newLayer = new EditorLayer(name.trim(), mapWidth, mapHeight);
        layers.add(newLayer);
        activeLayerIndex = layers.size() - 1;
        rebuildLayerList();
        refreshAll();
        ConsolePanel.writeLine("TilemapEditor: Added layer '" + newLayer.name + "'");
    }

    private void removeLayer() {
        if (layers.size() <= 1) {
            JOptionPane.showMessageDialog(this, "Cannot remove the last layer.", "Layer Error", JOptionPane.WARNING_MESSAGE);
            return;
        }
        EditorLayer layer = getActiveLayer();
        if (layer == null) return;
        int confirm = JOptionPane.showConfirmDialog(this,
                "Remove layer '" + layer.name + "'? This cannot be undone.",
                "Remove Layer", JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            layers.remove(activeLayerIndex);
            if (activeLayerIndex >= layers.size()) {
                activeLayerIndex = layers.size() - 1;
            }
            rebuildLayerList();
            refreshAll();
            ConsolePanel.writeLine("TilemapEditor: Removed layer '" + layer.name + "'");
        }
    }

    private void moveLayerUp() {
        if (activeLayerIndex < layers.size() - 1) {
            EditorLayer temp = layers.get(activeLayerIndex);
            layers.set(activeLayerIndex, layers.get(activeLayerIndex + 1));
            layers.set(activeLayerIndex + 1, temp);
            activeLayerIndex++;
            rebuildLayerList();
            refreshAll();
        }
    }

    private void moveLayerDown() {
        if (activeLayerIndex > 0) {
            EditorLayer temp = layers.get(activeLayerIndex);
            layers.set(activeLayerIndex, layers.get(activeLayerIndex - 1));
            layers.set(activeLayerIndex - 1, temp);
            activeLayerIndex--;
            rebuildLayerList();
            refreshAll();
        }
    }

    /**
     * Imports a single-layer TilemapData JSON file into the active layer.
     * The source tileset path and tile data are copied into the layer.
     */
    private void importConfigToLayer() {
        EditorLayer layer = getActiveLayer();
        if (layer == null) return;

        JFileChooser chooser = new JFileChooser(TILEMAP_CONFIGS_DIR);
        chooser.setDialogTitle("Import Tilemap Config to Layer");
        chooser.setFileFilter(new FileNameExtensionFilter("Tilemap JSON (*.json)", "json"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;

        File file = chooser.getSelectedFile();
        try (FileReader reader = new FileReader(file)) {
            Gson gson = new Gson();
            TilemapData data = gson.fromJson(reader, TilemapData.class);
            if (data == null || !data.isValid()) {
                JOptionPane.showMessageDialog(this, "Invalid tilemap data.", "Error", JOptionPane.ERROR_MESSAGE);
                return;
            }

            // Copy tileset info to the layer
            layer.tileSetTexturePath = data.tileSetTexturePath != null ? data.tileSetTexturePath : "";
            layer.tileSetColumns = Math.max(1, data.tileSetColumns);

            // Copy tiles grid (resize if needed)
            int copyW = Math.min(data.mapWidth, mapWidth);
            int copyH = Math.min(data.mapHeight, mapHeight);
            for (int col = 0; col < copyW; col++) {
                for (int row = 0; row < copyH; row++) {
                    if (col < data.tiles.length && row < data.tiles[col].length) {
                        layer.tiles[col][row] = data.tiles[col][row];
                    }
                }
            }

            // Copy per-tile collision grid from the old format
            if (data.collision != null) {
                layer.collision = new boolean[mapWidth][mapHeight];
                boolean anyCollision = false;
                for (int col = 0; col < mapWidth; col++) {
                    for (int row = 0; row < mapHeight; row++) {
                        boolean blocked = col < data.collision.length && row < data.collision[col].length
                            && data.collision[col][row];
                        layer.collision[col][row] = blocked;
                        if (blocked) anyCollision = true;
                    }
                }
                layer.hasCollision = anyCollision;
            }

            // Load the tileset image for this layer
            loadTilesetForLayer(layer);

            syncLayerUI();
            refreshAll();
            ConsolePanel.writeLine("TilemapEditor: Imported config from " + file.getName() + " into layer '" + layer.name + "'");
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Failed to import file: " + ex.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    // ==========================================
    // DATA ACTIONS
    // ==========================================

    private void paintTile(int col, int row) {
        EditorLayer layer = getActiveLayer();
        if (layer == null) return;
        layer.tiles[col][row] = brushTileId;
        mapCanvas.repaint();
    }

    private void eraseTile(int col, int row) {
        EditorLayer layer = getActiveLayer();
        if (layer == null) return;
        layer.tiles[col][row] = -1;
        mapCanvas.repaint();
    }

    private void readSettingsAndRefresh() {
        try {
            int tw = Math.max(8, Integer.parseInt(tileWField.getText().trim()));
            int th = Math.max(8, Integer.parseInt(tileHField.getText().trim()));
            tileWidth = tw;
            tileHeight = th;
            refreshAll();
        } catch (NumberFormatException ex) {
            // ignore
        }
    }

    // ==========================================
    // NEW / OPEN / SAVE
    // ==========================================

    private void newMap() {
        mapWidth = DEFAULT_MAP_W;
        mapHeight = DEFAULT_MAP_H;
        mapWidthField.setText(String.valueOf(mapWidth));
        mapHeightField.setText(String.valueOf(mapHeight));
        tileWidth = 32;
        tileHeight = 32;
        tileWField.setText("32");
        tileHField.setText("32");
        brushTileId = 0;
        eraseMode = false;
        if (eraseButton != null) {
            eraseButton.setBackground(null);
            eraseButton.setText("Erase");
        }
        brushPreviewLabel.setText("0");
        initEmptyMap();
        rebuildLayerList();
        refreshAll();
    }

    /**
     * Opens a layered tilemap JSON file (TilemapLayeredData format).
     */
    private void openLayeredTilemap() {
        JFileChooser chooser = new JFileChooser(TILEMAP_CONFIGS_DIR);
        chooser.setDialogTitle("Open Layered Tilemap");
        chooser.setFileFilter(new FileNameExtensionFilter("Layered Tilemap JSON (*.json)", "json"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;

        File file = chooser.getSelectedFile();
        try (FileReader reader = new FileReader(file)) {
            Gson gson = new Gson();
            TilemapLayeredData data = gson.fromJson(reader, TilemapLayeredData.class);
            if (data == null || !data.isValid()) {
                JOptionPane.showMessageDialog(this, "Invalid layered tilemap data.", "Error", JOptionPane.ERROR_MESSAGE);
                return;
            }

            // Copy shared dimensions
            tileWidth = data.tileWidth;
            tileHeight = data.tileHeight;
            mapWidth = data.mapWidth;
            mapHeight = data.mapHeight;
            tileWField.setText(String.valueOf(tileWidth));
            tileHField.setText(String.valueOf(tileHeight));
            mapWidthField.setText(String.valueOf(mapWidth));
            mapHeightField.setText(String.valueOf(mapHeight));

            // Rebuild layers
            layers.clear();
            for (TilemapLayeredData.Layer srcLayer : data.layers) {
                EditorLayer editorLayer = new EditorLayer(srcLayer.name, mapWidth, mapHeight);
                editorLayer.tiles = srcLayer.tiles;
                editorLayer.tileSetTexturePath = srcLayer.tileSetTexturePath != null ? srcLayer.tileSetTexturePath : "";
                editorLayer.tileSetColumns = Math.max(1, srcLayer.tileSetColumns);
                editorLayer.hasCollision = srcLayer.hasCollision;
                // Restore per-layer manual slicing config + tile-size overrides
                editorLayer.slicingConfig = srcLayer.slicingConfig;
                editorLayer.tileWidthOverride = srcLayer.tileWidth > 0 ? srcLayer.tileWidth : 0;
                editorLayer.tileHeightOverride = srcLayer.tileHeight > 0 ? srcLayer.tileHeight : 0;
                if (editorLayer.slicingConfig != null) {
                    editorLayer.tileSetColumns = Math.max(1, editorLayer.slicingConfig.computeTileSetColumns());
                }
                // Load per-tile collision grid if present
                if (srcLayer.collision != null) {
                    editorLayer.collision = new boolean[mapWidth][mapHeight];
                    for (int c = 0; c < mapWidth && c < srcLayer.collision.length; c++) {
                        if (srcLayer.collision[c] != null) {
                            for (int r = 0; r < mapHeight && r < srcLayer.collision[c].length; r++) {
                                editorLayer.collision[c][r] = srcLayer.collision[c][r];
                            }
                        }
                    }
                }
                layers.add(editorLayer);
                // Load tileset for this layer
                loadTilesetForLayer(editorLayer);
            }

            if (!layers.isEmpty()) {
                activeLayerIndex = 0;
            } else {
                activeLayerIndex = -1;
            }

            rebuildLayerList();
            refreshAll();
            ConsolePanel.writeLine("TilemapEditor: Opened layered tilemap from " + file.getName()
                + " (" + layers.size() + " layers)");
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Failed to open file: " + e.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Saves the current multi-layer state to a TilemapLayeredData JSON file.
     */
    private void saveLayeredTilemap() {
        if (layers.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No layers to save.", "No Data", JOptionPane.WARNING_MESSAGE);
            return;
        }

        // Check that at least one layer has a tileset
        boolean hasTileset = false;
        for (EditorLayer layer : layers) {
            if (layer.tileSetImage != null || (!layer.tileSetTexturePath.isEmpty())) {
                hasTileset = true;
                break;
            }
        }
        if (!hasTileset) {
            JOptionPane.showMessageDialog(this, "Load a tileset for at least one layer first.", "No Tileset", JOptionPane.WARNING_MESSAGE);
            return;
        }

        TilemapLayeredData data = new TilemapLayeredData();
        data.tileWidth = tileWidth;
        data.tileHeight = tileHeight;
        data.mapWidth = mapWidth;
        data.mapHeight = mapHeight;
        data.layers = new ArrayList<>();

        for (EditorLayer editorLayer : layers) {
            TilemapLayeredData.Layer destLayer = new TilemapLayeredData.Layer();
            destLayer.name = editorLayer.name;
            destLayer.tiles = editorLayer.tiles;
            destLayer.tileSetTexturePath = editorLayer.tileSetTexturePath;
            destLayer.tileSetColumns = editorLayer.tileSetColumns;
            destLayer.hasCollision = editorLayer.hasCollision;
            // Export per-layer manual slicing config + tile-size overrides
            destLayer.slicingConfig = editorLayer.slicingConfig;
            destLayer.tileWidth = editorLayer.tileWidthOverride;
            destLayer.tileHeight = editorLayer.tileHeightOverride;
            // Keep the legacy fast-path columns in sync with the config
            if (editorLayer.slicingConfig != null) {
                int computed = editorLayer.slicingConfig.computeTileSetColumns();
                if (computed > 0) {
                    destLayer.tileSetColumns = computed;
                }
            }
            // Export per-tile collision grid if it exists
            if (editorLayer.collision != null) {
                destLayer.collision = new boolean[mapWidth][mapHeight];
                for (int c = 0; c < mapWidth; c++) {
                    for (int r = 0; r < mapHeight; r++) {
                        destLayer.collision[c][r] = c < editorLayer.collision.length
                            && editorLayer.collision[c] != null && r < editorLayer.collision[c].length
                            && editorLayer.collision[c][r];
                    }
                }
            } else {
                destLayer.collision = null;
            }
            data.layers.add(destLayer);
        }

        // Ensure tilemaps directory exists
        new File(engine.EngineSettings.tilemapsDir).mkdirs();

        JFileChooser chooser = new JFileChooser(TILEMAP_CONFIGS_DIR);
        chooser.setDialogTitle("Save Layered Tilemap");
        chooser.setFileFilter(new FileNameExtensionFilter("Layered Tilemap JSON (*.json)", "json"));
        String defaultName = "layered_tilemap_" + mapWidth + "x" + mapHeight + ".json";
        chooser.setSelectedFile(new File(defaultName));

        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File file = chooser.getSelectedFile();
            String path = file.getAbsolutePath();
            if (!path.endsWith(".json")) {
                path += ".json";
                file = new File(path);
            }

            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            try (FileWriter writer = new FileWriter(file)) {
                gson.toJson(data, writer);
                JOptionPane.showMessageDialog(this,
                        "Layered tilemap saved to:\n" + file.getName(),
                        "Saved", JOptionPane.INFORMATION_MESSAGE);
                ConsolePanel.writeLine("TilemapEditor: Saved layered tilemap to " + path
                    + " (" + layers.size() + " layers)");
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this,
                        "Failed to write file: " + ex.getMessage(),
                        "Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    // ==========================================
    // MAP OPERATIONS
    // ==========================================

    /**
     * Reads map width/height fields and applies the new size (preserves existing
     * tiles across all layers). Shows an error dialog on invalid input.
     */
    private void resizeMap() {
        try {
            int newW = Math.max(1, Integer.parseInt(mapWidthField.getText().trim()));
            int newH = Math.max(1, Integer.parseInt(mapHeightField.getText().trim()));
            resizeMapTo(newW, newH);
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Invalid map dimensions.", "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Auto-applies the map width/height fields when the user presses Enter or
     * moves focus away. Invalid input silently resets the fields to the current
     * map size instead of popping an error dialog.
     */
    private void applyMapSizeFromFields() {
        try {
            int newW = Math.max(1, Integer.parseInt(mapWidthField.getText().trim()));
            int newH = Math.max(1, Integer.parseInt(mapHeightField.getText().trim()));
            if (newW != mapWidth || newH != mapHeight) {
                resizeMapTo(newW, newH);
            } else {
                // Keep fields canonical (e.g. "020" becomes "20")
                mapWidthField.setText(String.valueOf(mapWidth));
                mapHeightField.setText(String.valueOf(mapHeight));
            }
        } catch (NumberFormatException ex) {
            mapWidthField.setText(String.valueOf(mapWidth));
            mapHeightField.setText(String.valueOf(mapHeight));
        }
    }

    /**
     * Resizes all layer grids (tiles + per-tile collision) to newW x newH,
     * preserving any existing tile/collision data that fits within the new size.
     */
    private void resizeMapTo(int newW, int newH) {
        for (EditorLayer layer : layers) {
            int[][] newTiles = new int[newW][newH];
            boolean[][] newCollision = (layer.collision != null) ? new boolean[newW][newH] : null;

            for (int col = 0; col < newW; col++) {
                for (int row = 0; row < newH; row++) {
                    if (col < mapWidth && row < mapHeight
                            && col < layer.tiles.length && row < layer.tiles[col].length) {
                        newTiles[col][row] = layer.tiles[col][row];
                        if (newCollision != null && col < layer.collision.length
                                && layer.collision[col] != null && row < layer.collision[col].length) {
                            newCollision[col][row] = layer.collision[col][row];
                        }
                    } else {
                        newTiles[col][row] = -1;
                    }
                }
            }

            layer.tiles = newTiles;
            layer.collision = newCollision;
        }

        mapWidth = newW;
        mapHeight = newH;
        refreshAll();
    }

    private void clearActiveLayer() {
        EditorLayer layer = getActiveLayer();
        if (layer == null) return;
        for (int col = 0; col < mapWidth; col++) {
            for (int row = 0; row < mapHeight; row++) {
                layer.tiles[col][row] = -1;
            }
        }
        refreshAll();
    }

    private void fillActiveLayer() {
        EditorLayer layer = getActiveLayer();
        if (layer == null) return;
        for (int col = 0; col < mapWidth; col++) {
            for (int row = 0; row < mapHeight; row++) {
                if (layer.tiles[col][row] < 0) {
                    layer.tiles[col][row] = brushTileId;
                }
            }
        }
        refreshAll();
    }

    /**
     * Toggles erase mode. While active, left-click/drag removes tiles on the
     * active layer (right-click still erases regardless of mode).
     */
    private void toggleEraseMode() {
        eraseMode = !eraseMode;
        eraseButton.setBackground(eraseMode ? new Color(170, 50, 50) : null);
        eraseButton.setText(eraseMode ? "Erase: ON" : "Erase");
        brushPreviewLabel.setText(eraseMode ? "ERASE" : String.valueOf(brushTileId));
        mapCanvas.repaint();
    }

    // ==========================================
    // TILESET LOADING
    // ==========================================

    private void browseTileset() {
        EditorLayer layer = getActiveLayer();
        if (layer == null) return;

        JFileChooser chooser = new JFileChooser(engine.EngineSettings.tilemapsDir);
        chooser.setDialogTitle("Select Tileset for Active Layer");
        chooser.setFileFilter(new FileNameExtensionFilter(
                "Image Files (PNG, JPG)", "png", "jpg", "jpeg"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            String absTilemapsPath = new File(engine.EngineSettings.tilemapsDir).getAbsolutePath();
            String absFilePath = selected.getAbsolutePath();
            String relativePath;
            if (absFilePath.startsWith(absTilemapsPath)) {
                relativePath = absFilePath.substring(absTilemapsPath.length());
                if (relativePath.startsWith("/") || relativePath.startsWith("\\")) {
                    relativePath = relativePath.substring(1);
                }
            } else {
                relativePath = selected.getAbsolutePath();
            }
            tilesetPathField.setText(relativePath);
        }
    }

    private void loadTilesetToActiveLayer() {
        EditorLayer layer = getActiveLayer();
        if (layer == null) return;

        String path = tilesetPathField.getText().trim();
        if (path.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Enter a tileset path or browse for one.",
                    "No Path", JOptionPane.WARNING_MESSAGE);
            return;
        }
        layer.tileSetTexturePath = path;
        loadTilesetForLayer(layer);
        refreshAll();
    }

    /**
     * Loads the tileset image for the given layer using its tileSetTexturePath.
     * Updated tileSetColumns automatically from image dimensions.
     */
    private void loadTilesetForLayer(EditorLayer layer) {
        if (layer == null || layer.tileSetTexturePath == null || layer.tileSetTexturePath.isEmpty()) {
            layer.tileSetImage = null;
            return;
        }

        BufferedImage img = loadImage(layer.tileSetTexturePath);
        if (img == null) {
            JOptionPane.showMessageDialog(this, "Failed to load tileset for layer '" + layer.name + "': " + layer.tileSetTexturePath,
                    "Load Error", JOptionPane.ERROR_MESSAGE);
            layer.tileSetImage = null;
            return;
        }

        layer.tileSetImage = img;
        layer.tileSetColumns = Math.max(1, layer.tileSetImage.getWidth() / tileWidth);
        // Seed a default slicing config when none exists, so "Configure Grid..."
        // starts from values that match the auto-detect (columns/rows/frame size).
        if (layer.slicingConfig == null) {
            int gridCols = Math.max(1, layer.tileSetColumns);
            int gridRows = Math.max(1, img.getHeight() / tileHeight);
            TilemapLayeredData.SlicingConfig cfg = new TilemapLayeredData.SlicingConfig();
            cfg.columns = gridCols;
            cfg.rows = gridRows;
            cfg.frameWidth = tileWidth;
            cfg.frameHeight = tileHeight;
            cfg.offsetX = 0;
            cfg.offsetY = 0;
            cfg.spacingX = 0;
            cfg.spacingY = 0;
            cfg.columnsOverride = layer.tileSetColumns;
            layer.slicingConfig = cfg;
        }
        ConsolePanel.writeLine("TilemapEditor: Loaded tileset for layer '" + layer.name + "': " + layer.tileSetTexturePath);
    }

    /**
     * Opens a SpriteSheetEditor-style dialog that lets the user manually set
     * the slicing grid for the active layer's tileset. Each layer keeps its own
     * config, so different layers can use different tilesets/grids.
     */
    private void configureTilesetGrid() {
        EditorLayer layer = getActiveLayer();
        if (layer == null) return;

        // Ensure a config exists (seeded by auto-detect on load)
        if (layer.slicingConfig == null) {
            layer.slicingConfig = new TilemapLayeredData.SlicingConfig();
            layer.slicingConfig.columns = Math.max(1, layer.tileSetColumns);
            layer.slicingConfig.rows = Math.max(1,
                    layer.tileSetImage != null ? layer.tileSetImage.getHeight() / tileHeight : 1);
            layer.slicingConfig.frameWidth = tileWidth;
            layer.slicingConfig.frameHeight = tileHeight;
            layer.slicingConfig.offsetX = 0;
            layer.slicingConfig.offsetY = 0;
            layer.slicingConfig.spacingX = 0;
            layer.slicingConfig.spacingY = 0;
            layer.slicingConfig.columnsOverride = layer.tileSetColumns;
        }

        TilemapLayeredData.SlicingConfig cfg = layer.slicingConfig;

        // ---- Build the modal dialog ----
        JDialog dlg = new JDialog(this, "Tileset Grid Config — Layer: " + layer.name, true);
        dlg.setLayout(new BorderLayout(8, 8));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(8, 8, 8, 8));
        dlg.setSize(SettingsManager.getScaledSize(420), SettingsManager.getScaledSize(420));
        dlg.setLocationRelativeTo(this);

        JPanel form = new JPanel(new GridLayout(10, 2, 6, 6));
        form.setOpaque(false);

        JTextField columnsField = addGridField(form, "Columns:", String.valueOf(cfg.columns));
        JTextField rowsField = addGridField(form, "Rows:", String.valueOf(cfg.rows));
        JTextField frameWField = addGridField(form, "Frame Width:", String.valueOf(cfg.frameWidth));
        JTextField frameHField = addGridField(form, "Frame Height:", String.valueOf(cfg.frameHeight));
        JTextField offsetXField = addGridField(form, "Offset X:", String.valueOf(cfg.offsetX));
        JTextField offsetYField = addGridField(form, "Offset Y:", String.valueOf(cfg.offsetY));
        JTextField spacingXField = addGridField(form, "Spacing X:", String.valueOf(cfg.spacingX));
        JTextField spacingYField = addGridField(form, "Spacing Y:", String.valueOf(cfg.spacingY));

        // Per-layer tile size override (0 = follow the map's global tile size)
        JLabel ovlW = new JLabel("Layer Tile W (0 = map):");
        ovlW.setForeground(Color.WHITE);
        JTextField overrideWField = new JTextField(String.valueOf(layer.tileWidthOverride));
        overrideWField.setPreferredSize(new Dimension(SettingsManager.getScaledSize(60), 24));
        form.add(ovlW);
        form.add(overrideWField);

        JLabel ovlH = new JLabel("Layer Tile H (0 = map):");
        ovlH.setForeground(Color.WHITE);
        JTextField overrideHField = new JTextField(String.valueOf(layer.tileHeightOverride));
        overrideHField.setPreferredSize(new Dimension(SettingsManager.getScaledSize(60), 24));
        form.add(ovlH);
        form.add(overrideHField);

        dlg.add(form, BorderLayout.NORTH);

        // Live preview panel (draws the tileset with the slicing grid overlay)
        JPanel previewPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                drawSlicingPreview(g, layer);
            }
        };
        previewPanel.setPreferredSize(new Dimension(SettingsManager.getScaledSize(380), SettingsManager.getScaledSize(180)));
        previewPanel.setBackground(new Color(30, 30, 30));
        previewPanel.setDoubleBuffered(true);
        dlg.add(previewPanel, BorderLayout.CENTER);

        // Buttons
        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        btnRow.setOpaque(false);

        JButton autoDetectBtn = new JButton("Auto-Detect");
        autoDetectBtn.setToolTipText("Divide the tileset by the current column/row count to compute frame size");
        btnRow.add(autoDetectBtn);

        JButton okBtn = new JButton("Apply");
        okBtn.setToolTipText("Apply grid settings to this layer");
        btnRow.add(okBtn);

        JButton cancelBtn = new JButton("Cancel");
        cancelBtn.addActionListener(e -> dlg.dispose());
        btnRow.add(cancelBtn);

        dlg.add(btnRow, BorderLayout.SOUTH);

        // Apply on Enter/focus-lost for live preview updates
        java.util.function.Consumer<JTextField> registerLive = field ->
            field.addActionListener(e -> {
                readGridFields(cfg, columnsField, rowsField, frameWField, frameHField,
                        offsetXField, offsetYField, spacingXField, spacingYField,
                        overrideWField, overrideHField, layer);
                previewPanel.repaint();
            });
        for (JTextField f : new JTextField[]{columnsField, rowsField, frameWField, frameHField,
                offsetXField, offsetYField, spacingXField, spacingYField, overrideWField, overrideHField}) {
            registerLive.accept(f);
        }

        autoDetectBtn.addActionListener(e -> {
            readGridFields(cfg, columnsField, rowsField, frameWField, frameHField,
                    offsetXField, offsetYField, spacingXField, spacingYField,
                    overrideWField, overrideHField, layer);
            if (layer.tileSetImage != null && cfg.columns > 0 && cfg.rows > 0) {
                int imgW = layer.tileSetImage.getWidth();
                int imgH = layer.tileSetImage.getHeight();
                int autoW = (imgW - cfg.offsetX - (cfg.columns - 1) * cfg.spacingX) / cfg.columns;
                int autoH = (imgH - cfg.offsetY - (cfg.rows - 1) * cfg.spacingY) / cfg.rows;
                if (autoW > 0 && autoH > 0) {
                    cfg.frameWidth = autoW;
                    cfg.frameHeight = autoH;
                    frameWField.setText(String.valueOf(autoW));
                    frameHField.setText(String.valueOf(autoH));
                }
            }
            syncLayerConfigToColumns(layer);
            previewPanel.repaint();
        });

        okBtn.addActionListener(e -> {
            readGridFields(cfg, columnsField, rowsField, frameWField, frameHField,
                    offsetXField, offsetYField, spacingXField, spacingYField,
                    overrideWField, overrideHField, layer);
            syncLayerConfigToColumns(layer);
            dlg.dispose();
            refreshAll();
            ConsolePanel.writeLine("TilemapEditor: Updated grid config for layer '" + layer.name + "'");
        });

        // Dark theme
        Color bg = new Color(45, 45, 50);
        dlg.setBackground(bg);
        setDarkTheme(dlg.getContentPane(), bg, Color.WHITE);

        dlg.setVisible(true);
    }

    private JTextField addGridField(JPanel grid, String label, String defaultValue) {
        JLabel jl = new JLabel(label);
        jl.setForeground(Color.WHITE);
        JTextField tf = new JTextField(defaultValue);
        tf.setPreferredSize(new Dimension(SettingsManager.getScaledSize(60), 24));
        grid.add(jl);
        grid.add(tf);
        return tf;
    }

    /**
     * Reads the grid dialog fields into the layer's slicing config + overrides.
     */
    private void readGridFields(TilemapLayeredData.SlicingConfig cfg,
                                JTextField columnsField, JTextField rowsField,
                                JTextField frameWField, JTextField frameHField,
                                JTextField offsetXField, JTextField offsetYField,
                                JTextField spacingXField, JTextField spacingYField,
                                JTextField overrideWField, JTextField overrideHField,
                                EditorLayer layer) {
        try {
            cfg.columns = Math.max(1, Integer.parseInt(columnsField.getText().trim()));
            cfg.rows = Math.max(1, Integer.parseInt(rowsField.getText().trim()));
            cfg.frameWidth = Math.max(1, Integer.parseInt(frameWField.getText().trim()));
            cfg.frameHeight = Math.max(1, Integer.parseInt(frameHField.getText().trim()));
            cfg.offsetX = Math.max(0, Integer.parseInt(offsetXField.getText().trim()));
            cfg.offsetY = Math.max(0, Integer.parseInt(offsetYField.getText().trim()));
            cfg.spacingX = Math.max(0, Integer.parseInt(spacingXField.getText().trim()));
            cfg.spacingY = Math.max(0, Integer.parseInt(spacingYField.getText().trim()));
            layer.tileWidthOverride = Math.max(0, Integer.parseInt(overrideWField.getText().trim()));
            layer.tileHeightOverride = Math.max(0, Integer.parseInt(overrideHField.getText().trim()));

            // Recompute the legacy fast-path column count from the grid instead of
            // trusting the auto-detected value seeded at load time. Otherwise a stale
            // columnsOverride (> 0) makes computeTileSetColumns() wrap tile IDs by the
            // OLD column count, so tiles are ordered wrong and out-of-range IDs sample
            // empty/clipped source rects.
            cfg.columnsOverride = 0;
        } catch (NumberFormatException ex) {
            // Ignore and keep the last valid values
        }
    }

    /**
     * Keeps the legacy {@link EditorLayer#tileSetColumns} fast path in sync with
     * the current slicing config, so legacy consumers still see sensible columns.
     */
    private void syncLayerConfigToColumns(EditorLayer layer) {
        if (layer == null || layer.slicingConfig == null) return;
        int computed = layer.slicingConfig.computeTileSetColumns();
        if (computed > 0) {
            layer.tileSetColumns = computed;
        }
    }

    /**
     * Draws the tileset with a slicing grid overlay + frame numbers, mirroring
     * the SpriteSheetEditorDialog preview so users can verify their grid.
     */
    private void drawSlicingPreview(Graphics g, EditorLayer layer) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int pw = 380;
        int ph = 180;
        // Determine panel size from the graphics clip bounds (avoids casting Graphics to JPanel)
        java.awt.Rectangle clip = g.getClipBounds();
        if (clip != null && clip.width > 0 && clip.height > 0) {
            pw = clip.width;
            ph = clip.height;
        }

        g2.setColor(new Color(30, 30, 30));
        g2.fillRect(0, 0, pw, ph);

        if (layer == null || layer.tileSetImage == null || layer.slicingConfig == null) {
            g2.setColor(Color.GRAY);
            g2.drawString("No tileset loaded", 20, ph / 2);
            g2.dispose();
            return;
        }

        BufferedImage img = layer.tileSetImage;
        int srcW = Math.max(1, layer.effSrcWidth(tileWidth));
        int srcH = Math.max(1, layer.effSrcHeight(tileHeight));

        float scale = Math.min((float) pw / img.getWidth(), (float) ph / img.getHeight());
        if (scale > 1.0f) scale = 1.0f;
        int drawW = (int) (img.getWidth() * scale);
        int drawH = (int) (img.getHeight() * scale);
        int drawX = (pw - drawW) / 2;
        int drawY = (ph - drawH) / 2;

        g2.drawImage(img, drawX, drawY, drawW, drawH, null);

        TilemapLayeredData.SlicingConfig cfg = layer.slicingConfig;
        g2.setStroke(new BasicStroke(1.0f));
        g2.setColor(new Color(255, 255, 0, 120));
        g2.setFont(g2.getFont().deriveFont(Font.BOLD, 10));
        int id = 0;
        for (int row = 0; row < cfg.rows; row++) {
            for (int col = 0; col < cfg.columns; col++) {
                int fx = cfg.offsetX + col * (srcW + cfg.spacingX);
                int fy = cfg.offsetY + row * (srcH + cfg.spacingY);
                if (fx + srcW > img.getWidth() || fy + srcH > img.getHeight()) continue;
                int rx = drawX + (int) (fx * scale);
                int ry = drawY + (int) (fy * scale);
                int rw = Math.max(1, (int) (srcW * scale));
                int rh = Math.max(1, (int) (srcH * scale));
                g2.drawRect(rx, ry, rw, rh);
                g2.setColor(Color.CYAN);
                g2.drawString(String.valueOf(id), rx + 2, ry + 12);
                g2.setColor(new Color(255, 255, 0, 120));
                id++;
            }
        }

        g2.dispose();
    }

    /**
     * Shared image loading logic (tries TextureManager, textures dir, tilemaps dir, and absolute paths).
     */
    private BufferedImage loadImage(String path) {
        if (path == null || path.isEmpty()) return null;

        // Absolute path
        if (path.startsWith("/") || path.startsWith("\\")) {
            File file = new File(path);
            if (file.exists()) {
                try {
                    return ImageIO.read(file);
                } catch (IOException e) {
                    // fall through
                }
            }
            return null;
        }

        // Try TextureManager first
        BufferedImage img = TextureManager.getOrLoadTexture(path);
        if (img != null) return img;

        // Fallback: textures dir + path
        File texturesFile = new File(TEXTURES_DIR + path);
        if (texturesFile.exists()) {
            try {
                return ImageIO.read(texturesFile);
            } catch (IOException e) {
                // fall through
            }
        }

        // Fallback: tilemaps dir + path
        File tilemapsFile = new File(engine.EngineSettings.tilemapsDir + path);
        if (tilemapsFile.exists()) {
            try {
                return ImageIO.read(tilemapsFile);
            } catch (IOException e) {
                // fall through
            }
        }

        return null;
    }

    // ==========================================
    // COORDINATE CONVERSION
    // ==========================================

    private int screenToTileX(int screenX) {
        int originX = (mapCanvas.getWidth() - (int)(mapWidth * tileWidth * zoom)) / 2 + panX;
        return (int) ((screenX - originX) / (tileWidth * zoom));
    }

    private int screenToTileY(int screenY) {
        int originY = (mapCanvas.getHeight() - (int)(mapHeight * tileHeight * zoom)) / 2 + panY;
        return (int) ((screenY - originY) / (tileHeight * zoom));
    }

    // ==========================================
    // RENDERING
    // ==========================================

    private void refreshAll() {
        updatePaletteSize();
        mapCanvas.repaint();
        palettePanel.repaint();
    }

    /**
     * Recomputes the palette panel's preferred size from the tileset's own grid
     * columns and the current palette zoom, so the scroll pane shows the correct
     * horizontal/vertical scroll bars instead of reflowing tiles on resize.
     */
    private void updatePaletteSize() {
        if (palettePanel == null) return;
        EditorLayer layer = getActiveLayer();
        if (layer == null || layer.tileSetImage == null) {
            palettePanel.setPreferredSize(new Dimension(
                    SettingsManager.getScaledSize(220), SettingsManager.getScaledSize(200)));
            palettePanel.revalidate();
            if (paletteGridInfoLabel != null) paletteGridInfoLabel.setText("Grid: \u2014");
            return;
        }
        int gridCols = layer.paletteGridColumns();
        int cellSize = Math.max(8, (int) (PALETTE_TILE_SIZE * paletteZoom));
        int totalTiles = layer.paletteTileCount(tileWidth, tileHeight);
        int totalRows = Math.max(1, (totalTiles + gridCols - 1) / gridCols);
        palettePanel.setPreferredSize(new Dimension(
                Math.max(4, gridCols * cellSize + 4),
                Math.max(200, totalRows * cellSize + 4)));
        palettePanel.revalidate();
        if (paletteGridInfoLabel != null) {
            paletteGridInfoLabel.setText("Grid: " + gridCols + " cols \u00d7 " + totalRows
                    + " rows | Zoom: " + Math.round(paletteZoom * 100) + "%");
        }
    }

    /**
     * Fits the whole tileset grid horizontally inside the palette viewport.
     */
    private void fitPaletteZoom() {
        EditorLayer layer = getActiveLayer();
        if (layer == null || layer.tileSetImage == null || paletteScroll == null) {
            paletteZoom = 1.0;
            refreshAll();
            return;
        }
        int gridCols = layer.paletteGridColumns();
        int usable = Math.max(100, paletteScroll.getViewport().getWidth() - 8);
        double fit = (double) usable / (gridCols * PALETTE_TILE_SIZE);
        paletteZoom = Math.max(0.25, Math.min(4.0, fit));
        refreshAll();
    }

    /**
     * Draws all layers bottom-to-top on the map canvas.
     * The active layer's collision is shown as a semi-transparent red overlay.
     */
    private void drawMap(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = mapCanvas.getWidth();
        int h = mapCanvas.getHeight();

        // Background
        g2.setColor(new Color(40, 40, 40));
        g2.fillRect(0, 0, w, h);

        if (layers.isEmpty()) {
            g2.setColor(Color.GRAY);
            g2.drawString("No layers. Click '+' to add a layer.", 20, h / 2);
            g2.dispose();
            return;
        }

        // Calculate draw origin (centered)
        int totalW = (int) (mapWidth * tileWidth * zoom);
        int totalH = (int) (mapHeight * tileHeight * zoom);
        int originX = (w - totalW) / 2 + panX;
        int originY = (h - totalH) / 2 + panY;
        int tw = (int) (tileWidth * zoom);
        int th = (int) (tileHeight * zoom);

        // Draw layers in correct Z-order (bottom to top).
        // Non-active layers are rendered at reduced opacity (onion-skinning)
        // so the user can see them as reference while editing the active layer.
        // The active layer draws at full opacity on top of its proper position.
        // Layers without a loaded tileset still iterate so their empty-cell
        // backgrounds and grid context remain visible.
        for (int layerIdx = 0; layerIdx < layers.size(); layerIdx++) {
            EditorLayer layer = layers.get(layerIdx);

            boolean isActiveLayer = (layerIdx == activeLayerIndex);

            // Onion-skin: dim non-active layers, draw active layer at full
            if (isActiveLayer) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
            } else {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.30f));
            }

            for (int col = 0; col < mapWidth; col++) {
                if (col >= layer.tiles.length) break;
                int[] tileColumn = layer.tiles[col];
                if (tileColumn == null) continue;

                for (int row = 0; row < mapHeight; row++) {
                    if (row >= tileColumn.length) break;

                    int tileId = tileColumn[row];
                    int drawX = originX + col * tw;
                    int drawY = originY + row * th;

                    // Skip tiles off-screen
                    if (drawX + tw < 0 || drawX > w || drawY + th < 0 || drawY > h) continue;

                    if (tileId >= 0 && layer.tileSetImage != null) {
                        // Calculate source rect from the layer's own slicing config
                        int[] src = layer.sourceRectFor(tileId, tileWidth, tileHeight);
                        g2.drawImage(layer.tileSetImage,
                                drawX, drawY, drawX + tw, drawY + th,
                                src[0], src[1], src[0] + src[2], src[1] + src[3],
                                null);
                    }
                    // Empty cells (-1): draw nothing — let underlying layers show through
                    // Grid lines and the active-layer collision overlay handle the rest.

                    // Collision overlay: for the active layer, show red over blocked tiles
                    if (isActiveLayer && tileId >= 0 && layer.isTileBlocked(col, row)) {
                        g2.setColor(new Color(255, 0, 0, 80));
                        g2.fillRect(drawX, drawY, tw, th);
                    }
                }
            }
        }
        // Reset composite to full opacity for grid/overlays
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));

        // Grid lines (drawn on top of all layers)
        g2.setColor(new Color(80, 80, 80, 120));
        g2.setStroke(new BasicStroke(0.5f));
        for (int col = 0; col <= mapWidth; col++) {
            int x = originX + col * tw;
            g2.drawLine(x, originY, x, originY + totalH);
        }
        for (int row = 0; row <= mapHeight; row++) {
            int y = originY + row * th;
            g2.drawLine(originX, y, originX + totalW, y);
        }

        // Border around the map
        g2.setColor(Color.WHITE);
        g2.setStroke(new BasicStroke(1.5f));
        g2.drawRect(originX - 1, originY - 1, totalW + 2, totalH + 2);

        // Info overlay
        g2.setFont(g2.getFont().deriveFont(Font.BOLD, 11));
        g2.setColor(eraseMode ? new Color(255, 140, 100) : Color.CYAN);
        EditorLayer active = getActiveLayer();
        String layerInfo = (active != null) ? " | Active: " + active.name : "";
        String modeInfo = eraseMode ? " | Mode: ERASE" : "";
        g2.drawString(mapWidth + "x" + mapHeight + " tiles | "
                + tileWidth + "x" + tileHeight + "px | Zoom: "
                + String.format("%.0f%%", zoom * 100) + layerInfo + modeInfo, 6, 14);

        g2.dispose();
    }

    /**
     * Draws the tileset palette for the active layer.
     */
    private void drawPalette(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = palettePanel.getWidth();
        int h = palettePanel.getHeight();

        g2.setColor(new Color(30, 30, 30));
        g2.fillRect(0, 0, w, h);

        EditorLayer layer = getActiveLayer();
        if (layer == null || layer.tileSetImage == null) {
            g2.setColor(Color.GRAY);
            g2.drawString("Load a tileset for the active layer", 20, h / 2);
            g2.dispose();
            return;
        }

        BufferedImage tileSetImage = layer.tileSetImage;

        // Layout the palette in the tileset's own grid order (row-major), with a
        // fixed zoomable cell size. This keeps tile numbering identical to the
        // "Configure Grid..." preview instead of reflowing when the window resizes.
        int gridCols = layer.paletteGridColumns();
        int cellSize = Math.max(8, (int) (PALETTE_TILE_SIZE * paletteZoom));
        int totalTiles = layer.paletteTileCount(tileWidth, tileHeight);

        for (int i = 0; i < totalTiles; i++) {
            int palCol = i % gridCols;
            int palRow = i / gridCols;
            int px = palCol * cellSize;
            int py = palRow * cellSize;

            int[] src = layer.sourceRectFor(i, tileWidth, tileHeight);

            g2.drawImage(tileSetImage,
                    px, py, px + cellSize, py + cellSize,
                    src[0], src[1], src[0] + src[2], src[1] + src[3],
                    null);

            // Highlight selected brush
            if (i == brushTileId) {
                g2.setColor(Color.YELLOW);
                g2.setStroke(new BasicStroke(3f));
                g2.drawRect(px + 1, py + 1, cellSize - 2, cellSize - 2);
                g2.setStroke(new BasicStroke(1f));
            }

            // ID label
            g2.setColor(Color.LIGHT_GRAY);
            g2.setFont(g2.getFont().deriveFont(9f));
            g2.drawString(String.valueOf(i), px + 2, py + 10);
        }

        g2.dispose();
    }

    // ==========================================
    // STATIC LAUNCHER
    // ==========================================

    /**
     * Opens the tilemap editor dialog, creating it if needed.
     *
     * @param owner the parent JFrame
     */
    public static void open(JFrame owner) {
        TilemapEditorDialog dialog = new TilemapEditorDialog(owner);
        dialog.setVisible(true);
    }
}