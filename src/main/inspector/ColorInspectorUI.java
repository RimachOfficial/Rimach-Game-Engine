package main.inspector;

import engine.ScriptObject;
import engine.math.ColorUtils;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.lang.reflect.Field;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JColorChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import main.Main;
import main.SettingsManager;

/**
 * Builds the color palette button and popup for the inspector panel.
 * <p>
 * Extracted from {@link main.PropertiesWindowPanel} to reduce the size of that
 * monolithic class. Handles preset swatches, "More..." JColorChooser, and
 * field update logic for both {@link java.awt.Color} and hex String fields.
 * </p>
 */
public final class ColorInspectorUI {

    private ColorInspectorUI() {}

    /**
     * Builds a button that opens a popup color palette with preset swatches.
     * Clicking a swatch fills the field and commits immediately.
     * Includes a "More..." button to open the full JColorChooser.
     *
     * @param fieldInput     the text field to update with the hex color value
     * @param field          the reflected field on the script instance
     * @param scriptInstance the script object whose field will be modified
     * @return a configured JButton
     */
    public static JButton buildPaletteButton(JTextField fieldInput, Field field, ScriptObject scriptInstance) {
        JButton paletteBtn = new JButton();
        paletteBtn.setPreferredSize(new Dimension(SettingsManager.getScaledSize(22), SettingsManager.getScaledSize(20)));
        paletteBtn.setBackground(getCurrentColor(field, scriptInstance));
        paletteBtn.setOpaque(true);
        paletteBtn.setBorder(BorderFactory.createLineBorder(Color.GRAY));
        paletteBtn.setToolTipText("Open color palette");

        paletteBtn.addActionListener(evt -> {
            // Update button color to current value before showing popup
            paletteBtn.setBackground(getCurrentColor(field, scriptInstance));

            // Preset color swatches
            Color[] swatches = {
                Color.BLACK, Color.DARK_GRAY, Color.GRAY, Color.LIGHT_GRAY, Color.WHITE,
                new Color(128, 0, 0), Color.RED, new Color(255, 128, 0), Color.ORANGE, Color.YELLOW,
                new Color(0, 128, 0), Color.GREEN, new Color(0, 255, 128), Color.CYAN, new Color(0, 128, 255),
                new Color(0, 0, 128), Color.BLUE, new Color(128, 0, 255), Color.MAGENTA, new Color(255, 0, 128),
                new Color(64, 0, 0), new Color(128, 64, 0), new Color(64, 128, 64), new Color(0, 64, 64),
                new Color(64, 64, 128), new Color(128, 64, 64), new Color(64, 64, 64), new Color(192, 192, 192),
                new Color(128, 128, 0), new Color(0, 128, 128), new Color(128, 0, 128), new Color(0, 64, 0),
                new Color(64, 128, 0), new Color(0, 0, 64), new Color(128, 128, 64), new Color(64, 128, 128),
                new Color(139, 69, 19), new Color(160, 82, 45), new Color(210, 180, 140), new Color(255, 228, 196)
            };

            // Build palette panel
            JPanel palettePanel = new JPanel(new GridLayout(8, 5, 2, 2));
            palettePanel.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

            for (Color swatch : swatches) {
                JPanel swatchPanel = new JPanel();
                swatchPanel.setPreferredSize(new Dimension(SettingsManager.getScaledSize(20), SettingsManager.getScaledSize(20)));
                swatchPanel.setBackground(swatch);
                swatchPanel.setOpaque(true);
                swatchPanel.setBorder(BorderFactory.createLineBorder(Color.DARK_GRAY));
                swatchPanel.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
                swatchPanel.addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override
                    public void mouseClicked(java.awt.event.MouseEvent e) {
                        try {
                            applyColor(fieldInput, field, scriptInstance, swatch, paletteBtn);
                            // Close the popup via the JPopupMenu reference
                            JPopupMenu popupMenu = (JPopupMenu)
                                SwingUtilities.getAncestorOfClass(JPopupMenu.class, swatchPanel);
                            if (popupMenu != null) {
                                popupMenu.setVisible(false);
                            }
                        } catch (Exception ex) {
                            ex.printStackTrace();
                        }
                    }
                });
                palettePanel.add(swatchPanel);
            }

            // "More..." button to open full color chooser
            JPanel bottomPanel = new JPanel(new BorderLayout());
            bottomPanel.setBackground(Color.DARK_GRAY);
            JButton moreBtn = new JButton("More...");
            moreBtn.addActionListener(e2 -> {
                try {
                    Color current = getCurrentColor(field, scriptInstance);
                    Color chosen = JColorChooser.showDialog(
                        paletteBtn, "Choose " + field.getName(), current);
                    if (chosen != null) {
                        applyColor(fieldInput, field, scriptInstance, chosen, paletteBtn);
                    }
                    // Close the popup via the JPopupMenu reference
                    JPopupMenu popupMenu = (JPopupMenu)
                        SwingUtilities.getAncestorOfClass(JPopupMenu.class, bottomPanel);
                    if (popupMenu != null) {
                        popupMenu.setVisible(false);
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            });
            bottomPanel.add(moreBtn, BorderLayout.CENTER);

            JPanel content = new JPanel(new BorderLayout());
            content.setBackground(Color.DARK_GRAY);
            content.add(palettePanel, BorderLayout.CENTER);
            content.add(bottomPanel, BorderLayout.SOUTH);

            // Show popup
            JPopupMenu popup = new JPopupMenu();
            popup.setLayout(new BorderLayout());
            popup.add(content);
            popup.show(paletteBtn, 0, paletteBtn.getHeight());
        });

        return paletteBtn;
    }

    /**
     * Reads the current color value from the field (works for both Color and hex String fields).
     */
    public static Color getCurrentColor(Field field, ScriptObject scriptInstance) {
        try {
            Object val = field.get(scriptInstance);
            if (val instanceof Color) {
                return (Color) val;
            } else if (val instanceof String) {
                return ColorUtils.parseColorText((String) val);
            }
        } catch (Exception ignored) {}
        return Color.WHITE;
    }

    /**
     * Applies a selected color to the field (handles both Color and hex String fields)
     * and updates the UI.
     */
    public static void applyColor(JTextField fieldInput, Field field, ScriptObject scriptInstance,
                                  Color color, JButton paletteBtn) {
        paletteBtn.setBackground(color);
        String hex = ColorUtils.colorToHex(color);
        fieldInput.setText(hex);
        try {
            Class<?> type = field.getType();
            if (type == Color.class) {
                field.set(scriptInstance, color);
            } else if (type == String.class) {
                field.set(scriptInstance, hex);
            }
            if (Main.activeScene != null) Main.activeScene.markDirty();
            if (Main.editorPanel != null) Main.editorPanel.repaint();
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }
}