package main.inspector;

import engine.assets.AssetDatabase;
import engine.assets.AssetDatabase.AssetEntry;
import engine.assets.AssetDatabase.Category;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.ActionListener;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import main.AssetManagerDialog;
import main.Main;
import main.SettingsManager;

/**
 * Inspector widget that replaces raw path text fields with asset dropdowns.
 * <p>
 * For asset-typed fields (e.g. {@code texturePath}, {@code sfxPath},
 * {@code musicPath}, {@code tilemapFilePath}) the inspector should show a
 * {@link JComboBox} populated from {@link AssetDatabase} instead of a
 * text field requiring a manually typed path.
 * </p>
 *
 * <h3>Design</h3>
 * <ul>
 *   <li>The combo lists the stable relative paths of already-imported assets.</li>
 *   <li>Selecting an item immediately writes the relative path into the field.</li>
 *   <li>A "Manage…" button opens the {@link AssetManagerDialog}; afterwards the
 *       combo is rebuilt from the refreshed database.</li>
 *   <li>A refresh button (labeled "R") rescans the folders without opening the dialog.</li>
 * </ul>
 */
public final class AssetFieldPanel {

    private AssetFieldPanel() {}

    /**
     * Determines the asset {@link Category} for a String field based on its name.
     * Returns {@code null} for fields that are not asset references.
     *
     * <ul>
     *   <li>{@code texturePath} → {@link Category#TEXTURES}</li>
     *   <li>{@code tilemapFilePath} → {@link Category#TILEMAP_CONFIGS}</li>
     *   <li>name ends with {@code sfxPath} → {@link Category#SFX}</li>
     *   <li>name ends with {@code musicPath} → {@link Category#MUSIC}</li>
     * </ul>
     */
    public static Category assetCategoryForField(Field field) {
        if (field == null || field.getType() != String.class) return null;
        String name = field.getName();

        if (name.equals("texturePath")) return Category.TEXTURES;
        if (name.equals("tilemapFilePath")) return Category.TILEMAP_CONFIGS;
        if (name.endsWith("sfxPath")) return Category.SFX;
        if (name.endsWith("musicPath")) return Category.MUSIC;
        return null;
    }

