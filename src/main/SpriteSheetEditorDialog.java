package main;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import engine.GameObject;
import engine.TextureManager;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * A visual sprite sheet editor that allows users to load a spritesheet,
 * define a slicing grid, preview individual frames, and export the
 * configuration for use with {@link components.SpriteComponent} and
 * {@link components.AnimationComponent}.
 * <p>
 * Accessible from Tools &rarr; Sprite Sheet Editor in the main menu.
 * </p>
 */
@SuppressWarnings("this-escape")
public class SpriteSheetEditorDialog extends JDialog {
    private static final long serialVersionUID = 1L;

    // ==========================================
    // CONSTANTS
    // ==========================================
    private static final int PREVIEW_WIDTH = 500;
    private static final int PREVIEW_HEIGHT = 400;
    // ==========================================
    // STATE
    // ==========================================
    private String texturePath = "";
    private transient BufferedImage textureImage = null;

    // Grid settings
    private int columns = 4;
    private int rows = 4;
    private int frameWidth = 32;
    private int frameHeight = 32;
    private int offsetX = 0;
    private int offsetY = 0;
    private int spacingX = 0;
    private int spacingY = 0;

    // Computed frame coordinates
    private final transient List<FrameRect> frames = new ArrayList<>();
    private int selectedFrameIndex = 0;
    private final transient java.util.Set<Integer> multiSelectedIndices = new java.util.LinkedHashSet<>();

    // ==========================================
    // UI COMPONENTS
    // ==========================================
    private JTextField texturePathField;
    private JPanel spritesheetPreviewPanel;
    private JPanel framePreviewPanel;
    private JLabel frameCounterLabel;
    private JSlider frameSlider;

    // Grid setting fields
    private JTextField columnsField;
    private JTextField rowsField;
    private JTextField frameWidthField;
    private JTextField frameHeightField;
    private JTextField offsetXField;
    private JTextField offsetYField;
    private JTextField spacingXField;
    private JTextField spacingYField;

    // Buttons
    private JButton loadButton;
    private JButton browseButton;
    private JButton saveSlicingButton;
    private JButton applyButton;
    private JButton prevFrameButton;
    private JButton nextFrameButton;

    /**
     * Constructs the sprite sheet editor dialog, owned by the main window.
     *
     * @param owner the main application frame
     */
    public SpriteSheetEditorDialog(JFrame owner) {
        super(owner, "Sprite Sheet Editor", false);
        setSize(SettingsManager.getScaledSize(800), SettingsManager.getScaledSize(600));
        setLocationRelativeTo(owner);
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        ((JPanel) getContentPane()).setBorder(new EmptyBorder(8, 8, 8, 8));

        initUI();
        initListeners();
        updateFrameList();
        refreshPreviews();
    }

    // ==========================================
    // UI SETUP
    // ==========================================

