package main;

import com.google.gson.Gson;
import engine.AudioManager;
import engine.TextureManager;
import engine.TilemapData;
import engine.TilemapLayeredData;
import engine.assets.AssetDatabase;
import engine.assets.AssetDatabase.AssetEntry;
import engine.assets.AssetDatabase.Category;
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
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * RPG-Maker-style asset manager dialog.
 * <p>
 * Shows every imported asset per category (Textures, SFX, Music, Tilemaps,
 * Tilemap Configs, Slicing Configs) with buttons to import more files,
 * remove existing ones, refresh the scan, open the containing folder, and
 * launch the Tilemap Editor / Sprite Sheet Editor tools.
 * </p>
 *
 * <p>Includes a live preview pane:
 * <ul>
 *   <li><b>Textures / Tilemaps</b> — pixel-art (nearest-neighbor) image preview
 *       with zoom and pan.</li>
 *   <li><b>SFX / Music</b> — Play / Stop buttons (uses the engine AudioManager).</li>
 *   <li><b>Tilemap Configs</b> — visual tile grid render (single-layer and
 *       layered formats), tileset-aware with fallback colors when the tileset
 *       texture cannot be resolved.</li>
 *   <li><b>Slicing Configs</b> — visual spritesheet render with the sliced
 *       frame rectangles overlaid, like the Sprite Sheet Editor.</li>
 * </ul>
 * All visual previews support mouse-wheel zoom and middle-button drag pan;
 * double-click resets the view.
 * </p>
 *
 * <p>Paths are auto-filled — the inspector uses the AssetDatabase dropdowns
 * (see {@link main.inspector.AssetFieldPanel}) so the user never types paths.</p>
 */
@SuppressWarnings("this-escape")
public class AssetManagerDialog extends JDialog {
    private static final long serialVersionUID = 1L;

    private final JTabbedPane tabs = new JTabbedPane();

    public AssetManagerDialog(JFrame owner) {
        super(owner, "Asset Manager", false);
        setSize(SettingsManager.getScaledSize(760), SettingsManager.getScaledSize(540));
        setLocationRelativeTo(owner);
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        ((JPanel) getContentPane()).setBorder(new EmptyBorder(8, 8, 8, 8));

        AssetDatabase.ensureDirectories();
        AssetDatabase.forceRefresh();

        for (Category cat : Category.values()) {
            tabs.addTab(cat.getDisplayName(), buildCategoryPanel(cat));
        }

        add(tabs, BorderLayout.CENTER);

        // Bottom: global refresh + close
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        bottom.setOpaque(false);

        JButton refreshBtn = new JButton("Refresh All");
        refreshBtn.setToolTipText("Rescan all asset folders");
        refreshBtn.addActionListener(e -> refreshAll());

        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dispose());

        bottom.add(refreshBtn);
        bottom.add(closeBtn);
        add(bottom, BorderLayout.SOUTH);

