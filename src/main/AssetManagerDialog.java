package main;

import engine.AudioManager;
import engine.assets.AssetDatabase;
import engine.assets.AssetDatabase.AssetEntry;
import engine.assets.AssetDatabase.Category;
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
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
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
 *   <li><b>Textures / Tilemaps</b> — scaled image thumbnail.</li>
 *   <li><b>SFX / Music</b> — Play / Stop buttons (uses the engine AudioManager).</li>
 *   <li><b>Tilemap Configs / Slicing Configs</b> — JSON content readout.</li>
 * </ul>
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
        previewContainer.setPreferredSize(new Dimension(0, SettingsManager.getScaledSize(190)));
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
            container.add(buildTextPreview(entry), BorderLayout.CENTER);
        } else {
            JLabel hint = new JLabel("  " + entry.relativePath, JLabel.CENTER);
            hint.setForeground(Color.WHITE);
            container.add(hint, BorderLayout.CENTER);
        }

        container.revalidate();
        container.repaint();
    }

    /** Scaled image thumbnail with the file name overlaid. */
    private JComponent buildImagePreview(AssetEntry entry) {
        final BufferedImage img = readImage(entry);
        if (img == null) {
            JLabel err = new JLabel("  Unable to preview: " + entry.name, JLabel.CENTER);
            err.setForeground(new Color(255, 120, 120));
            return err;
        }

        // Preview panel with scaled image drawn centered
        return new JPanel() {
            {
                setOpaque(true);
                setBackground(new Color(40, 40, 44));
                setBorder(BorderFactory.createLineBorder(Color.GRAY));
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);

                int w = getWidth();
                int h = getHeight();

                int imgW = img.getWidth();
                int imgH = img.getHeight();
                float scale = Math.min((float) (w - 8) / imgW, (float) (h - 26) / imgH);
                if (scale > 1f) scale = 1f;

                int drawW = Math.max(1, (int) (imgW * scale));
                int drawH = Math.max(1, (int) (imgH * scale));
                int drawX = (w - drawW) / 2;
                int drawY = Math.max(4, (h - 26 - drawH) / 2 + 8);

                g2.drawImage(img, drawX, drawY, drawX + drawW, drawY + drawH, null);

                // File info line
                g2.setColor(Color.WHITE);
                g2.setFont(g2.getFont().deriveFont(Font.BOLD, 11));
                String info = entry.name + "  (" + imgW + "×" + imgH + ")";
                int textW = g2.getFontMetrics().stringWidth(info);
                g2.drawString(info, Math.max(4, (w - textW) / 2), h - 6);

                g2.dispose();
            }
        };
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

    /** JSON config text readout. */
    private JComponent buildTextPreview(AssetEntry entry) {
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