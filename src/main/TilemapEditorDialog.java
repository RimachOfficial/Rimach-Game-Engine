package main;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import engine.TextureManager;
import engine.TilemapData;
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
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * A visual tilemap editor that lets users paint tiles onto a grid,
 * toggle collision, and save/load in the {@link TilemapData} JSON format.
 * <p>
 * Accessible from Tools &rarr; Tilemap Editor in the main menu.
 * </p>
 *
 * <h3>Workflow</h3>
 * <ol>
 *   <li>Load a tileset texture via Browse / Load.</li>
 *   <li>Click a tile in the palette (right panel) to select it as the brush.</li>
 *   <li>Click or drag on the map canvas (left panel) to paint.</li>
 *   <li>Right-click to erase (set tile ID to -1).</li>
 *   <li>Use the collision checkbox to toggle collision overlay mode.</li>
 *   <li>Save the result as a {@code .json} file usable by TilemapComponent.</li>
 * </ol>
 */
public class TilemapEditorDialog extends JDialog {

    // ==========================================
    // CONSTANTS
    // ==========================================
    private static final int CANVAS_WIDTH = 600;
    private static final int CANVAS_HEIGHT = 450;
    private static final int PALETTE_TILE_SIZE = 48;
    private static final int DEFAULT_MAP_W = 20;
    private static final int DEFAULT_MAP_H = 15;

    // ==========================================
    // DATA STATE
    // ==========================================
    private String tileSetTexturePath = "";
    private BufferedImage tileSetImage = null;
    private int tileSetColumns = 4;

    private int tileWidth = 32;
    private int tileHeight = 32;
    private int mapWidth = DEFAULT_MAP_W;
    private int mapHeight = DEFAULT_MAP_H;

    /** Tile ID grid: [col][row], -1 = empty. */
    private int[][] tiles;
    /** Collision grid: [col][row], true = blocked. */
    private boolean[][] collision;

    /** Currently selected tile ID in the palette (0-based). */
    private int brushTileId = 0;

    /** Whether collision editing mode is active. */
    private boolean collisionMode = false;

    /** Whether a tilemap has been loaded or created. */
    private boolean hasUnsavedChanges = false;

    // ==========================================
    // UI COMPONENTS
    // ==========================================
    private JTextField tilesetPathField;
    private JTextField mapWidthField;
    private JTextField mapHeightField;
    private JTextField tileWField;
    private JTextField tileHField;
    private JLabel brushPreviewLabel;
    private JCheckBox collisionCheckBox;

    private JPanel mapCanvas;
    private JPanel palettePanel;