        applyDarkTheme();
    }

    // ==========================================
    // PANEL CONSTRUCTION
    // ==========================================

    private JPanel buildCategoryPanel(Category cat) {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setOpaque(false);

        // List of imported assets
        DefaultListModel<String> model = new DefaultListModel<>();
        JList<String> list = new JList<>(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(new Color(50, 50, 55));
        list.setForeground(Color.WHITE);
        list.setSelectionBackground(new Color(80, 90, 110));

        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createTitledBorder(
            BorderFactory.createLineBorder(Color.GRAY),
            "Imported " + cat.getDisplayName() + " (" + cat.getBaseDir() + ")",
            0, 0, null, Color.WHITE));
        panel.add(scroll, BorderLayout.CENTER);

        // Refresh list contents
        reloadList(cat, model);

        // Preview pane (bottom)
        JPanel previewContainer = new JPanel(new BorderLayout());
        previewContainer.setOpaque(false);
        previewContainer.setPreferredSize(new Dimension(0, SettingsManager.getScaledSize(260)));
        JPanel hintPanel = new JPanel(new BorderLayout());
        hintPanel.setOpaque(false);
        JLabel hintLabel = new JLabel("  Select an asset to preview", JLabel.CENTER);
        hintLabel.setForeground(Color.GRAY);
        hintPanel.add(hintLabel, BorderLayout.CENTER);
        previewContainer.add(hintPanel, BorderLayout.CENTER);
        panel.add(previewContainer, BorderLayout.SOUTH);

        list.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            String selected = list.getSelectedValue();
            AssetEntry entry = selected != null ? AssetDatabase.find(cat, selected) : null;
            updatePreview(previewContainer, cat, entry);
        });

        // Buttons
        JPanel controls = new JPanel(new GridLayout(0, 1, 4, 4));
        controls.setOpaque(false);

        JButton importBtn = new JButton("Import…");
        importBtn.setToolTipText("Copy a file into " + cat.getBaseDir());
        importBtn.addActionListener(e -> importAsset(cat, model, list));

        JButton removeBtn = new JButton("Remove");
        removeBtn.setToolTipText("Delete the selected asset from the folder");
        removeBtn.addActionListener(e -> removeAsset(cat, model, list));

        JButton revealBtn = new JButton("Reveal in Folder");
        revealBtn.setToolTipText("Open the asset folder in the file manager");
        revealBtn.addActionListener(e -> revealFolder(cat));

        controls.add(importBtn);
        controls.add(removeBtn);
        controls.add(revealBtn);

        // Tool launchers (only meaningful for these categories)
        if (cat == Category.TILEMAPS || cat == Category.TILEMAP_CONFIGS) {
            JButton tilemapEditorBtn = new JButton("Open Tilemap Editor…");
            tilemapEditorBtn.setToolTipText("Create/edit tilemaps with the visual editor");
            tilemapEditorBtn.addActionListener(e -> TilemapEditorDialog.open(getOwnerFrame()));
            controls.add(tilemapEditorBtn);
        }
        if (cat == Category.TEXTURES || cat == Category.SLICING_CONFIGS) {
            JButton spriteEditorBtn = new JButton("Open Sprite Sheet Editor…");
            spriteEditorBtn.setToolTipText("Slice spritesheets and create animation clips");
            spriteEditorBtn.addActionListener(e -> SpriteSheetEditorDialog.open(getOwnerFrame()));
            controls.add(spriteEditorBtn);

            JButton slicingFolderBtn = new JButton("Go to Slicing Configs");
            slicingFolderBtn.setToolTipText("Open " + Category.SLICING_CONFIGS.getBaseDir());
            slicingFolderBtn.addActionListener(e -> revealFolder(Category.SLICING_CONFIGS));
            controls.add(slicingFolderBtn);
        }

        panel.add(controls, BorderLayout.EAST);
        return panel;
    }

    // ==========================================
    // PREVIEW
    // ==========================================

    private void updatePreview(JPanel container, Category cat, AssetEntry entry) {
        container.removeAll();

        if (entry == null || entry.file == null || !entry.file.isFile()) {
            JLabel hint = new JLabel("  No asset selected", JLabel.CENTER);
            hint.setForeground(Color.GRAY);
            container.add(hint, BorderLayout.CENTER);
            container.revalidate();
            container.repaint();
            return;
        }

        if (cat == Category.TEXTURES || cat == Category.TILEMAPS) {
            container.add(buildImagePreview(entry), BorderLayout.CENTER);
        } else if (cat == Category.SFX || cat == Category.MUSIC) {
            container.add(buildAudioPreview(entry), BorderLayout.CENTER);
        } else if (cat == Category.TILEMAP_CONFIGS || cat == Category.SLICING_CONFIGS) {
            container.add(buildConfigPreview(entry), BorderLayout.CENTER);
        } else {
            JLabel hint = new JLabel("  " + entry.relativePath, JLabel.CENTER);
            hint.setForeground(Color.WHITE);
            container.add(hint, BorderLayout.CENTER);
        }

        container.revalidate();
        container.repaint();
    }

    /**
     * Pixel-art image preview with 1:1 default zoom, nearest-neighbor scaling,
     * mouse-wheel zoom and middle-button drag pan. Double-click resets the view.
     */
    private JComponent buildImagePreview(AssetEntry entry) {
        final BufferedImage img = readImage(entry);
        if (img == null) {
            JLabel err = new JLabel("  Unable to preview: " + entry.name, JLabel.CENTER);
            err.setForeground(new Color(255, 120, 120));
            return err;
        }

        return new ZoomPanPanel((g2, p) -> {
            int w = p.getWidth();
            int h = p.getHeight();
            drawCheckerboard(g2, w, h);

            double zoom = p.zoom;
            int imgW = img.getWidth();
            int imgH = img.getHeight();
            int drawW = (int) (imgW * zoom);
            int drawH = (int) (imgH * zoom);
            if (drawW <= 0 || drawH <= 0) return;

            // Uniform aspect ratio, centered, offset by pan
            int drawX = (w - drawW) / 2 + p.panX;
            int drawY = (h - drawH) / 2 + p.panY;

            g2.drawImage(img, drawX, drawY, drawW, drawH, null);

            g2.setColor(Color.GRAY);
            g2.drawRect(drawX - 1, drawY - 1, drawW + 2, drawH + 2);

            // File info line
            g2.setColor(Color.WHITE);
            g2.setFont(g2.getFont().deriveFont(Font.BOLD, 11));
            String info = String.format("%s  (%dx%d)  Zoom: %.0f%%", entry.name, imgW, imgH, zoom * 100);
            int textW = g2.getFontMetrics().stringWidth(info);
            g2.drawString(info, Math.max(4, (w - textW) / 2), h - 6);
        });
    }

    /** Reads an image file, returning null if it cannot be decoded. */
    private static BufferedImage readImage(AssetEntry entry) {
        try {
            return ImageIO.read(entry.file);
        } catch (IOException ex) {
            return null;
        }
    }

    /** SFX / Music preview with Play and Stop buttons. */
    private JPanel buildAudioPreview(AssetEntry entry) {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setOpaque(true);
        panel.setBackground(new Color(40, 40, 44));
        panel.setBorder(BorderFactory.createLineBorder(Color.GRAY));

        JLabel info = new JLabel("  " + entry.name, JLabel.CENTER);
        info.setForeground(Color.WHITE);
        info.setFont(info.getFont().deriveFont(Font.BOLD, 12));

        JLabel status = new JLabel(" ", JLabel.CENTER);
        status.setForeground(new Color(140, 220, 140));
        panel.add(info, BorderLayout.NORTH);
        panel.add(status, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 4));
        buttons.setOpaque(false);

        JButton playBtn = new JButton("▶ Play");
        playBtn.setToolTipText(entry.category.getDisplayName() + " preview");
        playBtn.addActionListener(e -> {
            try {
                String abs = entry.file.getAbsolutePath();
                if (entry.category == Category.SFX) {
                    AudioManager.stopAllSFX();
                    AudioManager.playSFXNow(abs, 1.0f);
                    status.setText("Playing SFX…");
                } else {
                    AudioManager.playMusic(abs);
                    status.setText("Playing music…");
                }
            } catch (Exception ex) {
                status.setForeground(new Color(255, 120, 120));
                status.setText("Playback failed: " + ex.getMessage());
            }
        });

        JButton stopBtn = new JButton("■ Stop");
        stopBtn.setToolTipText("Stop all audio previews");
        stopBtn.addActionListener(e -> {
            AudioManager.stopAllSFX();
            AudioManager.stopMusic();
            status.setForeground(new Color(140, 220, 140));
            status.setText("Stopped");
        });

        buttons.add(playBtn);
        buttons.add(stopBtn);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /**
     * Visual config preview: tilemap configs render as a tile grid (layered or
     * single-layer), slicing configs render as a spritesheet with frame overlays.
     * Falls back to a raw JSON readout when the JSON cannot be parsed visually.
     */
    private JComponent buildConfigPreview(AssetEntry entry) {
        if (entry.category == Category.TILEMAP_CONFIGS) {
            // Try layered format first, then single-layer.
            try (FileReader reader = new FileReader(entry.file)) {
                TilemapLayeredData layered = new Gson().fromJson(reader, TilemapLayeredData.class);
                if (layered != null && layered.isValid()) {
                    return buildTilemapLayeredPreview(entry, layered);
                }
            } catch (Exception ex) {
                // fall through to single-layer parse
            }
            try (FileReader reader = new FileReader(entry.file)) {
                TilemapData single = new Gson().fromJson(reader, TilemapData.class);
                // Lenient check: collision is optional in old configs (unlike TilemapData.isValid)
                if (single != null && single.tileWidth > 0 && single.tileHeight > 0
                    && single.mapWidth > 0 && single.mapHeight > 0
                    && single.tiles != null && single.tiles.length >= single.mapWidth) {
                    return buildTilemapSinglePreview(entry, single);
                }
            } catch (Exception ex) {
                // fall through to raw text
            }
            return buildJsonPreview(entry);
        }

        if (entry.category == Category.SLICING_CONFIGS) {
            try (FileReader reader = new FileReader(entry.file)) {
                SpriteSheetEditorDialog.SlicingConfig cfg =
                    new Gson().fromJson(reader, SpriteSheetEditorDialog.SlicingConfig.class);
                if (cfg != null && cfg.texturePath != null && !cfg.texturePath.isEmpty()) {
                    return buildSlicingPreview(entry, cfg);
                }
            } catch (Exception ex) {
                // fall through to raw text
            }
            return buildJsonPreview(entry);
        }

        return buildJsonPreview(entry);
    }

    /** Raw JSON readout, used when a config cannot be rendered visually. */
    private JComponent buildJsonPreview(AssetEntry entry) {
        StringBuilder sb = new StringBuilder();
        try {
            byte[] bytes = Files.readAllBytes(entry.file.toPath());
            String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
            // Cap the preview to keep the dialog snappy
            if (text.length() > 6000) {
                sb.append(text, 0, 6000).append("\n… (truncated)");
            } else {
                sb.append(text);
            }
        } catch (IOException ex) {
            sb.append("Failed to read file: ").append(ex.getMessage());
        }

        JTextArea area = new JTextArea(sb.toString());
        area.setEditable(false);
        area.setBackground(new Color(30, 30, 34));
        area.setForeground(new Color(210, 220, 230));
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));

        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(Color.GRAY));
        scroll.setPreferredSize(new Dimension(0, 0));
        return scroll;
    }

    // ==========================================
    // ZOOM / PAN PREVIEW CANVAS
    // ==========================================

    private interface PreviewPainter {
        void paint(Graphics2D g2, ZoomPanPanel panel);
    }

    /**
     * Preview canvas with mouse-wheel zoom (snapped to crisp integer zoom for
     * pixel art), middle-button drag pan, and double-click to reset the view.
     */
    private final class ZoomPanPanel extends JPanel {
        private static final long serialVersionUID = 1L;

        double zoom = 1.0;
        int panX = 0;
        int panY = 0;
        private boolean isPanning = false;
        private int lastPanMX;
        private int lastPanMY;
        private final PreviewPainter painter;

        ZoomPanPanel(PreviewPainter painter) {
            this.painter = painter;
            setOpaque(true);
            setBackground(new Color(40, 40, 44));
            setBorder(BorderFactory.createLineBorder(Color.GRAY));

            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON2) {
                        isPanning = true;
                        lastPanMX = e.getX();
                        lastPanMY = e.getY();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON2) {
                        isPanning = false;
                    }
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2 && e.getButton() == MouseEvent.BUTTON1) {
                        zoom = 1.0;
                        panX = 0;
                        panY = 0;
                        repaint();
                    }
                }
            });

            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseDragged(MouseEvent e) {
                    if (isPanning) {
                        panX += e.getX() - lastPanMX;
                        panY += e.getY() - lastPanMY;
                        lastPanMX = e.getX();
                        lastPanMY = e.getY();
                        repaint();
                    }
                }
            });

            addMouseWheelListener(e -> {
                double factor = e.getWheelRotation() < 0 ? 1.2 : 1.0 / 1.2;
                double next = zoom * factor;
                // Snap to integer zoom when close — keeps pixel art crisp
                int nearest = (int) Math.round(next);
                if (nearest >= 1 && Math.abs(next - nearest) < 0.12) {
                    next = nearest;
                }
                zoom = Math.max(0.25, Math.min(8.0, next));
                repaint();
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            // Nearest-neighbor for pixel art (no blurry bilinear interpolation)
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            painter.paint(g2, this);
            g2.dispose();
        }
    }

    /** Dark checkerboard backdrop, useful for showing sprite transparency. */
    private static void drawCheckerboard(Graphics2D g2, int w, int h) {
        int s = 8;
        for (int y = 0; y < h; y += s) {
            for (int x = 0; x < w; x += s) {
                boolean light = ((x / s) + (y / s)) % 2 == 0;
                g2.setColor(light ? new Color(52, 52, 58) : new Color(40, 40, 44));
                g2.fillRect(x, y, s, s);
            }
        }
    }

    // ==========================================
    // TILEMAP CONFIG PREVIEWS
    // ==========================================

    /** One renderable layer: tile grid + optional tileset image + collision. */
    private static final class TileLayerView {
        final String name;
        final int[][] tiles;
        final BufferedImage tileSetImage;
        final int tileSetColumns;
        final boolean[][] collision; // may be null
        final boolean hasCollision;  // layer-wide fallback when collision is null

        TileLayerView(String name, int[][] tiles, BufferedImage tileSetImage, int tileSetColumns,
                boolean[][] collision, boolean hasCollision) {
            this.name = name;
            this.tiles = tiles;
            this.tileSetImage = tileSetImage;
            this.tileSetColumns = tileSetColumns;
            this.collision = collision;
            this.hasCollision = hasCollision;
        }
    }

    private JComponent buildTilemapSinglePreview(AssetEntry entry, TilemapData data) {
        BufferedImage tileset = loadImage(data.tileSetTexturePath);
        String layerName = (data.tileSetTexturePath != null && !data.tileSetTexturePath.isEmpty())
            ? data.tileSetTexturePath : "tiles";
        List<TileLayerView> layers = new ArrayList<>();
        layers.add(new TileLayerView(layerName, data.tiles, tileset,
            Math.max(1, data.tileSetColumns), data.collision, false));
        return new ZoomPanPanel((g2, p) -> drawTilemapPreview(g2, p, entry,
            data.tileWidth, data.tileHeight, data.mapWidth, data.mapHeight, layers));
    }

    private JComponent buildTilemapLayeredPreview(AssetEntry entry, TilemapLayeredData data) {
        List<TileLayerView> layers = new ArrayList<>();
        for (TilemapLayeredData.Layer srcLayer : data.layers) {
            String name = (srcLayer.name != null && !srcLayer.name.isEmpty())
                ? srcLayer.name : "layer";
            layers.add(new TileLayerView(name, srcLayer.tiles,
                loadImage(srcLayer.tileSetTexturePath),
                Math.max(1, srcLayer.tileSetColumns),
                srcLayer.collision, srcLayer.hasCollision));
        }
        return new ZoomPanPanel((g2, p) -> drawTilemapPreview(g2, p, entry,
            data.tileWidth, data.tileHeight, data.mapWidth, data.mapHeight, layers));
    }

    /**
     * Renders a tile grid like the Tilemap Editor canvas: tiles from each
     * layer's tileset (or placeholder colors when the tileset is missing),
     * grid lines, collision overlay, and an info readout.
     */
    private void drawTilemapPreview(Graphics2D g2, ZoomPanPanel panel, AssetEntry entry,
            int tileW, int tileH, int mapW, int mapH, List<TileLayerView> layers) {
        int w = panel.getWidth();
        int h = panel.getHeight();

        g2.setColor(new Color(26, 26, 30));
        g2.fillRect(0, 0, w, h);

        if (layers.isEmpty()) {
            g2.setColor(Color.GRAY);
            g2.drawString("No layers in config", 10, 20);
            return;
        }

        boolean anyMissingTileset = false;
        for (TileLayerView layer : layers) {
            if (layer.tileSetImage == null) {
                anyMissingTileset = true;
                break;
            }
        }

        double zoom = panel.zoom;
        int totalW = (int) (mapW * tileW * zoom);
        int totalH = (int) (mapH * tileH * zoom);
        if (totalW <= 0 || totalH <= 0) return;
        int originX = (w - totalW) / 2 + panel.panX;
        int originY = (h - totalH) / 2 + panel.panY;
        int tw = (int) (tileW * zoom);
        int th = (int) (tileH * zoom);

        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Draw layer cells bottom-to-top (empty cells fall through to lower layers)
        for (TileLayerView layer : layers) {
            boolean useTileset = layer.tileSetImage != null;
            boolean showTileIds = zoom >= 3 && !useTileset;
            for (int col = 0; col < mapW; col++) {
                if (col >= layer.tiles.length) break;
                int[] column = layer.tiles[col];
                if (column == null) continue;
                for (int row = 0; row < mapH; row++) {
                    if (row >= column.length) break;
                    int tileId = column[row];
                    if (tileId < 0) continue;
                    int dx = originX + col * tw;
                    int dy = originY + row * th;
                    if (dx + tw < 0 || dx > w || dy + th < 0 || dy > h) continue;

                    if (useTileset) {
                        int srcX = (tileId % layer.tileSetColumns) * tileW;
                        int srcY = (tileId / layer.tileSetColumns) * tileH;
                        g2.drawImage(layer.tileSetImage, dx, dy, dx + tw, dy + th,
                            srcX, srcY, srcX + tileW, srcY + tileH, null);
                    } else {
                        // Stable placeholder color derived from the tile id
                        float hue = ((tileId * 47) & 0xFF) / 255f;
                        g2.setColor(Color.getHSBColor(hue, 0.5f, 0.6f));
                        g2.fillRect(dx, dy, tw, th);
                        if (showTileIds) {
                            g2.setColor(new Color(255, 255, 255, 160));
                            g2.drawString(String.valueOf(tileId), dx + 2, dy + 12);
                        }
                    }
                }
            }
        }

        // Grid lines
        g2.setStroke(new BasicStroke(0.5f));
        g2.setColor(new Color(120, 120, 130, 150));
        for (int col = 0; col <= mapW; col++) {
            int x = originX + col * tw;
            g2.drawLine(x, originY, x, originY + totalH);
        }
        for (int row = 0; row <= mapH; row++) {
            int y = originY + row * th;
            g2.drawLine(originX, y, originX + totalW, y);
        }

        // Map border
        g2.setColor(Color.WHITE);
        g2.setStroke(new BasicStroke(1.5f));
        g2.drawRect(originX - 1, originY - 1, totalW + 2, totalH + 2);

        // Collision overlay: red over any cell blocked by any layer
        boolean[][] mask = computeCollisionMask(layers, mapW, mapH);
        if (mask != null) {
            g2.setColor(new Color(255, 0, 0, 80));
            for (int col = 0; col < mapW; col++) {
                for (int row = 0; row < mapH; row++) {
                    if (mask[col][row]) {
                        g2.fillRect(originX + col * tw, originY + row * th, tw, th);
                    }
                }
            }
        }

        // Info overlays
        g2.setFont(g2.getFont().deriveFont(Font.BOLD, 11));
        g2.setColor(Color.CYAN);
        String info = String.format("%dx%d tiles | %dx%d px | Zoom: %.0f%%",
            mapW, mapH, tileW, tileH, zoom * 100);
        g2.drawString(info, 6, 14);

        StringBuilder layerNames = new StringBuilder();
        for (int i = 0; i < layers.size(); i++) {
            if (i > 0) layerNames.append(", ");
            layerNames.append(layers.get(i).name);
        }
        g2.setColor(new Color(200, 200, 210));
        g2.setFont(g2.getFont().deriveFont(Font.PLAIN, 11));
        g2.drawString("Layers: " + layerNames, 6, 28);

        if (anyMissingTileset) {
            g2.setColor(new Color(255, 180, 80));
            g2.drawString("Some tileset textures were not found — showing placeholder colors", 6, 42);
        }

        // Entry name at the bottom
        g2.setColor(Color.WHITE);
        g2.setFont(g2.getFont().deriveFont(Font.PLAIN, 11));
        String name = entry.name;
        int nw = g2.getFontMetrics().stringWidth(name);
        g2.drawString(name, Math.max(4, (w - nw) / 2), h - 6);
    }

    /**
     * Builds the combined blocked-cell mask across all layers. Returns null when
     * no cell is blocked (avoids tinting the whole map with nothing painted).
     */
    private static boolean[][] computeCollisionMask(List<TileLayerView> layers, int mapW, int mapH) {
        boolean[][] mask = new boolean[mapW][mapH];
        boolean any = false;
        for (TileLayerView layer : layers) {
            for (int c = 0; c < mapW; c++) {
                if (c >= layer.tiles.length) continue;
                int[] column = layer.tiles[c];
                if (column == null) continue;
                for (int r = 0; r < mapH; r++) {
                    if (r >= column.length) continue;
                    int id = column[r];
                    if (id < 0) continue;
                    boolean blocked;
                    if (layer.collision != null) {
                        blocked = c < layer.collision.length && layer.collision[c] != null
                            && r < layer.collision[c].length && layer.collision[c][r];
                    } else {
                        blocked = layer.hasCollision;
                    }
                    if (blocked && !mask[c][r]) {
                        mask[c][r] = true;
                        any = true;
                    }
                }
            }
        }
        return any ? mask : null;
    }

    // ==========================================
    // SLICING CONFIG PREVIEW
    // ==========================================

    /**
     * Visual spritesheet preview like in the Sprite Sheet Editor: the texture
     * with the sliced frame rectangles overlaid (first frame highlighted red,
     * the rest yellow) plus cyan frame-number labels.
     */
    private JComponent buildSlicingPreview(AssetEntry entry, SpriteSheetEditorDialog.SlicingConfig cfg) {
        BufferedImage tex = loadTextureImage(cfg.texturePath);
        if (tex == null) {
            JLabel err = new JLabel("  Texture not found: " + cfg.texturePath, JLabel.CENTER);
            err.setForeground(new Color(255, 140, 80));
            return err;
        }

        List<SpriteSheetEditorDialog.FrameRect> frames = resolveSlicingFrames(cfg);

        return new ZoomPanPanel((g2, p) -> {
            int w = p.getWidth();
            int h = p.getHeight();
            drawCheckerboard(g2, w, h);

            double zoom = p.zoom;
            int imgW = tex.getWidth();
            int imgH = tex.getHeight();
            int cw = (int) (imgW * zoom);
            int ch = (int) (imgH * zoom);
            if (cw <= 0 || ch <= 0) return;
            int ox = (w - cw) / 2 + p.panX;
            int oy = (h - ch) / 2 + p.panY;

            g2.drawImage(tex, ox, oy, cw, ch, null);

            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            // Frame rectangles
            for (int i = 0; i < frames.size(); i++) {
                SpriteSheetEditorDialog.FrameRect fr = frames.get(i);
                int fx = ox + (int) (fr.x * zoom);
                int fy = oy + (int) (fr.y * zoom);
                int fw = Math.max(1, (int) (fr.width * zoom));
                int fh = Math.max(1, (int) (fr.height * zoom));
                if (i == 0) {
                    g2.setColor(new Color(255, 0, 0, 90));
                    g2.fillRect(fx, fy, fw, fh);
                    g2.setColor(Color.RED);
                    g2.setStroke(new BasicStroke(2f));
                    g2.drawRect(fx, fy, fw, fh);
                    g2.setStroke(new BasicStroke(1f));
                } else {
                    g2.setColor(new Color(255, 255, 0, 170));
                    g2.drawRect(fx, fy, fw, fh);
                }
            }

            // Frame number labels
            g2.setFont(g2.getFont().deriveFont(Font.BOLD, 10));
            g2.setColor(Color.CYAN);
            for (int i = 0; i < frames.size(); i++) {
                SpriteSheetEditorDialog.FrameRect fr = frames.get(i);
                int fx = ox + (int) (fr.x * zoom);
                int fy = oy + (int) (fr.y * zoom);
                g2.drawString(String.valueOf(i), fx + 2, fy + 12);
            }

            // Texture border
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(1f));
            g2.drawRect(ox - 1, oy - 1, cw + 2, ch + 2);

            // Info overlay
            g2.setFont(g2.getFont().deriveFont(Font.BOLD, 11));
            g2.setColor(Color.CYAN);
            String info = String.format("%dx%d px | %d frames | Grid %dx%d | Zoom: %.0f%%",
                imgW, imgH, frames.size(), cfg.columns, cfg.rows, zoom * 100);
            g2.drawString(info, 6, 14);

            g2.setColor(Color.WHITE);
            g2.setFont(g2.getFont().deriveFont(Font.PLAIN, 11));
            String name = entry.name + "  (" + cfg.texturePath + ")";
            int nw = g2.getFontMetrics().stringWidth(name);
            g2.drawString(name, Math.max(4, (w - nw) / 2), h - 6);
        });
    }

    /**
     * Returns the frame list from the config, or recomputes it from the grid
     * settings when the config has no explicit {@code frames} array.
     */
    private static List<SpriteSheetEditorDialog.FrameRect> resolveSlicingFrames(
            SpriteSheetEditorDialog.SlicingConfig cfg) {
        if (cfg.frames != null && !cfg.frames.isEmpty()) {
            return cfg.frames;
        }
        List<SpriteSheetEditorDialog.FrameRect> frames = new ArrayList<>();
        int cols = Math.max(1, cfg.columns);
        int rows = Math.max(1, cfg.rows);
        int fw = Math.max(1, cfg.frameWidth);
        int fh = Math.max(1, cfg.frameHeight);
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                frames.add(new SpriteSheetEditorDialog.FrameRect(
                    cfg.offsetX + col * (fw + cfg.spacingX),
                    cfg.offsetY + row * (fh + cfg.spacingY),
                    fw, fh));
            }
        }
        return frames;
    }

    // ==========================================
    // IMAGE LOADING HELPERS
    // ==========================================

    /**
     * Loads a spritesheet by its relative texture path (the format used by
     * slicing configs): tries TextureManager, then the textures dir, then the
     * asset database, then an absolute path.
     */
    private static BufferedImage loadTextureImage(String path) {
        if (path == null || path.isEmpty()) return null;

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

        BufferedImage img = TextureManager.getOrLoadTexture(path);
        if (img != null) return img;

        File texturesFile = new File(engine.EngineSettings.texturesDir + path);
        if (texturesFile.exists()) {
            try {
                return ImageIO.read(texturesFile);
            } catch (IOException e) {
                // fall through
            }
        }

        File viaDb = AssetDatabase.resolveFile(Category.TEXTURES, path);
        if (viaDb != null && viaDb.exists()) {
            try {
                return ImageIO.read(viaDb);
            } catch (IOException e) {
                // fall through
            }
        }

        return null;
    }

    /**
     * Loads a tileset image (tries TextureManager, textures dir, tilemaps dir,
     * and absolute paths) — mirrors TilemapEditorDialog's resolution order.
     */
    private static BufferedImage loadImage(String path) {
        if (path == null || path.isEmpty()) return null;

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

        BufferedImage img = TextureManager.getOrLoadTexture(path);
        if (img != null) return img;

        File texturesFile = new File(engine.EngineSettings.texturesDir + path);
        if (texturesFile.exists()) {
            try {
                return ImageIO.read(texturesFile);
            } catch (IOException e) {
                // fall through
            }
        }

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
    // ACTIONS
    // ==========================================

    private void reloadList(Category cat, DefaultListModel<String> model) {
        model.clear();
        for (AssetEntry e : AssetDatabase.getEntries(cat)) {
            model.addElement(e.relativePath);
        }
    }

    private void importAsset(Category cat, DefaultListModel<String> model, JList<String> list) {
        JFileChooser chooser = new JFileChooser(new File("."));
        chooser.setDialogTitle("Import into " + cat.getDisplayName());
        chooser.setFileFilter(buildFilter(cat));

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File source = chooser.getSelectedFile();
            String newPath = AssetDatabase.importFile(cat, source);
            if (newPath != null) {
                ConsolePanel.writeLine("AssetManager: Imported '" + source.getName() + "' → " + cat.getBaseDir());
                reloadList(cat, model);
                list.setSelectedValue(newPath, true);
            } else {
                JOptionPane.showMessageDialog(this,
                    "Failed to import file into " + cat.getBaseDir(),
                    "Import Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void removeAsset(Category cat, DefaultListModel<String> model, JList<String> list) {
        String selected = list.getSelectedValue();
        if (selected == null) {
            JOptionPane.showMessageDialog(this, "Select an asset to remove.", "No Selection", JOptionPane.WARNING_MESSAGE);
            return;
        }
        AssetEntry entry = AssetDatabase.find(cat, selected);
        if (entry == null) {
            JOptionPane.showMessageDialog(this, "Asset not found.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
            "Remove '" + entry.name + "' from disk?\nThis cannot be undone.",
            "Confirm Remove", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm == JOptionPane.YES_OPTION) {
            if (AssetDatabase.removeEntry(entry)) {
                ConsolePanel.writeLine("AssetManager: Removed '" + entry.name + "' from " + cat.getBaseDir());
                reloadList(cat, model);
            } else {
                JOptionPane.showMessageDialog(this, "Failed to remove the file.", "Remove Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void revealFolder(Category cat) {
        try {
            File dir = new File(cat.getBaseDir());
            if (!dir.exists()) dir.mkdirs();
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop.getDesktop().open(dir);
            } else {
                JOptionPane.showMessageDialog(this,
                    "Desktop integration not supported — folder: " + dir.getAbsolutePath(),
                    "Reveal", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Failed to open folder: " + ex.getMessage(),
                "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void refreshAll() {
        AssetDatabase.forceRefresh();
        // Rebuild all tabs (simple and safe)
        tabs.removeAll();
        for (Category cat : Category.values()) {
            tabs.addTab(cat.getDisplayName(), buildCategoryPanel(cat));
        }
        ConsolePanel.writeLine("AssetManager: Refreshed (" + AssetDatabase.getTotalAssetCount() + " assets)");
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private FileNameExtensionFilter buildFilter(Category cat) {
        String[] exts = cat.getExtensions();
        StringBuilder desc = new StringBuilder("Supported files (");
        for (int i = 0; i < exts.length; i++) {
            if (i > 0) desc.append(", ");
            desc.append("*.").append(exts[i]);
        }
        desc.append(")");
        return new FileNameExtensionFilter(desc.toString(), exts);
    }

    private JFrame getOwnerFrame() {
        Component c = getOwner();
        if (c instanceof JFrame f) return f;
        return null;
    }

    private void applyDarkTheme() {
        Color bg = new Color(45, 45, 50);
        setBackground(bg);
        for (Component c : getContentPane().getComponents()) {
            setDarkTheme(c, bg, Color.WHITE);
        }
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
    // STATIC LAUNCHER
    // ==========================================

    /** Opens the asset manager dialog. */
    public static void open(JFrame owner) {
        AssetManagerDialog dialog = new AssetManagerDialog(owner);
        dialog.setVisible(true);
    }
}