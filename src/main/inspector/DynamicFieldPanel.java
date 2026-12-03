package main.inspector;

import components.ParticleEffectComponent;
import engine.GameObject;
import engine.LightSystem;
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
import javax.swing.JSlider;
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

            // String field with @InspectorOptions -> dropdown of the listed choices.
            // Read through reflection on the field, so it works for scripts loaded by
            // the hot-reload class loader too (the annotation type is shared).
            engine.InspectorOptions options = field.getAnnotation(engine.InspectorOptions.class);
            if (options != null && field.getType() == String.class && options.value().length > 0) {
                String[] choices = options.value();
                JComboBox<String> optionCombo = new JComboBox<>(choices);
                optionCombo.setSelectedItem(choices[0]);
                try {
                    String current = (String) field.get(selectedScript);
                    if (current != null) {
                        for (String c : choices) {
                            if (c.equalsIgnoreCase(current.trim())) {
                                optionCombo.setSelectedItem(c);
                                break;
                            }
                        }
                    }
                } catch (Exception e) {
                    // keep the first choice selected
                }
                optionCombo.addActionListener(e -> {
                    try {
                        String selected = (String) optionCombo.getSelectedItem();
                        field.set(selectedScript, selected != null ? selected : choices[0]);
                        if (Main.activeScene != null) Main.activeScene.markDirty();
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                });
                targetPanel.add(fieldLabel);
                targetPanel.add(optionCombo);
                continue;
            }

            // float field with @InspectorRange -> slider with a live value label.
            engine.InspectorRange range = field.getAnnotation(engine.InspectorRange.class);
            if (range != null && (field.getType() == float.class || field.getType() == Float.class)
                    && range.max() > range.min() && range.step() > 0f) {
                final float min = range.min();
                final float step = range.step();
                int steps = Math.round((range.max() - min) / step);

                JLabel label = new JLabel(" " + field.getName() + ":", JLabel.LEFT);
                label.setForeground(Color.WHITE);

                JLabel valueLabel = new JLabel(formatSliderValue(field, selectedScript));
                valueLabel.setForeground(Color.WHITE);

                JSlider slider = new JSlider(0, steps, sliderPosition(field, selectedScript, min, step, steps));
                slider.setToolTipText("Drag to change " + field.getName() + " live");
                slider.addChangeListener(e -> {
                    try {
                        float v = min + slider.getValue() * step;
                        field.set(selectedScript, v);
                        valueLabel.setText(String.format("%.2f", v));
                        if (Main.activeScene != null) Main.activeScene.markDirty();
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                });

                targetPanel.add(label);
                targetPanel.add(valueLabel);
                targetPanel.add(slider);
                continue;
            }

            // Handle GameObject-typed fields with a dropdown
            if (field.getType() == GameObject.class) {
                JComboBox<String> combo = SceneQueryHelper.buildGameObjectDropdown(field, selectedScript);
                targetPanel.add(fieldLabel);
                targetPanel.add(combo);
            }
            // Handle ScriptObject-typed fields with a dropdown
            else if (ScriptObject.class.isAssignableFrom(field.getType())) {
                @SuppressWarnings("unchecked")
                Class<? extends ScriptObject> scriptFieldType =
                    (Class<? extends ScriptObject>) field.getType();
                JComboBox<String> combo = SceneQueryHelper.buildScriptComponentDropdown(field, selectedScript, scriptFieldType);
                targetPanel.add(fieldLabel);
                targetPanel.add(combo);
            } else {
                // Skip complex/collection fields (e.g. NetworkIdentity.syncOverrides Map).
                // Their toString() is a giant dump like "{a=true, b=false}" that would
                // blow out the GridLayout column width. They have dedicated editors
                // (e.g. per-component sync checkboxes) or are runtime-only state.
                if (!isEditableFieldType(field)) {
                    continue;
                }
                buildFieldControl(targetPanel, field, selectedScript, fieldLabel);
            }
        }

        // Special case: DayNightCycle exposes its time via getTime()/setTime()
        // (engine.ITimeProvider) rather than a public field, so it is skipped by
        // the generic scan above. Provide a slider to scrub the day/night phase
        // interactively for testing, with live ambient-light feedback.
        // NOTE: use ITimeProvider (an engine interface) rather than a direct
        // instanceof on userScripts.DayNightCycle, because user scripts are
        // loaded by ScriptCompiler's URLClassLoader at runtime; the instanceof
        // against the app-class-loaded class would be false. ITimeProvider
        // resolves to the same Class in both loaders (parent-first delegation).
        if (selectedScript instanceof engine.ITimeProvider timeProvider) {
            final float TWO_PI = (float) (Math.PI * 2);
            float phase = timeProvider.getTime() % TWO_PI;
            if (phase < 0) phase += TWO_PI;
            int initial = (int) (phase * 1000f);

            JLabel timeLabel = new JLabel(" time:", JLabel.LEFT);
            timeLabel.setForeground(Color.WHITE);

            JSlider timeSlider = new JSlider(0, 6283, initial);
            timeSlider.setToolTipText("Day/night phase (0-6283 = one full cycle). Drag to scrub time for testing.");
            timeSlider.addChangeListener(e -> {
                float t = timeSlider.getValue() / 1000f;
                timeProvider.setTime(t);
                LightSystem.setAmbientLevel((float) (Math.sin(t) * 0.5 + 0.5));
                if (Main.activeScene != null) Main.activeScene.markDirty();
            });

            targetPanel.add(timeLabel);
            targetPanel.add(timeSlider);
        }
    }

    /**
     * Returns true if the field's value can be round-tripped through a simple
     * text control. Maps, collections, arrays, and arbitrary objects are
     * excluded — their toString() is not a valid editable value.
     */
    private static boolean isEditableFieldType(Field field) {
        Class<?> type = field.getType();
        return type == String.class
            || type == Color.class
            || type == int.class || type == Integer.class
            || type == float.class || type == Float.class
            || type == double.class || type == Double.class
            || type == boolean.class || type == Boolean.class;
    }

    /**
     * Builds a single field control (text field, file picker, or color picker)
     * and adds it to the target panel.
     */
    private static void buildFieldControl(JPanel targetPanel, Field field,
                                           ScriptObject selectedScript, JLabel fieldLabel) {
        // Asset-typed fields (texturePath, sfxPath, musicPath, tilemapFilePath, *Path)
        // get an RPG-Maker-style dropdown populated from the AssetDatabase instead
        // of a manually typed path / browse dialog.
        if (main.inspector.AssetFieldPanel.assetCategoryForField(field) != null) {
            main.inspector.AssetFieldPanel.buildFieldControl(
                targetPanel, field, selectedScript, fieldLabel, () -> {});
            return;
        }

        // A spawner's prefab gets a Browse... button with the prefab open dialog
        if (field.getName().equals("playerPrefab") && field.getType() == String.class) {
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
                String stored = main.PrefabFileChooser.choosePrefab(targetPanel);
                if (stored != null) {
                    fieldInput.setText(stored);
                    try {
                        field.set(selectedScript, stored);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                    if (Main.activeScene != null) Main.activeScene.markDirty();
                }
            });
            filePickerPanel.add(browseBtn, BorderLayout.EAST);

            targetPanel.add(fieldLabel);
            targetPanel.add(filePickerPanel);
            return;
        }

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
                JFileChooser chooser = new JFileChooser(engine.EngineSettings.texturesDir);
                chooser.setDialogTitle("Select Texture");
                chooser.setFileFilter(new FileNameExtensionFilter(
                    "Image Files (PNG, JPG)", "png", "jpg", "jpeg"));
                if (chooser.showOpenDialog(targetPanel) == JFileChooser.APPROVE_OPTION) {
                    File selectedFile = chooser.getSelectedFile();
                    // Compute relative path from the textures directory
                    String absTexturesPath = new File(engine.EngineSettings.texturesDir).getAbsolutePath();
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
                    // Show only the filename in the text field to keep the inspector compact
                    fieldInput.setText(selectedFile.getName());
                    fieldInput.setToolTipText(relativePath);
                    // Immediately commit the change
                    try {
                        field.set(selectedScript, relativePath);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                    if (Main.activeScene != null) Main.activeScene.markDirty();
                }
            });
            filePickerPanel.add(browseBtn, BorderLayout.EAST);

            targetPanel.add(fieldLabel);
            targetPanel.add(filePickerPanel);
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
                JFileChooser chooser = new JFileChooser(engine.EngineSettings.tilemapConfigsDir);
                chooser.setDialogTitle("Select Tilemap Configuration File");
                chooser.setFileFilter(new FileNameExtensionFilter(
                    "Tilemap JSON (*.json)", "json"));
                if (chooser.showOpenDialog(targetPanel) == JFileChooser.APPROVE_OPTION) {
                    String absPath = chooser.getSelectedFile().getAbsolutePath();
                    // Show only the filename in the text field to keep the inspector compact
                    fieldInput.setText(chooser.getSelectedFile().getName());
                    fieldInput.setToolTipText(absPath);
                    // Immediately commit the change
                    try {
                        field.set(selectedScript, absPath);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                    if (Main.activeScene != null) Main.activeScene.markDirty();
                }
            });
            filePickerPanel.add(browseBtn, BorderLayout.EAST);

            targetPanel.add(fieldLabel);
            targetPanel.add(filePickerPanel);
        // Any String field ending with "Path" gets a file-picker to the appropriate dir
        } else if (field.getName().endsWith("Path") && field.getType() == String.class) {
            final String defaultDir;
            if (field.getName().endsWith("sfxPath") || field.getName().endsWith("musicPath")) {
                defaultDir = engine.EngineSettings.audioDir;
            } else {
                defaultDir = engine.EngineSettings.texturesDir; // fallback
            }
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
                JFileChooser chooser = new JFileChooser(defaultDir);
                chooser.setDialogTitle("Select File");
                // Audio files
                if (field.getName().endsWith("sfxPath") || field.getName().endsWith("musicPath")) {
                    chooser.setFileFilter(new FileNameExtensionFilter("WAV Audio (*.wav)", "wav"));
                } else {
                    chooser.setFileFilter(new FileNameExtensionFilter("All Files (*.*)", "*"));
                }
                if (chooser.showOpenDialog(targetPanel) == JFileChooser.APPROVE_OPTION) {
                    String absPath = chooser.getSelectedFile().getAbsolutePath();
                    String absDefaultDir = new File(defaultDir).getAbsolutePath();
                    String relativePath;
                    if (absPath.startsWith(absDefaultDir)) {
                        relativePath = absPath.substring(absDefaultDir.length());
                        if (relativePath.startsWith("/") || relativePath.startsWith("\\")) {
                            relativePath = relativePath.substring(1);
                        }
                    } else {
                        relativePath = chooser.getSelectedFile().getPath();
                    }
                    // Show only the filename in the text field to keep the inspector compact
                    fieldInput.setText(chooser.getSelectedFile().getName());
                    fieldInput.setToolTipText(relativePath);
                    try {
                        field.set(selectedScript, relativePath);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                    if (Main.activeScene != null) Main.activeScene.markDirty();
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

    /** Slider position (0..steps) for a float field's current value. */
    private static int sliderPosition(Field field, ScriptObject scriptInstance, float min, float step, int steps) {
        try {
            float v = ((Number) field.get(scriptInstance)).floatValue();
            return Math.max(0, Math.min(steps, Math.round((v - min) / step)));
        } catch (Exception e) {
            return 0;
        }
    }

    /** Formats a float field's current value for a slider's live label. */
    private static String formatSliderValue(Field field, ScriptObject scriptInstance) {
        try {
            float v = ((Number) field.get(scriptInstance)).floatValue();
            return String.format("%.2f", v);
        } catch (Exception e) {
            return "";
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