    private JButton browseButton;
    private JButton loadButton;
    private JButton newButton;
    private JButton saveButton;
    private JButton openButton;
    private JButton resizeButton;
    private JButton clearButton;
    private JButton fillButton;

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
        super(owner, "Tilemap Editor", false);
        setSize(SettingsManager.getScaledSize(950), SettingsManager.getScaledSize(650));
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
        tiles = new int[mapWidth][mapHeight];
        collision = new boolean[mapWidth][mapHeight];
        for (int col = 0; col < mapWidth; col++) {
            for (int row = 0; row < mapHeight; row++) {
                tiles[col][row] = 0; // fill with first tile by default
                collision[col][row] = false;
            }
        }
        hasUnsavedChanges = false;
    }

    // ==========================================
    // UI SETUP
    // ==========================================

    private void initUI() {
        // ---- TOP: Tileset path + New/Open/Save buttons ----
        JPanel topPanel = new JPanel(new BorderLayout(6, 0));
        topPanel.setBorder(new EmptyBorder(0, 0, 6, 0));

        JPanel pathRow = new JPanel(new BorderLayout(6, 0));
        pathRow.setOpaque(false);
        JLabel pathLabel = new JLabel("Tileset (relative to textures dir):");
        pathLabel.setForeground(Color.WHITE);
        pathRow.add(pathLabel, BorderLayout.WEST);

        tilesetPathField = new JTextField();
        tilesetPathField.setToolTipText("e.g. terrain.png");
        pathRow.add(tilesetPathField, BorderLayout.CENTER);

        browseButton = new JButton("Browse...");
        pathRow.add(browseButton, BorderLayout.WEST);

        loadButton = new JButton("Load Tileset");
        pathRow.add(loadButton, BorderLayout.EAST);

        topPanel.add(pathRow, BorderLayout.NORTH);

        // File action buttons row
        JPanel fileBtnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        fileBtnRow.setOpaque(false);
        newButton = new JButton("New Map");
        openButton = new JButton("Open...");
        saveButton = new JButton("Save...");
        fileBtnRow.add(newButton);
        fileBtnRow.add(openButton);
        fileBtnRow.add(saveButton);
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
                new LineBorder(Color.GRAY), "Tileset Palette", 0, 0, null, Color.WHITE));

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

        JScrollPane paletteScroll = new JScrollPane(palettePanel);
        paletteScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        paletteScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        paletteWrapper.add(paletteScroll, BorderLayout.CENTER);
        rightPanel.add(paletteWrapper, BorderLayout.CENTER);

        // Settings panel (bottom right)
        JPanel settingsWrapper = new JPanel(new BorderLayout());
        settingsWrapper.setBorder(BorderFactory.createTitledBorder(
                new LineBorder(Color.GRAY), "Map Settings", 0, 0, null, Color.WHITE));

        JPanel settingsGrid = new JPanel(new GridLayout(6, 2, 4, 4));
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

        // Collision toggle
        JLabel collLabel = new JLabel("Collision Mode:");
        collLabel.setForeground(Color.WHITE);
        collisionCheckBox = new JCheckBox();
        collisionCheckBox.setOpaque(false);
        collisionCheckBox.setForeground(Color.WHITE);
        collisionCheckBox.setToolTipText("When checked, clicking tiles toggles collision on/off instead of painting");
        settingsGrid.add(collLabel);
        settingsGrid.add(collisionCheckBox);

        settingsWrapper.add(settingsGrid, BorderLayout.NORTH);

        // Action buttons
        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        actionPanel.setOpaque(false);

        resizeButton = new JButton("Resize");
        resizeButton.setToolTipText("Resize map to new dimensions (preserves existing tiles)");
        clearButton = new JButton("Clear");
        clearButton.setToolTipText("Set all tiles to empty (-1)");
        fillButton = new JButton("Fill");
        fillButton.setToolTipText("Fill all empty tiles with the current brush tile");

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
        browseButton.addActionListener(e -> browseTileset());
        loadButton.addActionListener(e -> loadTileset());

        newButton.addActionListener(e -> newMap());
        openButton.addActionListener(e -> openTilemap());
        saveButton.addActionListener(e -> saveTilemap());

        resizeButton.addActionListener(e -> resizeMap());
        clearButton.addActionListener(e -> clearMap());
        fillButton.addActionListener(e -> fillMap());

        collisionCheckBox.addActionListener(e -> {
            collisionMode = collisionCheckBox.isSelected();
            mapCanvas.repaint();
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

                if (tileSetImage == null) return;

                // Convert to tile coordinates
                int col = screenToTileX(e.getX());
                int row = screenToTileY(e.getY());
                if (col < 0 || col >= mapWidth || row < 0 || row >= mapHeight) return;

                if (e.getButton() == MouseEvent.BUTTON1) {
                    // Left click: paint or toggle collision
                    paintTile(col, row);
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

                if (tileSetImage == null) return;

                int col = screenToTileX(e.getX());
                int row = screenToTileY(e.getY());
                if (col < 0 || col >= mapWidth || row < 0 || row >= mapHeight) return;

                if ((e.getModifiersEx() & MouseEvent.BUTTON1_DOWN_MASK) != 0) {
                    paintTile(col, row);
                } else if ((e.getModifiersEx() & MouseEvent.BUTTON3_DOWN_MASK) != 0) {
                    eraseTile(col, row);
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                // Update status bar / cursor info if desired (no-op for now)
            }
        });

        mapCanvas.addMouseWheelListener(e -> {
            double oldZoom = zoom;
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
                if (tileSetImage == null) return;
                int palW = palettePanel.getWidth();
                int colsInPalette = Math.max(1, palW / PALETTE_TILE_SIZE);
                int col = e.getX() / PALETTE_TILE_SIZE;
                int row = e.getY() / PALETTE_TILE_SIZE;
                int index = row * colsInPalette + col;
                int maxTile = (tileSetImage.getWidth() / tileWidth) *
                              (tileSetImage.getHeight() / tileHeight);
                if (index >= 0 && index < maxTile) {
                    brushTileId = index;
                    brushPreviewLabel.setText(String.valueOf(brushTileId));
                    palettePanel.repaint();
                    mapCanvas.repaint();
                }
            }
        });

        // Auto-apply on tile dimension fields
        registerFieldSubmit(tileWField, this::readSettingsAndRefresh);
        registerFieldSubmit(tileHField, this::readSettingsAndRefresh);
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

    // ==========================================
    // DATA ACTIONS
    // ==========================================

    private void paintTile(int col, int row) {
        if (collisionMode) {
            collision[col][row] = !collision[col][row];
        } else {
            tiles[col][row] = brushTileId;
        }
        hasUnsavedChanges = true;
        mapCanvas.repaint();
    }

    private void eraseTile(int col, int row) {
        tiles[col][row] = -1;
        collision[col][row] = false;
        hasUnsavedChanges = true;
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
        tileSetImage = null;
        tileSetTexturePath = "";
        tilesetPathField.setText("");
        mapWidth = DEFAULT_MAP_W;
        mapHeight = DEFAULT_MAP_H;
        mapWidthField.setText(String.valueOf(mapWidth));
        mapHeightField.setText(String.valueOf(mapHeight));
        tileWidth = 32;
        tileHeight = 32;
        tileWField.setText("32");
        tileHField.setText("32");
        brushTileId = 0;
        brushPreviewLabel.setText("0");
        collisionMode = false;
        collisionCheckBox.setSelected(false);
        initEmptyMap();
        refreshAll();
    }

    private void openTilemap() {
        JFileChooser chooser = new JFileChooser(SettingsManager.tilemapConfigsDir);
        chooser.setDialogTitle("Open Tilemap");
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

            // Copy data
            tileWidth = data.tileWidth;
            tileHeight = data.tileHeight;
            mapWidth = data.mapWidth;
            mapHeight = data.mapHeight;
            tiles = data.tiles;
            collision = data.collision;

            // Update fields
            tileWField.setText(String.valueOf(tileWidth));
            tileHField.setText(String.valueOf(tileHeight));
            mapWidthField.setText(String.valueOf(mapWidth));
            mapHeightField.setText(String.valueOf(mapHeight));

            // Load associated tileset
            tileSetTexturePath = data.tileSetTexturePath != null ? data.tileSetTexturePath : "";
            tilesetPathField.setText(tileSetTexturePath);
            tileSetColumns = Math.max(1, data.tileSetColumns);
            loadTilesetInternal();

            hasUnsavedChanges = false;
            ConsolePanel.writeLine("TilemapEditor: Loaded tilemap from " + file.getName());
            refreshAll();
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Failed to open file: " + e.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void saveTilemap() {
        if (tileSetImage == null && tileSetTexturePath.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Load a tileset first.", "No Tileset", JOptionPane.WARNING_MESSAGE);
            return;
        }

        TilemapData data = new TilemapData();
        data.tileWidth = tileWidth;
        data.tileHeight = tileHeight;
        data.mapWidth = mapWidth;
        data.mapHeight = mapHeight;
        data.tiles = tiles;
        data.collision = collision;
        data.tileSetTexturePath = tileSetTexturePath;
        data.tileSetColumns = tileSetColumns;

        // Ensure tilemaps directory exists
        new File(SettingsManager.tilemapsDir).mkdirs();

        JFileChooser chooser = new JFileChooser(SettingsManager.tilemapConfigsDir);
        chooser.setDialogTitle("Save Tilemap");
        chooser.setFileFilter(new FileNameExtensionFilter("Tilemap JSON (*.json)", "json"));
        // Default filename
        String defaultName = "tilemap_" + mapWidth + "x" + mapHeight + ".json";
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
                hasUnsavedChanges = false;
                JOptionPane.showMessageDialog(this,
                        "Tilemap saved to:\n" + file.getName(),
                        "Saved", JOptionPane.INFORMATION_MESSAGE);
                ConsolePanel.writeLine("TilemapEditor: Saved tilemap to " + path);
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

    private void resizeMap() {
        try {
            int newW = Math.max(1, Integer.parseInt(mapWidthField.getText().trim()));
            int newH = Math.max(1, Integer.parseInt(mapHeightField.getText().trim()));

            int[][] newTiles = new int[newW][newH];
            boolean[][] newCollision = new boolean[newW][newH];

            for (int col = 0; col < newW; col++) {
                for (int row = 0; row < newH; row++) {
                    if (col < mapWidth && row < mapHeight) {
                        newTiles[col][row] = tiles[col][row];
                        newCollision[col][row] = collision[col][row];
                    } else {
                        newTiles[col][row] = -1; // empty for new cells
                        newCollision[col][row] = false;
                    }
                }
            }

            mapWidth = newW;
            mapHeight = newH;
            tiles = newTiles;
            collision = newCollision;
            hasUnsavedChanges = true;
            refreshAll();
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Invalid map dimensions.", "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void clearMap() {
        for (int col = 0; col < mapWidth; col++) {
            for (int row = 0; row < mapHeight; row++) {
                tiles[col][row] = -1;
                collision[col][row] = false;
            }
        }
        hasUnsavedChanges = true;
        refreshAll();
    }

    private void fillMap() {
        for (int col = 0; col < mapWidth; col++) {
            for (int row = 0; row < mapHeight; row++) {
                if (tiles[col][row] < 0) {
                    tiles[col][row] = brushTileId;
                }
            }
        }
        hasUnsavedChanges = true;
        refreshAll();
    }

    // ==========================================
    // TILESET LOADING
    // ==========================================

    private void browseTileset() {
        JFileChooser chooser = new JFileChooser(SettingsManager.tilemapsDir);
        chooser.setDialogTitle("Select Tileset");
        chooser.setFileFilter(new FileNameExtensionFilter(
                "Image Files (PNG, JPG)", "png", "jpg", "jpeg"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            String absTilemapsPath = new File(SettingsManager.tilemapsDir).getAbsolutePath();
            String absFilePath = selected.getAbsolutePath();
            String relativePath;
            if (absFilePath.startsWith(absTilemapsPath)) {
                relativePath = absFilePath.substring(absTilemapsPath.length());
                if (relativePath.startsWith("/") || relativePath.startsWith("\\")) {
                    relativePath = relativePath.substring(1);
                }
            } else {
                // File outside tilemaps dir — store the absolute path so it can be loaded directly
                relativePath = selected.getAbsolutePath();
            }
            tilesetPathField.setText(relativePath);
        }
    }

    private void loadTileset() {
        String path = tilesetPathField.getText().trim();
        if (path.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Enter a tileset path or browse for one.",
                    "No Path", JOptionPane.WARNING_MESSAGE);
            return;
        }
        tileSetTexturePath = path;
        loadTilesetInternal();
        refreshAll();
    }

    private void loadTilesetInternal() {
        if (tileSetTexturePath == null || tileSetTexturePath.isEmpty()) {
            tileSetImage = null;
            return;
        }

        BufferedImage img = null;

        // If the path is absolute (starts with /), load directly
        if (tileSetTexturePath.startsWith("/") || tileSetTexturePath.startsWith("\\")) {
            File file = new File(tileSetTexturePath);
            if (file.exists()) {
                try {
                    img = ImageIO.read(file);
                    if (img != null) {
                        ConsolePanel.writeLine("TilemapEditor: Loaded tileset (absolute path): " + tileSetTexturePath);
                    }
                } catch (IOException ex) {
                    // fall through
                }
            }
        } else {
            // Try TextureManager first (resolves relative to textures dir)
            img = TextureManager.getOrLoadTexture(tileSetTexturePath);
            if (img != null) {
                ConsolePanel.writeLine("TilemapEditor: Loaded tileset: " + tileSetTexturePath);
            } else {
                // Fallback: try textures dir + path directly
                String texturesFullPath = SettingsManager.texturesDir + tileSetTexturePath;
                File file = new File(texturesFullPath);
                if (file.exists()) {
                    try {
                        img = ImageIO.read(file);
                        if (img != null) {
                            ConsolePanel.writeLine("TilemapEditor: Loaded tileset (textures dir): " + texturesFullPath);
                        }
                    } catch (IOException ex) {
                        // fall through
                    }
                }
            }
            // Fallback: try tilemaps dir + path directly (for tilesets stored in assets/tilemaps/)
            if (img == null) {
                String tilemapsFullPath = SettingsManager.tilemapsDir + tileSetTexturePath;
                File tilemapsFile = new File(tilemapsFullPath);
                if (tilemapsFile.exists()) {
                    try {
                        img = ImageIO.read(tilemapsFile);
                        if (img != null) {
                            ConsolePanel.writeLine("TilemapEditor: Loaded tileset (tilemaps dir): " + tilemapsFullPath);
                        }
                    } catch (IOException ex) {
                        // fall through
                    }
                }
            }
        }

        if (img == null) {
            JOptionPane.showMessageDialog(this, "Failed to load tileset: " + tileSetTexturePath,
                    "Load Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        tileSetImage = img;

        // Auto-detect tileSetColumns from texture width
        tileSetColumns = Math.max(1, tileSetImage.getWidth() / tileWidth);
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
        mapCanvas.repaint();
        palettePanel.repaint();
    }

    private void drawMap(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = mapCanvas.getWidth();
        int h = mapCanvas.getHeight();

        // Background
        g2.setColor(new Color(40, 40, 40));
        g2.fillRect(0, 0, w, h);

        if (tileSetImage == null) {
            g2.setColor(Color.GRAY);
            g2.drawString("No tileset loaded. Browse and click Load Tileset.", 20, h / 2);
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

        // Draw each tile
        for (int col = 0; col < mapWidth; col++) {
            for (int row = 0; row < mapHeight; row++) {
                int tileId = tiles[col][row];
                int drawX = originX + col * tw;
                int drawY = originY + row * th;

                // Skip tiles off-screen
                if (drawX + tw < 0 || drawX > w || drawY + th < 0 || drawY > h) continue;

                if (tileId >= 0) {
                    // Calculate source rect on tileset
                    int srcX = (tileId % tileSetColumns) * tileWidth;
                    int srcY = (tileId / tileSetColumns) * tileHeight;
                    g2.drawImage(tileSetImage,
                            drawX, drawY, drawX + tw, drawY + th,
                            srcX, srcY, srcX + tileWidth, srcY + tileHeight,
                            null);
                } else {
                    // Empty cell: draw a subtle crosshatch
                    g2.setColor(new Color(50, 50, 55));
                    g2.fillRect(drawX, drawY, tw, th);
                }

                // Collision overlay (semi-transparent red)
                if (collision[col][row]) {
                    g2.setColor(new Color(255, 0, 0, 80));
                    g2.fillRect(drawX, drawY, tw, th);
                }
            }
        }

        // Grid lines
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
        g2.setColor(Color.CYAN);
        g2.drawString(mapWidth + "x" + mapHeight + " tiles | " +
                tileWidth + "x" + tileHeight + "px | Zoom: " + String.format("%.0f%%", zoom * 100), 6, 14);

        g2.dispose();
    }

    private void drawPalette(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = palettePanel.getWidth();
        int h = palettePanel.getHeight();

        g2.setColor(new Color(30, 30, 30));
        g2.fillRect(0, 0, w, h);

        if (tileSetImage == null) {
            g2.setColor(Color.GRAY);
            g2.drawString("Load a tileset", 20, h / 2);
            g2.dispose();
            return;
        }

        int colsInPalette = Math.max(1, w / PALETTE_TILE_SIZE);
        int totalTilesX = tileSetImage.getWidth() / tileWidth;
        int totalTilesY = tileSetImage.getHeight() / tileHeight;
        int totalTiles = totalTilesX * totalTilesY;

        for (int i = 0; i < totalTiles; i++) {
            int palCol = i % colsInPalette;
            int palRow = i / colsInPalette;
            int px = palCol * PALETTE_TILE_SIZE;
            int py = palRow * PALETTE_TILE_SIZE;

            int srcX = (i % tileSetColumns) * tileWidth;
            int srcY = (i / tileSetColumns) * tileHeight;

            g2.drawImage(tileSetImage,
                    px, py, px + PALETTE_TILE_SIZE, py + PALETTE_TILE_SIZE,
                    srcX, srcY, srcX + tileWidth, srcY + tileHeight,
                    null);

            // Highlight selected brush
            if (i == brushTileId) {
                g2.setColor(Color.YELLOW);
                g2.setStroke(new BasicStroke(3f));
                g2.drawRect(px + 1, py + 1, PALETTE_TILE_SIZE - 2, PALETTE_TILE_SIZE - 2);
                g2.setStroke(new BasicStroke(1f));
            }

            // ID label
            g2.setColor(Color.LIGHT_GRAY);
            g2.setFont(g2.getFont().deriveFont(9f));
            g2.drawString(String.valueOf(i), px + 2, py + 10);
        }

        // Set preferred height of palette panel to fit tiles
        int paletteRows = (totalTiles + colsInPalette - 1) / colsInPalette;
        int prefH = Math.max(paletteRows * PALETTE_TILE_SIZE + 4, 200);
        palettePanel.setPreferredSize(new Dimension(
                SettingsManager.getScaledSize(220), prefH));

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