    /**
     * Builds the asset-combo control and adds it to the target panel.
     *
     * @param targetPanel    the inspector grid panel (2-column grid)
     * @param field          the reflected field
     * @param selectedScript the script instance
     * @param fieldLabel     the label to add (row label)
     * @param onRebuild      callback to rebuild the whole inspector after changes
     */
    public static void buildFieldControl(JPanel targetPanel, Field field,
                                         Object selectedScript, JLabel fieldLabel,
                                         Runnable onRebuild) {
        Category cat = assetCategoryForField(field);
        if (cat == null) return;

        JPanel control = new JPanel(new BorderLayout(4, 0));
        control.setBackground(Color.DARK_GRAY);

        JComboBox<String> combo = new JComboBox<>();
        combo.setBackground(new Color(60, 60, 66));
        combo.setForeground(Color.WHITE);
        // Cap the preferred width so long asset paths don't expand the inspector
        // grid. The grid uses GridLayout(0,2), which sizes every column to the
        // widest component's preferred width; an uncapped combo sizes itself to
        // its longest item (the full path), blowing out the panel horizontally
        // and forcing a horizontal scrollbar. The full path remains visible in
        // the popup when the combo is opened.
        combo.setPreferredSize(new Dimension(
            SettingsManager.getScaledSize(120), combo.getPreferredSize().height));
        combo.setMaximumSize(combo.getPreferredSize());

        JButton manageBtn = new JButton("Manage…");
        manageBtn.setFont(manageBtn.getFont().deriveFont((float) SettingsManager.getScaledSize(10)));
        manageBtn.setToolTipText("Open Asset Manager to import/remove " + cat.getDisplayName().toLowerCase());

        JButton refreshBtn = new JButton("R");
        refreshBtn.setFont(refreshBtn.getFont().deriveFont((float) SettingsManager.getScaledSize(10)));
        refreshBtn.setToolTipText("Rescan asset folders");
        refreshBtn.setPreferredSize(new Dimension(SettingsManager.getScaledSize(28), 24));

        JButton removeBtn = new JButton("Remove");
        removeBtn.setFont(removeBtn.getFont().deriveFont((float) SettingsManager.getScaledSize(10)));
        removeBtn.setToolTipText("Delete the selected asset from the " + cat.getDisplayName().toLowerCase() + " folder");
        removeBtn.setForeground(new Color(255, 140, 140));

        // Populate with imported asset paths
        String currentValue = readFieldValue(field, selectedScript);
        populateCombo(combo, cat, currentValue);

        // Selecting an item writes the relative path into the field immediately
        ActionListener apply = e -> {
            Object sel = combo.getSelectedItem();
            String newValue = (sel == null || AssetDatabase.NONE_ITEM.equals(sel)) ? "" : sel.toString();
            String oldValue = readFieldValue(field, selectedScript);
            if (newValue.equals(oldValue)) return;
            try {
                field.set(selectedScript, newValue);
                if (Main.activeScene != null) Main.activeScene.markDirty();
                onRebuild.run();
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        };
        combo.addActionListener(apply);

        manageBtn.addActionListener(e -> {
            javax.swing.JFrame owner = findOwnerFrame(targetPanel);
            if (owner == null) owner = Main.getEditorFrame();
            if (owner == null) return;
            AssetManagerDialog.open(owner);
            AssetDatabase.forceRefresh();
            populateCombo(combo, cat, readFieldValue(field, selectedScript));
            onRebuild.run();
        });

        refreshBtn.addActionListener(e -> {
            AssetDatabase.forceRefresh();
            populateCombo(combo, cat, readFieldValue(field, selectedScript));
        });

        removeBtn.addActionListener(e -> {
            Object sel = combo.getSelectedItem();
            String selectedPath = (sel == null || AssetDatabase.NONE_ITEM.equals(sel)) ? "" : sel.toString();
            if (selectedPath.isEmpty()) {
                javax.swing.JOptionPane.showMessageDialog(targetPanel,
                    "Select an asset to remove.", "No Selection",
                    javax.swing.JOptionPane.WARNING_MESSAGE);
                return;
            }
            AssetEntry entry = AssetDatabase.find(cat, selectedPath);
            if (entry == null) {
                javax.swing.JOptionPane.showMessageDialog(targetPanel,
                    "Asset not found in the registry: " + selectedPath, "Error",
                    javax.swing.JOptionPane.ERROR_MESSAGE);
                return;
            }
            int confirm = javax.swing.JOptionPane.showConfirmDialog(targetPanel,
                "Remove '" + entry.name + "' from disk?\nThis cannot be undone.",
                "Confirm Remove", javax.swing.JOptionPane.YES_NO_OPTION,
                javax.swing.JOptionPane.WARNING_MESSAGE);
            if (confirm != javax.swing.JOptionPane.YES_OPTION) return;
            if (AssetDatabase.removeEntry(entry)) {
                // If the removed asset was assigned to this field, clear it.
                String oldValue = readFieldValue(field, selectedScript);
                if (oldValue.equals(entry.relativePath)) {
                    try {
                        field.set(selectedScript, "");
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                }
                AssetDatabase.forceRefresh();
                populateCombo(combo, cat, readFieldValue(field, selectedScript));
                if (Main.activeScene != null) Main.activeScene.markDirty();
                onRebuild.run();
            } else {
                javax.swing.JOptionPane.showMessageDialog(targetPanel,
                    "Failed to remove the file.", "Remove Error",
                    javax.swing.JOptionPane.ERROR_MESSAGE);
            }
        });

        control.add(combo, BorderLayout.CENTER);
        control.add(manageBtn, BorderLayout.EAST);

        JPanel westPanel = new JPanel(new BorderLayout(4, 0));
        westPanel.setOpaque(false);
        westPanel.add(removeBtn, BorderLayout.WEST);
        westPanel.add(refreshBtn, BorderLayout.EAST);
        control.add(westPanel, BorderLayout.WEST);

        targetPanel.add(fieldLabel);
        targetPanel.add(control);
    }

    /**
     * Fills the combo with the imported asset paths plus a NONE entry, then
     * selects the entry matching {@code currentValue}.
     */
    private static void populateCombo(JComboBox<String> combo, Category cat, String currentValue) {
        List<String> items = new ArrayList<>();
        items.add(AssetDatabase.NONE_ITEM);
        items.addAll(AssetDatabase.getRelativePaths(cat));

        combo.removeAllItems();
        for (String item : items) {
            combo.addItem(item);
        }

        if (currentValue != null && !currentValue.isEmpty()) {
            boolean found = false;
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).equals(currentValue)) {
                    combo.setSelectedIndex(i);
                    found = true;
                    break;
                }
            }
            // Asset not registered (e.g. typed manually). Add it on the fly so
            // the field's value is still visible and selectable.
            if (!found) {
                combo.insertItemAt(currentValue, 1);
                combo.setSelectedIndex(1);
            }
        } else {
            combo.setSelectedIndex(0);
        }
    }

    private static String readFieldValue(Field field, Object script) {
        try {
            Object v = field.get(script);
            return v != null ? v.toString() : "";
        } catch (IllegalAccessException e) {
            return "";
        }
    }

    /** Finds the nearest JFrame ancestor of a component. */
    private static javax.swing.JFrame findOwnerFrame(java.awt.Component c) {
        java.awt.Component cur = c;
        while (cur != null) {
            if (cur instanceof javax.swing.JFrame f) return f;
            if (cur instanceof Window) return null; // window but not a frame
            cur = cur.getParent();
        }
        return null;
    }
}