    private void initUI() {
        // ---- TOP: Texture path + Load ----
        JPanel topPanel = new JPanel(new BorderLayout(6, 0));
        topPanel.setBorder(new EmptyBorder(0, 0, 6, 0));

        JLabel pathLabel = new JLabel("Texture Path (relative to textures dir):");
        pathLabel.setForeground(Color.WHITE);
        topPanel.add(pathLabel, BorderLayout.NORTH);

        JPanel pathRow = new JPanel(new BorderLayout(6, 0));
        pathRow.setOpaque(false);

        texturePathField = new JTextField();
        texturePathField.setToolTipText("e.g. player_sheet.png");
        pathRow.add(texturePathField, BorderLayout.CENTER);

        browseButton = new JButton("Browse...");
        pathRow.add(browseButton, BorderLayout.WEST);

        loadButton = new JButton("Load");
        pathRow.add(loadButton, BorderLayout.EAST);

        topPanel.add(pathRow, BorderLayout.CENTER);
        add(topPanel, BorderLayout.NORTH);

        // ---- CENTER: Split pane (preview left, frame preview right) ----
        JSplitPane centerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        centerSplit.setResizeWeight(0.65);
        centerSplit.setBorder(null);

        // Left: Spritesheet preview with grid
        JPanel previewWrapper = new JPanel(new BorderLayout());
        previewWrapper.setBorder(BorderFactory.createTitledBorder(
                new LineBorder(Color.GRAY), "Spritesheet Preview", 0, 0, null, Color.WHITE));

        spritesheetPreviewPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                drawSpritesheetPreview(g);
            }
        };
        spritesheetPreviewPanel.setPreferredSize(new Dimension(
                SettingsManager.getScaledSize(PREVIEW_WIDTH),
                SettingsManager.getScaledSize(PREVIEW_HEIGHT)));
        spritesheetPreviewPanel.setBackground(new Color(30, 30, 30));
        spritesheetPreviewPanel.setDoubleBuffered(true);

        JScrollPane previewScroll = new JScrollPane(spritesheetPreviewPanel);
        previewScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        previewScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        previewWrapper.add(previewScroll, BorderLayout.CENTER);
        centerSplit.setLeftComponent(previewWrapper);

        // Right: Frame preview + grid settings
        JPanel rightPanel = new JPanel(new BorderLayout(4, 4));
        rightPanel.setOpaque(false);

        // Frame preview
        JPanel framePreviewWrapper = new JPanel(new BorderLayout());
        framePreviewWrapper.setBorder(BorderFactory.createTitledBorder(
                new LineBorder(Color.GRAY), "Frame Preview", 0, 0, null, Color.WHITE));

        framePreviewPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                drawFramePreview(g);
            }
        };
        framePreviewPanel.setPreferredSize(new Dimension(
                SettingsManager.getScaledSize(150),
                SettingsManager.getScaledSize(150)));
        framePreviewPanel.setBackground(new Color(20, 20, 20));
        framePreviewPanel.setDoubleBuffered(true);
        framePreviewWrapper.add(framePreviewPanel, BorderLayout.CENTER);

        // Frame navigation
        JPanel frameNav = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 2));
        frameNav.setOpaque(false);
        prevFrameButton = new JButton("\u25C0");
        prevFrameButton.setToolTipText("Previous frame");
        nextFrameButton = new JButton("\u25B6");
        nextFrameButton.setToolTipText("Next frame");
        frameCounterLabel = new JLabel("0 / 0");
        frameCounterLabel.setForeground(Color.WHITE);

        frameSlider = new JSlider(0, 0, 0);
        frameSlider.setOrientation(JSlider.HORIZONTAL);

        frameNav.add(prevFrameButton);
        frameNav.add(frameCounterLabel);
        frameNav.add(nextFrameButton);
        framePreviewWrapper.add(frameNav, BorderLayout.SOUTH);

        rightPanel.add(framePreviewWrapper, BorderLayout.CENTER);

        // Grid settings
        JPanel gridSettingsWrapper = new JPanel(new BorderLayout());
        gridSettingsWrapper.setBorder(BorderFactory.createTitledBorder(
                new LineBorder(Color.GRAY), "Grid Settings", 0, 0, null, Color.WHITE));

        JPanel gridSettings = new JPanel(new GridLayout(8, 2, 4, 4));
        gridSettings.setOpaque(false);

        columnsField = addGridField(gridSettings, "Columns:", String.valueOf(columns));
        rowsField = addGridField(gridSettings, "Rows:", String.valueOf(rows));
        frameWidthField = addGridField(gridSettings, "Frame Width:", String.valueOf(frameWidth));
        frameHeightField = addGridField(gridSettings, "Frame Height:", String.valueOf(frameHeight));
        offsetXField = addGridField(gridSettings, "Offset X:", String.valueOf(offsetX));
        offsetYField = addGridField(gridSettings, "Offset Y:", String.valueOf(offsetY));
        spacingXField = addGridField(gridSettings, "Spacing X:", String.valueOf(spacingX));
        spacingYField = addGridField(gridSettings, "Spacing Y:", String.valueOf(spacingY));

        gridSettingsWrapper.add(gridSettings, BorderLayout.NORTH);

        // Auto-detect and apply buttons for grid settings
        JPanel gridButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        gridButtons.setOpaque(false);
        JButton autoDetectBtn = new JButton("Auto-Detect");
        autoDetectBtn.setToolTipText("Divide texture dimensions by columns/rows to fill frame size");
        autoDetectBtn.addActionListener(e -> autoDetectFrameSize());
        gridButtons.add(autoDetectBtn);

        JButton resetDefaultsBtn = new JButton("Reset to Defaults");
        resetDefaultsBtn.setToolTipText("Reset all grid settings to defaults (4x4 grid, 32x32 frames, no offset/spacing)");
        resetDefaultsBtn.addActionListener(e -> resetGridDefaults());
        gridButtons.add(resetDefaultsBtn);

        gridSettingsWrapper.add(gridButtons, BorderLayout.SOUTH);

        rightPanel.add(gridSettingsWrapper, BorderLayout.SOUTH);

        centerSplit.setRightComponent(rightPanel);
        add(centerSplit, BorderLayout.CENTER);

        // ---- BOTTOM: Action buttons ----
        JPanel bottomPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        bottomPanel.setOpaque(false);

        frameSlider.addChangeListener(e -> {
            if (!frameSlider.getValueIsAdjusting()) {
                selectedFrameIndex = frameSlider.getValue();
                updateFrameNav();
                spritesheetPreviewPanel.repaint();
                framePreviewPanel.repaint();
            }
        });

        saveSlicingButton = new JButton("Save Slicing Config...");
        saveSlicingButton.setToolTipText("Save the slicing configuration as a JSON file");

        applyButton = new JButton("Apply to SpriteComponent");
        applyButton.setToolTipText("Apply current frame's source rect to the selected object's SpriteComponent");

        JButton createClipButton = new JButton("Create Clip");
        createClipButton.setToolTipText("Create an animation clip from selected frames (Ctrl+click to select multiple)");
        createClipButton.addActionListener(e -> createAnimationClip());

        bottomPanel.add(frameSlider);
        bottomPanel.add(saveSlicingButton);
        bottomPanel.add(createClipButton);
        bottomPanel.add(applyButton);

        JButton closeButton = new JButton("Close");
        closeButton.addActionListener(e -> dispose());
        bottomPanel.add(closeButton);

        add(bottomPanel, BorderLayout.SOUTH);

        // ---- Theme: dark ----
        Color bg = new Color(45, 45, 50);
        Color fg = Color.WHITE;
        setBackground(bg);
        for (Component c : getContentPane().getComponents()) {
            setDarkTheme(c, bg, fg);
        }
    }

    /**
     * Adds a labeled text field row to a grid panel and returns the field.
     */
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
     * Recursively applies dark theme colors to a component tree.
     */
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
        browseButton.addActionListener(e -> browseTexture());
        loadButton.addActionListener(e -> loadTexture());
        prevFrameButton.addActionListener(e -> {
            if (selectedFrameIndex > 0) {
                selectedFrameIndex--;
                updateFrameNav();
                refreshPreviews();
            }
        });
        nextFrameButton.addActionListener(e -> {
            if (selectedFrameIndex < frames.size() - 1) {
                selectedFrameIndex++;
                updateFrameNav();
                refreshPreviews();
            }
        });
        saveSlicingButton.addActionListener(e -> saveSlicingConfig());
        applyButton.addActionListener(e -> applyToSpriteComponent());

        // Register auto-apply on all grid setting fields
        registerGridSubmitBehavior(columnsField);
        registerGridSubmitBehavior(rowsField);
        registerGridSubmitBehavior(frameWidthField);
        registerGridSubmitBehavior(frameHeightField);
        registerGridSubmitBehavior(offsetXField);
        registerGridSubmitBehavior(offsetYField);
        registerGridSubmitBehavior(spacingXField);
        registerGridSubmitBehavior(spacingYField);

        // Add mouse click listener to the spritesheet preview for frame selection
        spritesheetPreviewPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                handlePreviewClick(e);
            }
        });
    }

    /**
     * Registers ActionListener and FocusListener on a grid text field so that
     * changing the value automatically updates the frame list and preview.
     */
    private void registerGridSubmitBehavior(JTextField field) {
        java.awt.event.ActionListener action = e -> applyGridAndRefresh();
        field.addActionListener(action);
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent evt) {
                applyGridAndRefresh();
            }
        });
    }

    /**
     * Reads grid settings, updates the frame list, and refreshes both previews.
     */
    private void applyGridAndRefresh() {
        readGridSettings();
        updateFrameList();
        refreshPreviews();
    }

    /**
     * Resets all grid settings to their default values and refreshes the preview.
     */
    private void resetGridDefaults() {
        columns = 4;
        rows = 4;
        frameWidth = 32;
        frameHeight = 32;
        offsetX = 0;
        offsetY = 0;
        spacingX = 0;
        spacingY = 0;

        columnsField.setText(String.valueOf(columns));
        rowsField.setText(String.valueOf(rows));
        frameWidthField.setText(String.valueOf(frameWidth));
        frameHeightField.setText(String.valueOf(frameHeight));
        offsetXField.setText(String.valueOf(offsetX));
        offsetYField.setText(String.valueOf(offsetY));
        spacingXField.setText(String.valueOf(spacingX));
        spacingYField.setText(String.valueOf(spacingY));

        updateFrameList();
        refreshPreviews();
        ConsolePanel.writeLine("SpriteSheetEditor: Reset grid to defaults.");
    }

    /**
     * Converts a click on the spritesheet preview panel into a frame index
     * by reversing the draw transform, then sets the selection.
     * Hold Ctrl (or Cmd) to multi-select frames — each Ctrl+click toggles
     * the frame in/out of the multi-selection set.
     */
    private void handlePreviewClick(MouseEvent e) {
        if (textureImage == null || frames.isEmpty()) return;

        int clickX = e.getX();
        int clickY = e.getY();

        int w = spritesheetPreviewPanel.getWidth();
        int h = spritesheetPreviewPanel.getHeight();

        int imgW = textureImage.getWidth();
        int imgH = textureImage.getHeight();
        float scale = Math.min((float) w / imgW, (float) h / imgH);
        if (scale > 1.0f) scale = 1.0f;

        int drawW = (int) (imgW * scale);
        int drawH = (int) (imgH * scale);
        int drawX = (w - drawW) / 2;
        int drawY = (h - drawH) / 2;

        // Reverse the click coordinates into texture-space
        float texX = (clickX - drawX) / scale;
        float texY = (clickY - drawY) / scale;

        // Check the actual event for Ctrl (or Cmd on Mac)
        boolean ctrlDown = e.isControlDown() || e.isMetaDown();

        // Find which frame contains this texture-space point
        for (int i = 0; i < frames.size(); i++) {
            FrameRect fr = frames.get(i);
            if (texX >= fr.x && texX <= fr.x + fr.width &&
                texY >= fr.y && texY <= fr.y + fr.height) {
                if (ctrlDown) {
                    // Toggle multi-selection for this frame
                    if (multiSelectedIndices.contains(i)) {
                        multiSelectedIndices.remove(i);
                    } else {
                        multiSelectedIndices.add(i);
                    }
                    // Ensure the primary selection follows the last clicked frame
                    selectedFrameIndex = i;
                } else {
                    // Normal click: clear multi-selection, select single frame
                    multiSelectedIndices.clear();
                    selectedFrameIndex = i;
                }
                updateFrameNav();
                refreshPreviews();
                return;
            }
        }
    }

    // ==========================================
    // TEXTURE LOADING
    // ==========================================

    private void browseTexture() {
        JFileChooser chooser = new JFileChooser(engine.EngineSettings.texturesDir);
        chooser.setDialogTitle("Select Sprite Sheet");
        chooser.setFileFilter(new FileNameExtensionFilter(
                "Image Files (PNG, JPG)", "png", "jpg", "jpeg"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            String absTexturesPath = new File(engine.EngineSettings.texturesDir).getAbsolutePath();
            String absFilePath = selected.getAbsolutePath();
            String relativePath;
            if (absFilePath.startsWith(absTexturesPath)) {
                relativePath = absFilePath.substring(absTexturesPath.length());
                if (relativePath.startsWith("/") || relativePath.startsWith("\\")) {
                    relativePath = relativePath.substring(1);
                }
            } else {
                relativePath = selected.getName();
            }
            texturePathField.setText(relativePath);
        }
    }

    private void loadTexture() {
        String path = texturePathField.getText().trim();
        if (path.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter a texture path or browse for one.",
                    "No Path", JOptionPane.WARNING_MESSAGE);
            return;
        }

        // Try TextureManager first
        BufferedImage img = TextureManager.getOrLoadTexture(path);
        if (img != null) {
            textureImage = img;
            texturePath = path;
            ConsolePanel.writeLine("SpriteSheetEditor: Loaded texture: " + path);
        } else {
            // Fallback: try direct file path
            String fullPath = engine.EngineSettings.texturesDir + path;
            File file = new File(fullPath);
            if (file.exists()) {
                try {
                    img = ImageIO.read(file);
                    if (img != null) {
                        textureImage = img;
                        texturePath = path;
                        ConsolePanel.writeLine("SpriteSheetEditor: Loaded texture (direct): " + fullPath);
                    }
                } catch (IOException ex) {
                    // fall through
                }
            }
        }

        if (textureImage == null) {
            JOptionPane.showMessageDialog(this, "Failed to load texture: " + path,
                    "Load Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // Auto-detect grid from texture dimensions if not set
        autoDetectFromTexture();

        // Update the frame list and refresh
        updateFrameList();
        refreshPreviews();

        // Also try to auto-load a sidecar JSON config from the slicing configs directory
        tryLoadSidecarConfig(path);
    }

    /**
     * If the texture dimensions are known and columns/rows have been set,
     * auto-calculate frame width and height.
     */
    private void autoDetectFromTexture() {
        if (textureImage == null) return;

        int texW = textureImage.getWidth();
        int texH = textureImage.getHeight();

        // Only auto-detect if frame width/height are at default values (32)
        // or if the texture is smaller than the current frame size
        if (frameWidth <= 0 || frameHeight <= 0 ||
                texW < frameWidth * columns || texH < frameHeight * rows) {

            if (columns > 0 && rows > 0) {
                int usableW = texW - offsetX;
                int usableH = texH - offsetY;
                int totalSpacingX = (columns - 1) * spacingX;
                int totalSpacingY = (rows - 1) * spacingY;
                int autoW = (usableW - totalSpacingX) / columns;
                int autoH = (usableH - totalSpacingY) / rows;

                if (autoW > 0 && autoH > 0) {
                    frameWidth = autoW;
                    frameHeight = autoH;
                    frameWidthField.setText(String.valueOf(frameWidth));
                    frameHeightField.setText(String.valueOf(frameHeight));
                    ConsolePanel.writeLine("SpriteSheetEditor: Auto-detected frame size: " + frameWidth + "x" + frameHeight);
                }
            }
        }
    }

    /**
     * Reads grid settings from the text fields into the member variables.
     */
    private void readGridSettings() {
        try {
            columns = Math.max(1, Integer.parseInt(columnsField.getText().trim()));
            rows = Math.max(1, Integer.parseInt(rowsField.getText().trim()));
            frameWidth = Math.max(1, Integer.parseInt(frameWidthField.getText().trim()));
            frameHeight = Math.max(1, Integer.parseInt(frameHeightField.getText().trim()));
            offsetX = Math.max(0, Integer.parseInt(offsetXField.getText().trim()));
            offsetY = Math.max(0, Integer.parseInt(offsetYField.getText().trim()));
            spacingX = Math.max(0, Integer.parseInt(spacingXField.getText().trim()));
            spacingY = Math.max(0, Integer.parseInt(spacingYField.getText().trim()));
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "All grid fields must be valid integers.",
                    "Invalid Input", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Divides texture dimensions by columns/rows to calculate frame size.
     */
    private void autoDetectFrameSize() {
        if (textureImage == null) {
            JOptionPane.showMessageDialog(this, "Load a texture first.", "No Texture", JOptionPane.WARNING_MESSAGE);
            return;
        }
        readGridSettings();
        autoDetectFromTexture();
        updateFrameList();
        refreshPreviews();
    }

    // ==========================================
    // FRAME LIST MANAGEMENT
    // ==========================================

    /**
     * Computes the list of frame rectangles based on current grid settings.
     */
    private void updateFrameList() {
        frames.clear();
        readGridSettings();

        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < columns; col++) {
                int x = offsetX + col * (frameWidth + spacingX);
                int y = offsetY + row * (frameHeight + spacingY);
                frames.add(new FrameRect(x, y, frameWidth, frameHeight));
            }
        }

        // Clamp selected frame index
        if (selectedFrameIndex >= frames.size()) {
            selectedFrameIndex = Math.max(0, frames.size() - 1);
        }
        if (frames.isEmpty()) {
            selectedFrameIndex = 0;
        }

        // Update navigation UI
        updateFrameNav();
        frameSlider.setMaximum(Math.max(0, frames.size() - 1));
        frameSlider.setValue(selectedFrameIndex);
    }

    private void updateFrameNav() {
        int total = frames.size();
        frameCounterLabel.setText((selectedFrameIndex + 1) + " / " + total);
        prevFrameButton.setEnabled(selectedFrameIndex > 0);
        nextFrameButton.setEnabled(selectedFrameIndex < total - 1);

        if (total > 0) {
            frameSlider.setValue(selectedFrameIndex);
        }
    }

    // ==========================================
    // RENDERING
    // ==========================================

    private void refreshPreviews() {
        spritesheetPreviewPanel.repaint();
        framePreviewPanel.repaint();
    }

    /**
     * Draws the full spritesheet with grid overlay and highlighted selected frame.
     */
    private void drawSpritesheetPreview(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = spritesheetPreviewPanel.getWidth();
        int h = spritesheetPreviewPanel.getHeight();

        // Background
        g2.setColor(new Color(30, 30, 30));
        g2.fillRect(0, 0, w, h);

        if (textureImage == null) {
            g2.setColor(Color.GRAY);
            g2.drawString("No texture loaded. Browse and click Load.", 20, h / 2);
            g2.dispose();
            return;
        }

        // Calculate scale to fit the panel
        int imgW = textureImage.getWidth();
        int imgH = textureImage.getHeight();
        float scale = Math.min((float) w / imgW, (float) h / imgH);
        if (scale > 1.0f) scale = 1.0f; // Don't upscale

        int drawW = (int) (imgW * scale);
        int drawH = (int) (imgH * scale);
        int drawX = (w - drawW) / 2;
        int drawY = (h - drawH) / 2;

        // Draw the texture
        g2.drawImage(textureImage, drawX, drawY, drawW, drawH, null);

        // Draw grid overlay
        g2.setStroke(new BasicStroke(1.0f));
        g2.setColor(new Color(255, 255, 0, 120));

        for (int i = 0; i < frames.size(); i++) {
            FrameRect fr = frames.get(i);
            float fx = drawX + fr.x * scale;
            float fy = drawY + fr.y * scale;
            float fw = fr.width * scale;
            float fh = fr.height * scale;

            // Multi-selected frames (Ctrl+click) — blue highlight
            if (multiSelectedIndices.contains(i)) {
                g2.setColor(new Color(0, 100, 255, 100));
                g2.fillRect((int) fx, (int) fy, (int) fw, (int) fh);
                g2.setColor(Color.BLUE);
                g2.setStroke(new BasicStroke(2.0f));
                g2.drawRect((int) fx, (int) fy, (int) fw, (int) fh);
                g2.setStroke(new BasicStroke(1.0f));
                g2.setColor(new Color(255, 255, 0, 120));
            }

            // Primary (red) selected frame — drawn on top
            if (i == selectedFrameIndex) {
                g2.setColor(new Color(255, 0, 0, 100));
                g2.fillRect((int) fx, (int) fy, (int) fw, (int) fh);
                g2.setColor(Color.RED);
                g2.setStroke(new BasicStroke(2.0f));
                g2.drawRect((int) fx, (int) fy, (int) fw, (int) fh);
                g2.setStroke(new BasicStroke(1.0f));
                g2.setColor(new Color(255, 255, 0, 120));
            }

            // If neither multi nor primary — just draw the yellow outline
            if (!multiSelectedIndices.contains(i) && i != selectedFrameIndex) {
                g2.drawRect((int) fx, (int) fy, (int) fw, (int) fh);
            }
        }

        // Frame number labels
        g2.setFont(g2.getFont().deriveFont(Font.BOLD, 10));
        g2.setColor(Color.CYAN);
        for (int i = 0; i < frames.size(); i++) {
            FrameRect fr = frames.get(i);
            float fx = drawX + fr.x * scale;
            float fy = drawY + fr.y * scale;
            g2.drawString(String.valueOf(i), (int) fx + 2, (int) fy + 12);
        }

        g2.dispose();
    }

    /**
     * Draws the selected frame at a zoomed-in view.
     */
    private void drawFramePreview(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = framePreviewPanel.getWidth();
        int h = framePreviewPanel.getHeight();

        // Checkerboard background for transparency
        int tileSize = 8;
        for (int ty = 0; ty < h; ty += tileSize) {
            for (int tx = 0; tx < w; tx += tileSize) {
                boolean isLight = ((tx / tileSize) + (ty / tileSize)) % 2 == 0;
                g2.setColor(isLight ? new Color(60, 60, 60) : new Color(40, 40, 40));
                g2.fillRect(tx, ty, tileSize, tileSize);
            }
        }

        if (textureImage == null || frames.isEmpty() || selectedFrameIndex >= frames.size()) {
            g2.setColor(Color.GRAY);
            g2.drawString("No frame selected", 20, h / 2);
            g2.dispose();
            return;
        }

        FrameRect fr = frames.get(selectedFrameIndex);

        int srcX = Math.max(0, fr.x);
        int srcY = Math.max(0, fr.y);
        int srcW = Math.min(fr.width, textureImage.getWidth() - srcX);
        int srcH = Math.min(fr.height, textureImage.getHeight() - srcY);

        if (srcW <= 0 || srcH <= 0) {
            g2.setColor(Color.GRAY);
            g2.drawString("Frame out of bounds", 20, h / 2);
            g2.dispose();
            return;
        }

        // Calculate zoom to fit in the preview panel
        int maxZoomW = w - 8;
        int maxZoomH = h - 8;
        float zoom = Math.min((float) maxZoomW / srcW, (float) maxZoomH / srcH);
        int drawW = (int) (srcW * zoom);
        int drawH = (int) (srcH * zoom);
        int drawX = (w - drawW) / 2;
        int drawY = (h - drawH) / 2;

        // Draw border
        g2.setColor(Color.WHITE);
        g2.drawRect(drawX - 1, drawY - 1, drawW + 2, drawH + 2);

        // Draw the frame
        g2.drawImage(textureImage, drawX, drawY, drawX + drawW, drawY + drawH,
                srcX, srcY, srcX + srcW, srcY + srcH, null);

        // Info overlay
        g2.setFont(g2.getFont().deriveFont(Font.BOLD, 11));
        g2.setColor(Color.CYAN);
        String info = String.format("Frame %d: (%d, %d) %dx%d",
                selectedFrameIndex, srcX, srcY, srcW, srcH);
        g2.drawString(info, 6, 14);

        g2.dispose();
    }

    // ==========================================
    // SAVE / LOAD SLICING CONFIG
    // ==========================================

    /**
     * Structure for serializing/deserializing slicing configuration.
     */
    public static class SlicingConfig {
        public String texturePath;
        public int columns;
        public int rows;
        public int frameWidth;
        public int frameHeight;
        public int offsetX;
        public int offsetY;
        public int spacingX;
        public int spacingY;
        public List<FrameRect> frames;

        public SlicingConfig() {}
    }

    private void saveSlicingConfig() {
        if (textureImage == null) {
            JOptionPane.showMessageDialog(this, "Load a texture first.", "No Texture", JOptionPane.WARNING_MESSAGE);
            return;
        }

        readGridSettings();
        updateFrameList();

        SlicingConfig config = new SlicingConfig();
        config.texturePath = texturePath;
        config.columns = columns;
        config.rows = rows;
        config.frameWidth = frameWidth;
        config.frameHeight = frameHeight;
        config.offsetX = offsetX;
        config.offsetY = offsetY;
        config.spacingX = spacingX;
        config.spacingY = spacingY;
        config.frames = new ArrayList<>(frames);

        // Ensure the config directory exists
        new File(engine.EngineSettings.slicingConfigsDir).mkdirs();

        // Default filename: texture name without extension + "_slicing.json" in configs dir
        String defaultName = texturePath;
        if (defaultName.contains(".")) {
            defaultName = defaultName.substring(0, defaultName.lastIndexOf('.'));
        }
        defaultName += "_slicing.json";

        JFileChooser chooser = new JFileChooser(engine.EngineSettings.slicingConfigsDir);
        chooser.setDialogTitle("Save Slicing Configuration");
        chooser.setSelectedFile(new File(defaultName));
        chooser.setFileFilter(new FileNameExtensionFilter("JSON Files (*.json)", "json"));

        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File file = chooser.getSelectedFile();
            String path = file.getAbsolutePath();
            if (!path.endsWith(".json")) {
                path += ".json";
                file = new File(path);
            }

            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            try (FileWriter writer = new FileWriter(file)) {
                gson.toJson(config, writer);
                JOptionPane.showMessageDialog(this,
                        "Slicing configuration saved to:\n" + file.getName(),
                        "Saved", JOptionPane.INFORMATION_MESSAGE);
                ConsolePanel.writeLine("SpriteSheetEditor: Saved slicing config: " + path);
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this,
                        "Failed to write file: " + ex.getMessage(),
                        "Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    /**
     * Tries to load a sidecar JSON config file from the slicing configs directory.
     * Looks in {@link SettingsManager#slicingConfigsDir} for {textureName}_slicing.json.
     */
    private void tryLoadSidecarConfig(String texPath) {
        if (texPath == null || texPath.isEmpty()) return;

        String baseName = texPath;
        if (baseName.contains(".")) {
            baseName = baseName.substring(0, baseName.lastIndexOf('.'));
        }
        // Ensure the config directory exists
        new File(engine.EngineSettings.slicingConfigsDir).mkdirs();

        String configPath = engine.EngineSettings.slicingConfigsDir + baseName + "_slicing.json";
        File configFile = new File(configPath);

        if (!configFile.exists()) return;

        try (FileReader reader = new FileReader(configFile)) {
            Gson gson = new Gson();
            SlicingConfig config = gson.fromJson(reader, SlicingConfig.class);
            if (config != null) {
                columns = config.columns;
                rows = config.rows;
                frameWidth = config.frameWidth;
                frameHeight = config.frameHeight;
                offsetX = config.offsetX;
                offsetY = config.offsetY;
                spacingX = config.spacingX;
                spacingY = config.spacingY;

                // Update field text
                columnsField.setText(String.valueOf(columns));
                rowsField.setText(String.valueOf(rows));
                frameWidthField.setText(String.valueOf(frameWidth));
                frameHeightField.setText(String.valueOf(frameHeight));
                offsetXField.setText(String.valueOf(offsetX));
                offsetYField.setText(String.valueOf(offsetY));
                spacingXField.setText(String.valueOf(spacingX));
                spacingYField.setText(String.valueOf(spacingY));

                ConsolePanel.writeLine("SpriteSheetEditor: Loaded sidecar config: " + configPath);
                updateFrameList();
                refreshPreviews();
            }
        } catch (IOException e) {
            // Silently ignore — sidecar config is optional
        }
    }

    // ==========================================
    // CREATE ANIMATION CLIP
    // ==========================================

    /**
     * Creates an AnimationClip from the currently selected frames and adds it
     * to the AnimationComponent on the selected GameObject in the scene.
     * <p>
     * If frames have been multi-selected with Ctrl+click, those are used in
     * the order they were selected. Otherwise, the single selected frame is used.
     * </p>
     */
    private void createAnimationClip() {
        if (Main.activeScene == null) {
            JOptionPane.showMessageDialog(this, "No active scene.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        GameObject selected = Main.activeScene.getSelectedObject();
        if (selected == null) {
            JOptionPane.showMessageDialog(this, "No GameObject selected in the scene.",
                    "No Selection", JOptionPane.WARNING_MESSAGE);
            return;
        }

        components.AnimationComponent animComp = selected.GetComponent(components.AnimationComponent.class);
        if (animComp == null) {
            JOptionPane.showMessageDialog(this,
                    "Selected object has no AnimationComponent.\nAdd an AnimationComponent first.",
                    "No AnimationComponent", JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (frames.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No frames available. Load a texture and configure the grid first.",
                    "No Frames", JOptionPane.WARNING_MESSAGE);
            return;
        }

        // Determine which frames to use: multi-selected or single
        java.util.List<Integer> selectedOrder = new java.util.ArrayList<>(multiSelectedIndices);
        if (selectedOrder.isEmpty()) {
            // Fall back to single selection
            selectedOrder.add(selectedFrameIndex);
        }

        // Build frame arrays
        int frameCount = selectedOrder.size();
        int[] frameX = new int[frameCount];
        int[] frameY = new int[frameCount];
        for (int i = 0; i < frameCount; i++) {
            FrameRect fr = frames.get(selectedOrder.get(i));
            frameX[i] = fr.x;
            frameY[i] = fr.y;
        }

        // Prompt: clip name
        String clipName = JOptionPane.showInputDialog(this,
                "Enter clip name (e.g. walk, attack, idle):",
                "Clip Name", JOptionPane.PLAIN_MESSAGE);
        if (clipName == null || clipName.trim().isEmpty()) return;
        clipName = clipName.trim();

        // Prompt: framerate
        String fpsStr = JOptionPane.showInputDialog(this,
                "Enter framerate (frames per second, e.g. 10):",
                "Framerate", JOptionPane.PLAIN_MESSAGE);
        if (fpsStr == null || fpsStr.trim().isEmpty()) return;
        float fps = 10f;
        try {
            fps = Float.parseFloat(fpsStr.trim());
            if (fps <= 0f) fps = 10f;
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Invalid framerate. Using 10 FPS.", "Warning", JOptionPane.WARNING_MESSAGE);
        }
        float frameDuration = 1.0f / fps;

        // Prompt: loop?
        int loopChoice = JOptionPane.showConfirmDialog(this, "Loop this animation?", "Loop", JOptionPane.YES_NO_OPTION);
        boolean loop = (loopChoice == JOptionPane.YES_OPTION);

        // Create and add the clip
        components.AnimationComponent.AnimationClip clip =
                new components.AnimationComponent.AnimationClip(
                        clipName, frameX, frameY,
                        frameWidth, frameHeight,
                        frameDuration, loop);
        animComp.addClip(clip);
        animComp.play(clipName);

        // Also set the texture path on the SpriteComponent if not already set
        components.SpriteComponent sprite = selected.GetComponent(components.SpriteComponent.class);
        if (sprite != null && (sprite.texturePath == null || sprite.texturePath.isEmpty())) {
            sprite.texturePath = texturePath;
            sprite.sourceWidth = frameWidth;
            sprite.sourceHeight = frameHeight;
        }

        if (Main.activeScene != null) Main.activeScene.markDirty();
        // Refresh the inspector so the clip appears in the dropdown
        Main.pwp.showObject(selected);

        ConsolePanel.writeLine("SpriteSheetEditor: Created clip '" + clipName + "' (" + frameCount + " frames @ " + (int)fps + " FPS, loop=" + loop + ").");
        JOptionPane.showMessageDialog(this,
                String.format("Animation clip '%s' created (%d frames @ %.0f FPS, loop=%s).\nSelect the AnimationComponent in the Inspector to control it.",
                        clipName, frameCount, fps, loop),
                "Clip Created", JOptionPane.INFORMATION_MESSAGE);
    }

    // ==========================================
    // APPLY TO SPRITECOMPONENT
    // ==========================================

    /**
     * Applies the currently selected frame's source rectangle to the
     * SpriteComponent on the currently selected GameObject in the editor.
     */
    private void applyToSpriteComponent() {
        if (Main.activeScene == null) {
            JOptionPane.showMessageDialog(this, "No active scene.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        GameObject selected = Main.activeScene.getSelectedObject();
        if (selected == null) {
            JOptionPane.showMessageDialog(this, "No GameObject selected in the scene.",
                    "No Selection", JOptionPane.WARNING_MESSAGE);
            return;
        }

        components.SpriteComponent sprite = selected.GetComponent(components.SpriteComponent.class);
        if (sprite == null) {
            JOptionPane.showMessageDialog(this,
                    "Selected object has no SpriteComponent.\nAdd a SpriteComponent first.",
                    "No SpriteComponent", JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (frames.isEmpty() || selectedFrameIndex >= frames.size()) {
            JOptionPane.showMessageDialog(this, "No frames available. Load a texture and configure the grid first.",
                    "No Frames", JOptionPane.WARNING_MESSAGE);
            return;
        }

        FrameRect fr = frames.get(selectedFrameIndex);
        sprite.texturePath = texturePath;
        sprite.sourceX = fr.x;
        sprite.sourceY = fr.y;
        sprite.sourceWidth = fr.width;
        sprite.sourceHeight = fr.height;
        sprite.width = fr.width;
        sprite.height = fr.height;

        // Mark scene as dirty
        if (Main.activeScene != null) {
            Main.activeScene.markDirty();
        }

        // Refresh the inspector
        Main.pwp.showObject(selected);
        Main.editorPanel.repaint();

        ConsolePanel.writeLine(String.format(
                "SpriteSheetEditor: Applied frame %d to '%s': source=(%d,%d) %dx%d",
                selectedFrameIndex, selected.Get_GameObjectName(),
                fr.x, fr.y, fr.width, fr.height));

        JOptionPane.showMessageDialog(this,
                String.format("Applied frame %d to '%s'.\nSource rect: (%d, %d) %dx%d",
                        selectedFrameIndex, selected.Get_GameObjectName(),
                        fr.x, fr.y, fr.width, fr.height),
                "Applied", JOptionPane.INFORMATION_MESSAGE);
    }

    // ==========================================
    // INNER CLASSES
    // ==========================================

    /**
     * Represents a single frame rectangle within a spritesheet.
     * Public fields for Gson serialization.
     */
    public static class FrameRect {
        public int x;
        public int y;
        public int width;
        public int height;

        public FrameRect() {}

        public FrameRect(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }

    // ==========================================
    // STATIC LAUNCHER
    // ==========================================

    /**
     * Opens the sprite sheet editor dialog, creating it if needed.
     *
     * @param owner the parent JFrame
     */
    public static void open(JFrame owner) {
        SpriteSheetEditorDialog dialog = new SpriteSheetEditorDialog(owner);
        dialog.setVisible(true);
    }
}