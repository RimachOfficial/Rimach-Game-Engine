package main.inspector;

import components.ParticleEffectComponent;
import engine.GameObject;
import engine.ScriptObject;
import engine.commands.ChangePropertyCommand;
import engine.commands.CommandManager;
import engine.math.ColorUtils;
import java.awt.BorderLayout;
import java.awt.Color;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.io.File;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;
import main.Main;
import main.SettingsManager;

/**
 * Builds the dynamic field inspector UI for a selected ScriptObject.
 * <p>
 * Extracted from {@link main.PropertiesWindowPanel#buildDynamicInspector()} and related
 * methods. Handles field-scanning, type-specific controls (text, file pickers, color,
 * dropdowns for GameObject/ScriptObject references), and change submission.
 * </p>
 */
public final class DynamicFieldPanel {

    private DynamicFieldPanel() {}

    /**
     * Scans the selected ScriptObject and generates UI controls for its public,
     * non-transient, non-static, non-final fields. Adds them to the target panel.
     *
     * @param targetPanel    the JPanel to add controls into
     * @param selectedScript the script object being inspected
     * @param onRebuild      callback to rebuild the full inspector
     */
    public static void buildFields(
            JPanel targetPanel,
            ScriptObject selectedScript,
            Runnable onRebuild) {

        Field[] fields = selectedScript.getClass().getFields();

        for (Field field : fields) {
            int modifiers = field.getModifiers();

            // Exclude static, final, and transient fields (runtime-only data)
            if (Modifier.isTransient(modifiers) || Modifier.isStatic(modifiers) || Modifier.isFinal(modifiers)) {
                continue;
            }

            JLabel fieldLabel = new JLabel(" " + field.getName() + ":", JLabel.LEFT);
            fieldLabel.setForeground(Color.WHITE);

            // Special case: ParticleEffectComponent shape field -> dropdown
            if (selectedScript instanceof ParticleEffectComponent && field.getName().equals("shape")) {
                JComboBox<String> shapeCombo = new JComboBox<>(new String[]{"CIRCLE", "SQUARE", "DIAMOND"});
                try {
                    String current = (String) field.get(selectedScript);
                    if (current != null) {
                        shapeCombo.setSelectedItem(current.toUpperCase());
                    }
                } catch (Exception e) {
                    shapeCombo.setSelectedIndex(0);
                }
                shapeCombo.addActionListener(e -> {
                    try {
                        String selected = (String) shapeCombo.getSelectedItem();
                        field.set(selectedScript, selected != null ? selected : "CIRCLE");
                        if (Main.activeScene != null) Main.activeScene.markDirty();
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                });
                targetPanel.add(fieldLabel);
                targetPanel.add(shapeCombo);
                continue;
            }

            // Handle GameObject-typed fields with a dropdown
            if (field.getType() == GameObject.class) {
                JComboBox<String> combo = buildGameObjectDropdown(field, selectedScript);
                targetPanel.add(fieldLabel);
                targetPanel.add(combo);
            }
            // Handle ScriptObject-typed fields with a dropdown
            else if (ScriptObject.class.isAssignableFrom(field.getType())) {
                @SuppressWarnings("unchecked")
                Class<? extends ScriptObject> scriptFieldType =
                    (Class<? extends ScriptObject>) field.getType();
                JComboBox<String> combo = buildScriptComponentDropdown(field, selectedScript, scriptFieldType);
                targetPanel.add(fieldLabel);
                targetPanel.add(combo);
            } else {
                buildFieldControl(targetPanel, field, selectedScript, fieldLabel);
            }
        }
    }

    /**
     * Builds a single field control (text field, file picker, or color picker)
     * and adds it to the target panel.
     */
    private static void buildFieldControl(JPanel targetPanel, Field field,
                                           ScriptObject selectedScript, JLabel fieldLabel) {
        // Special case: texturePath fields get a file-picker button to the textures dir
        if (field.getName().equals("texturePath") && field.getType() == String.class) {
            JTextField fieldInput = new JTextField();
            try {
                Object value = field.get(selectedScript);
                fieldInput.setText(value != null ? value.toString() : "");
            } catch (IllegalAccessException e) {
                return;
            }
            attachSubmitBehavior(fieldInput, field, selectedScript);

            JPanel filePickerPanel = new JPanel(new BorderLayout(4, 0));
            filePickerPanel.setBackground(Color.DARK_GRAY);
            filePickerPanel.add(fieldInput, BorderLayout.CENTER);

            JButton browseBtn = new JButton("Browse...");
            browseBtn.setFont(browseBtn.getFont().deriveFont((float) SettingsManager.getScaledSize(10)));
            browseBtn.addActionListener(evt -> {
                JFileChooser chooser = new JFileChooser(SettingsManager.texturesDir);
                chooser.setDialogTitle("Select Texture");
                chooser.setFileFilter(new FileNameExtensionFilter(
                    "Image Files (PNG, JPG)", "png", "jpg", "jpeg"));
                if (chooser.showOpenDialog(targetPanel) == JFileChooser.APPROVE_OPTION) {
                    File selectedFile = chooser.getSelectedFile();
                    // Compute relative path from the textures directory
                    String absTexturesPath = new File(SettingsManager.texturesDir).getAbsolutePath();
                    String absFilePath = selectedFile.getAbsolutePath();
                    String relativePath;
                    if (absFilePath.startsWith(absTexturesPath)) {
                        relativePath = absFilePath.substring(absTexturesPath.length());
                        if (relativePath.startsWith("/") || relativePath.startsWith("\\")) {
                            relativePath = relativePath.substring(1);
                        }
                    } else {
                        relativePath = selectedFile.getName();
                    }
                    fieldInput.setText(relativePath);
                    // Immediately commit the change
                    try {
                        field.set(selectedScript, relativePath);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                }
            });
            filePickerPanel.add(browseBtn, BorderLayout.EAST);

            targetPanel.add(fieldLabel);
            targetPanel.add(filePickerPanel);
        // Special case: tilemapFilePath fields get a file-picker button to the tilemaps dir
        } else if (field.getName().equals("tilemapFilePath") && field.getType() == String.class) {
            JTextField fieldInput = new JTextField();
            try {
                Object value = field.get(selectedScript);
                fieldInput.setText(value != null ? value.toString() : "");
            } catch (IllegalAccessException e) {
                return;
            }
            attachSubmitBehavior(fieldInput, field, selectedScript);

            JPanel filePickerPanel = new JPanel(new BorderLayout(4, 0));
            filePickerPanel.setBackground(Color.DARK_GRAY);
            filePickerPanel.add(fieldInput, BorderLayout.CENTER);

            JButton browseBtn = new JButton("Browse...");
            browseBtn.setFont(browseBtn.getFont().deriveFont((float) SettingsManager.getScaledSize(10)));
            browseBtn.addActionListener(evt -> {
                JFileChooser chooser = new JFileChooser(SettingsManager.tilemapConfigsDir);
                chooser.setDialogTitle("Select Tilemap Configuration File");
                chooser.setFileFilter(new FileNameExtensionFilter(
                    "Tilemap JSON (*.json)", "json"));
                if (chooser.showOpenDialog(targetPanel) == JFileChooser.APPROVE_OPTION) {
                    fieldInput.setText(chooser.getSelectedFile().getAbsolutePath());
                    // Immediately commit the change
                    try {
                        field.set(selectedScript, fieldInput.getText());
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                }
            });
            filePickerPanel.add(browseBtn, BorderLayout.EAST);

            targetPanel.add(fieldLabel);
            targetPanel.add(filePickerPanel);
        } else if (field.getType() == Color.class || ColorUtils.isHexColorField(field)) {
            // Color or hex String field: palette button on left + text field on right
            JTextField fieldInput = new JTextField();
            try {
                Object value = field.get(selectedScript);
                fieldInput.setText(value != null ? value.toString() : "#FFFFFF");
            } catch (IllegalAccessException e) {
                return;
            }
            attachSubmitBehavior(fieldInput, field, selectedScript);

            JPanel colorPanel = new JPanel(new BorderLayout(4, 0));
            colorPanel.setBackground(Color.DARK_GRAY);

            JButton paletteBtn = ColorInspectorUI.buildPaletteButton(fieldInput, field, selectedScript);

            colorPanel.add(paletteBtn, BorderLayout.WEST);
            colorPanel.add(fieldInput, BorderLayout.CENTER);

            targetPanel.add(fieldLabel);
            targetPanel.add(colorPanel);
        } else {
            JTextField fieldInput = new JTextField();
            try {
                Object value = field.get(selectedScript);
                fieldInput.setText(value != null ? value.toString() : "");
            } catch (IllegalAccessException e) {
                return;
            }
            attachSubmitBehavior(fieldInput, field, selectedScript);
            targetPanel.add(fieldLabel);
            targetPanel.add(fieldInput);
        }
    }

    /**
     * Builds a JComboBox dropdown listing all GameObjects in the active scene
     * and binds it to the given GameObject-typed field.
     */
    private static JComboBox<String> buildGameObjectDropdown(Field field, ScriptObject scriptInstance) {
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        names.add("(None)");

        if (Main.activeScene != null) {
            collectAllNames(Main.activeScene.GetGameObjects(), names);
        }

        String[] items = names.toArray(new String[0]);
        JComboBox<String> combo = new JComboBox<>(items);

        // Select the current value
        try {
            GameObject current = (GameObject) field.get(scriptInstance);
            if (current != null) {
                combo.setSelectedItem(current.Get_GameObjectName());
            } else {
                combo.setSelectedItem("(None)");
            }
        } catch (Exception e) {
            combo.setSelectedItem("(None)");
        }

        combo.addActionListener(e -> {
            try {
                String selected = (String) combo.getSelectedItem();
                if (selected == null || selected.equals("(None)")) {
                    field.set(scriptInstance, null);
                } else if (Main.activeScene != null) {
                    GameObject obj = Main.activeScene.findGameObject(selected);
                    if (obj != null) {
                        field.set(scriptInstance, obj);
                    }
                }
                if (Main.activeScene != null) {
                    Main.activeScene.markDirty();
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        });

        return combo;
    }

    /**
     * Builds a JComboBox dropdown listing all ScriptObject instances of the specified
     * type (e.g. UILabelComponent) found on any GameObject in the active scene.
     */
    private static JComboBox<String> buildScriptComponentDropdown(Field field, ScriptObject scriptInstance,
            Class<? extends ScriptObject> componentType) {
        java.util.ArrayList<String> entries = new java.util.ArrayList<>();
        entries.add("(None)");

        if (Main.activeScene != null) {
            collectAllComponentsOfType(Main.activeScene.GetGameObjects(), componentType, entries);
        }

        String[] items = entries.toArray(new String[0]);
        JComboBox<String> combo = new JComboBox<>(items);

        // Select the current value
        try {
            ScriptObject current = (ScriptObject) field.get(scriptInstance);
            if (current != null) {
                String label = findComponentLabel(current, Main.activeScene.GetGameObjects());
                if (label != null) {
                    combo.setSelectedItem(label);
                } else {
                    combo.setSelectedItem("(None)");
                }
            } else {
                combo.setSelectedItem("(None)");
            }
        } catch (Exception e) {
            combo.setSelectedItem("(None)");
        }

        combo.addActionListener(e -> {
            try {
                String selected = (String) combo.getSelectedItem();
                if (selected == null || selected.equals("(None)")) {
                    field.set(scriptInstance, null);
                } else if (Main.activeScene != null) {
                    // Parse "GameObjectName:ComponentType" back to find the actual component
                    String objName = selected.substring(0, selected.lastIndexOf(':'));
                    GameObject obj = Main.activeScene.findGameObject(objName);
                    if (obj != null) {
                        ScriptObject comp = obj.GetComponent(componentType);
                        field.set(scriptInstance, comp);
                    }
                }
                if (Main.activeScene != null) {
                    Main.activeScene.markDirty();
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        });

        return combo;
    }

    /**
     * Recursively scans all GameObjects in the hierarchy and collects display labels
     * for every component that is assignable to the given type.
     * Labels are formatted as "GameObjectName:ComponentType".
     */
    private static void collectAllComponentsOfType(java.util.ArrayList<GameObject> objects,
            Class<? extends ScriptObject> componentType, java.util.ArrayList<String> entries) {
        if (objects == null) return;
        for (GameObject obj : objects) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                if (componentType.isInstance(script)) {
                    entries.add(obj.Get_GameObjectName() + ":" + componentType.getSimpleName());
                }
            }
            collectAllComponentsOfType(obj.getChildren(), componentType, entries);
        }
    }

    /**
     * Finds the display label for a specific component instance by scanning the scene hierarchy.
     * Returns "GameObjectName:ComponentType" or null if not found.
     */
    private static String findComponentLabel(ScriptObject target, java.util.ArrayList<GameObject> objects) {
        if (objects == null) return null;
        for (GameObject obj : objects) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                if (script == target) {
                    return obj.Get_GameObjectName() + ":" + target.getClass().getSimpleName();
                }
            }
            String found = findComponentLabel(target, obj.getChildren());
            if (found != null) return found;
        }
        return null;
    }

    /**
     * Recursively collects all GameObject names from a hierarchy into the given list.
     */
    private static void collectAllNames(java.util.ArrayList<GameObject> objects, java.util.ArrayList<String> names) {
        for (GameObject obj : objects) {
            names.add(obj.Get_GameObjectName());
            collectAllNames(obj.getChildren(), names);
        }
    }

    /**
     * Adds a labeled integer field for execution/render order with a change listener.
     */
    public static void addOrderField(JPanel targetPanel, String labelText, int currentValue,
                                     java.util.function.IntConsumer onChange, Runnable onRebuild) {
        JLabel label = new JLabel(" " + labelText + ":", JLabel.LEFT);
        label.setForeground(Color.WHITE);

        JTextField input = new JTextField(String.valueOf(currentValue));
        input.setToolTipText("Lower values execute/render first. Negative = earlier, Positive = later.");

        input.addActionListener(e -> {
            try {
                int newValue = Integer.parseInt(input.getText().trim());
                onChange.accept(newValue);
                onRebuild.run();
            } catch (NumberFormatException ex) {
                input.setText(String.valueOf(currentValue));
            }
        });

        input.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent evt) {
                try {
                    int newValue = Integer.parseInt(input.getText().trim());
                    onChange.accept(newValue);
                    onRebuild.run();
                } catch (NumberFormatException ex) {
                    input.setText(String.valueOf(currentValue));
                }
            }
        });

        targetPanel.add(label);
        targetPanel.add(input);
    }

    /**
     * Binds input validation and saving logic to dynamically generated text fields.
     */
    public static void attachSubmitBehavior(JTextField fieldInput, Field field, ScriptObject scriptInstance) {
        java.awt.event.ActionListener saveAction = e -> applyFieldChange(fieldInput, field, scriptInstance);

        fieldInput.addActionListener(saveAction);
        fieldInput.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent evt) {
                applyFieldChange(fieldInput, field, scriptInstance);
            }
        });
    }

    /**
     * Updates the specific instance variable inside the target script component
     * based on the text field's input.
     */
    public static void applyFieldChange(JTextField fieldInput, Field field, ScriptObject scriptInstance) {
        if (fieldInput == null || field == null || scriptInstance == null) return;

        try {
            String newText = fieldInput.getText();
            String oldText = "";
            try {
                Object val = field.get(scriptInstance);
                oldText = val != null ? val.toString() : "";
            } catch (Exception ignored) {}

            if (oldText.equals(newText)) return;

            Class<?> type = field.getType();

            if (type == int.class || type == Integer.class) {
                field.set(scriptInstance, Integer.parseInt(newText));
            } else if (type == float.class || type == Float.class) {
                field.set(scriptInstance, Float.parseFloat(newText));
            } else if (type == double.class || type == Double.class) {
                field.set(scriptInstance, Double.parseDouble(newText));
            } else if (type == boolean.class || type == Boolean.class) {
                field.set(scriptInstance, Boolean.parseBoolean(newText));
            } else if (type == String.class) {
                field.set(scriptInstance, newText);
            } else if (type == Color.class) {
                field.set(scriptInstance, ColorUtils.parseColorText(newText));
            }

            CommandManager.getInstance().executeCommand(
                new ChangePropertyCommand(scriptInstance, field.getName(), oldText, newText));

            if (Main.activeScene != null) Main.activeScene.markDirty();
            if (Main.editorPanel != null) Main.editorPanel.repaint();

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(fieldInput.getParent(),
                "Invalid data type for field: " + field.getName(), "Validation Error", JOptionPane.ERROR_MESSAGE);
            try {
                Object val = field.get(scriptInstance);
                fieldInput.setText(val != null ? val.toString() : "");
            } catch (Exception ignored) {}
        }
    }
}