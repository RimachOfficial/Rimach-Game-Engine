package main;

import engine.AudioManager;
import engine.GameObject;
import engine.ScriptObject;
import engine.commands.ChangeLayerCommand;
import engine.commands.CommandManager;
import engine.commands.MoveObjectCommand;
import engine.commands.RenameObjectCommand;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Handles the Inspector UI panel, allowing modification of GameObject properties
 * and management of attached ScriptObjects.
 */
@SuppressWarnings("this-escape")
public class PropertiesWindowPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    private final int PANEL_WIDTH = SettingsManager.getScaledSize(200);
    private final int PANEL_HEIGHT = SettingsManager.getScaledSize(300);

    private JTextField layerField;
    private transient GameObject targetObject = null;
    private boolean isApplying = false; 

    private JTextField nameField;
    private JTextField xField;
    private JTextField yField;

    private JList<String> scriptsList;
    private DefaultListModel<String> listModel;
    private JButton attachScriptButton;
    private JButton removeScriptButton;
    private JButton addComponentButton;
        private JPanel dynamicPropertiesPanel;

    public PropertiesWindowPanel() {
        initializeUI();
        setupListeners();
        showObject(null);
    }

    private void initializeUI() {
        this.setPreferredSize(new Dimension(PANEL_WIDTH, PANEL_HEIGHT));
        this.setMinimumSize(new Dimension(SettingsManager.getScaledSize(100), PANEL_HEIGHT));
        this.setBackground(Color.DARK_GRAY);
        this.setBorder(BorderFactory.createTitledBorder(
            BorderFactory.createLineBorder(Color.GRAY), "Inspector", 0, 0, null, Color.WHITE
        ));
        this.setLayout(new BorderLayout(10, 10));

        // --- NORTH SECTION (GameObject Base Properties) ---
        JPanel fieldsPanel = new JPanel(new GridLayout(4, 2, 5, 5));
        fieldsPanel.setBackground(Color.DARK_GRAY);

        JLabel nameLabel = new JLabel(" Name:", JLabel.LEFT);
        nameLabel.setForeground(Color.WHITE);
        nameField = new JTextField();
        
        JLabel xLabel = new JLabel(" Position X:", JLabel.LEFT);
        xLabel.setForeground(Color.WHITE);
        xField = new JTextField();
        
        JLabel yLabel = new JLabel(" Position Y:", JLabel.LEFT);
        yLabel.setForeground(Color.WHITE);
        yField = new JTextField();
        
        JLabel layerLabel = new JLabel(" Render Layer (Z-Index):", JLabel.LEFT);
        layerLabel.setForeground(Color.WHITE);
        layerField = new JTextField();
        
        fieldsPanel.add(nameLabel);
        fieldsPanel.add(nameField);
        fieldsPanel.add(xLabel);
        fieldsPanel.add(xField);
        fieldsPanel.add(yLabel);
        fieldsPanel.add(yField);
        fieldsPanel.add(layerLabel);
        fieldsPanel.add(layerField);
        
        this.add(fieldsPanel, BorderLayout.NORTH);

        // --- CENTER SECTION (Scripts List & Dynamic Inspector) ---
        listModel = new DefaultListModel<>();
        scriptsList = new JList<>(listModel);
        scriptsList.setBackground(Color.DARK_GRAY);
        scriptsList.setForeground(Color.WHITE);
        
        JScrollPane listScrollPane = new JScrollPane(scriptsList);
        listScrollPane.getViewport().setBackground(Color.DARK_GRAY);
        listScrollPane.setBorder(BorderFactory.createTitledBorder(
            BorderFactory.createLineBorder(Color.BLUE), "Attached Scripts", 0, 0, null, Color.BLACK
        ));

        // Create the container for dynamically generated fields
        dynamicPropertiesPanel = new JPanel(new GridLayout(0, 2, 5, 5)); 
        dynamicPropertiesPanel.setBackground(Color.DARK_GRAY);
        
        // Wrap the grid in a top-anchored panel so fields don't stretch vertically
        JPanel dynamicPropertiesWrapper = new JPanel(new BorderLayout());
        dynamicPropertiesWrapper.setBackground(Color.DARK_GRAY);
        dynamicPropertiesWrapper.add(dynamicPropertiesPanel, BorderLayout.NORTH);
        
        JScrollPane propertiesScrollPane = new JScrollPane(dynamicPropertiesWrapper);
        propertiesScrollPane.getViewport().setBackground(Color.DARK_GRAY);
        propertiesScrollPane.setBorder(BorderFactory.createTitledBorder(
            BorderFactory.createLineBorder(Color.BLUE), "Component Properties", 0, 0, null, Color.BLACK
        ));

        // Split the view: List on top, properties on bottom
        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, listScrollPane, propertiesScrollPane);
        splitPane.setDividerLocation(SettingsManager.getScaledSize(120));
        splitPane.setBackground(Color.DARK_GRAY);
        
        this.add(splitPane, BorderLayout.CENTER);

        // --- SOUTH SECTION (Buttons) ---
        JPanel buttonPanel = new JPanel(new GridLayout(1, 3, 5, 5));
        buttonPanel.setBackground(Color.DARK_GRAY);
        
        addComponentButton = new JButton("Add Component");
        attachScriptButton = new JButton("Add User Script"); 
        removeScriptButton = new JButton("Remove"); 
        
        buttonPanel.add(addComponentButton);
        buttonPanel.add(attachScriptButton);
        buttonPanel.add(removeScriptButton);
        
        this.add(buttonPanel, BorderLayout.SOUTH);
    }

    private void setupListeners() {
        registerSubmitBehavior(nameField);
        registerSubmitBehavior(xField);
        registerSubmitBehavior(yField);
        registerSubmitBehavior(layerField);

        addComponentButton.addActionListener(e -> handleAddComponent());
        attachScriptButton.addActionListener(e -> handleAttachScript());
        removeScriptButton.addActionListener(e -> handleRemoveScript());
        
        scriptsList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                buildDynamicInspector();
            }
        });
        
        scriptsList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && targetObject != null) { 
                    int index = scriptsList.locationToIndex(e.getPoint());
                    if (index != -1) {
                        ScriptObject script = targetObject.getGameObjectScripts().get(index);
                        String packageName = script.getClass().getPackage() != null ? 
                                             script.getClass().getPackage().getName() : "playerScripts";
                        String scriptName = script.getClass().getSimpleName();
                        
                        try {
                            openScriptInEditor(scriptName, packageName);
                        } catch (Exception ex) {
                            ex.printStackTrace();
                        }
                    }
                }
            }
        });
    }
    
    /**
     * Opens the specified script file using the operating system's default IDE/text editor.
     * Dynamically routes to the correct package directory.
     */
    private void openScriptInEditor(String scriptName, String packageName) {
        String folderPath = "src/" + packageName.replace(".", "/") + "/";
        File scriptFile = new File(folderPath + scriptName + ".java");
        
        if (!scriptFile.exists()) {
            JOptionPane.showMessageDialog(this, 
                "Script file not found: " + scriptFile.getPath(), 
                "File Not Found", JOptionPane.WARNING_MESSAGE);
            return;
        }

        try {
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop desktop = java.awt.Desktop.getDesktop();
                if (desktop.isSupported(java.awt.Desktop.Action.EDIT)) {
                    desktop.edit(scriptFile);
                } else if (desktop.isSupported(java.awt.Desktop.Action.OPEN)) {
                    desktop.open(scriptFile);
                } else {
                    throw new UnsupportedOperationException("File opening not supported by OS.");
                }
            } else {
                JOptionPane.showMessageDialog(this, 
                    "Desktop integration is not supported on this platform.", 
                    "Unsupported Feature", JOptionPane.ERROR_MESSAGE);
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this, 
                "Failed to open script in external editor.", 
                "I/O Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void registerSubmitBehavior(JTextField field) {
        field.addActionListener(e -> applyChanges());
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent evt) {
                applyChanges();
            }
        });
    }

    /**
     * Handles the script attachment workflow, including generation of boilerplate
     * code and runtime compilation/loading.
     */
    private void handleAttachScript() {
        if (targetObject == null) return;

        Object[] options = {"Create New Script", "Add Existing Script", "Cancel"};
        int choice = JOptionPane.showOptionDialog(this,
                "Select script attachment method:",
                "Attach Script",
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                options,
                options[0]);

        if (choice == 0) {
            String rawScriptName = JOptionPane.showInputDialog(this, "Enter script class name:");
            
            if (rawScriptName != null && !rawScriptName.trim().isEmpty()) {
                
                String scriptName = rawScriptName.replaceAll("[^a-zA-Z0-9_]", "_");
                
                if (Character.isDigit(scriptName.charAt(0))) {
                    scriptName = "_" + scriptName;
                }

                File scriptDir = new File("src/userScripts");
                if (!scriptDir.exists()) scriptDir.mkdirs();
                
                File newScriptFile = new File(scriptDir, scriptName + ".java");
                
                try {
                    generateScriptBoilerplate(scriptName, newScriptFile);
                    ScriptObject loadedInstance = compileAndLoadScript(newScriptFile);
                    
                    if (loadedInstance != null) {
                        targetObject.Add_Script(loadedInstance);
                        if (Main.activeScene != null) Main.activeScene.markDirty();
                        showObject(targetObject);
                    }
                } catch (IOException e) {
                    JOptionPane.showMessageDialog(this, "Failed to write script file.", "I/O Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        } else if (choice == 1) {
        	JFileChooser fileChooser = new JFileChooser(new File(System.getProperty("user.dir") + "/src/userScripts"));
            fileChooser.setDialogTitle("Select Existing Script");
            FileNameExtensionFilter filter = new FileNameExtensionFilter("Java Source Files (*.java)", "java");
            fileChooser.setFileFilter(filter);
            
            if (fileChooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                File fileToAttach = fileChooser.getSelectedFile();
                ScriptObject loadedInstance = compileAndLoadScript(fileToAttach);
                
                if (loadedInstance != null) {
                    targetObject.Add_Script(loadedInstance);
                    if (Main.activeScene != null) Main.activeScene.markDirty();
                    showObject(targetObject);
                }
            }
        }
    }

    /**
     * Discards the current script class loader and creates a fresh one.
     * Delegates to {@link main.inspector.ScriptCompiler#reloadClassLoader}.
     */
    public static void reloadScriptClassLoader() {
        main.inspector.ScriptCompiler.reloadClassLoader();
    }

    /**
     * Compiles a Java source file and loads the resulting class.
     * Delegates to {@link main.inspector.ScriptCompiler#compileAndLoad}.
     */
    private ScriptObject compileAndLoadScript(File sourceFile) {
        return main.inspector.ScriptCompiler.compileAndLoad(sourceFile);
    }

    /**
     * Writes standard boilerplate for a new ScriptObject implementation.
     * Delegates to {@link main.inspector.ScriptCompiler#generateScriptBoilerplate}.
     */
    private void generateScriptBoilerplate(String className, File outputFile) throws IOException {
        main.inspector.ScriptCompiler.generateScriptBoilerplate(className, outputFile);
    }

    private void handleRemoveScript() {
        if (targetObject == null) return;
        
        int selectedIndex = scriptsList.getSelectedIndex();
        
        if (selectedIndex != -1) {
            int confirm = JOptionPane.showConfirmDialog(this, 
                "Remove selected script from this GameObject?", 
                "Confirm Removal", JOptionPane.YES_NO_OPTION);
                
            if (confirm == JOptionPane.YES_OPTION) {
                ScriptObject scriptToRemove = targetObject.getGameObjectScripts().get(selectedIndex);
                targetObject.Remove_Script(scriptToRemove);
                if (Main.activeScene != null) Main.activeScene.markDirty();
                showObject(targetObject);
            }
        } else {
            JOptionPane.showMessageDialog(this, 
                "Select a script to remove.", 
                "Selection Required", JOptionPane.WARNING_MESSAGE);
        }
    }
    
    /**
     * Binds a target GameObject to the inspector and populates UI properties.
     * 
     * @param obj The target GameObject, or null to clear the inspector state.
     */
    public void showObject(GameObject obj) {
        this.targetObject = obj;

        if (obj == null) {
            nameField.setText("");
            nameField.setEnabled(false);
            xField.setText("");
            xField.setEnabled(false);
            yField.setText("");
            yField.setEnabled(false);
            layerField.setText("");
            layerField.setEnabled(false);
            
            listModel.clear();
            scriptsList.setEnabled(false);
            addComponentButton.setEnabled(false);
            attachScriptButton.setEnabled(false);
            removeScriptButton.setEnabled(false);
        } else {
            nameField.setEnabled(true); 
            nameField.setText(obj.Get_GameObjectName());
            xField.setEnabled(true);    
            xField.setText(String.valueOf(obj.getGameObject_XPos()));
            yField.setEnabled(true);    
            yField.setText(String.valueOf(obj.getGameObject_YPos()));
            layerField.setEnabled(true);
            layerField.setText(String.valueOf(obj.getRenderLayer()));
            
            scriptsList.setEnabled(true);
            addComponentButton.setEnabled(true);
            attachScriptButton.setEnabled(true);
            removeScriptButton.setEnabled(true);
            
            listModel.clear();
            for (ScriptObject script : obj.getGameObjectScripts()) {
                String cleanScriptName = script.getClass().getSimpleName();
                listModel.addElement(cleanScriptName);
            }
        }
    }

    /**
     * Commits UI input values to the currently bound GameObject.
     * Wraps changes in appropriate Command objects for undo/redo.
     */
    private void applyChanges() {
        if (isApplying || targetObject == null) return; 

        isApplying = true;
        GameObject localTarget = this.targetObject;

        try {
            // --- Name Change ---
            String newName = nameField.getText().trim();
            if (!newName.isEmpty() && !newName.equals(localTarget.Get_GameObjectName()) && Main.activeScene != null) {
                String oldName = localTarget.Get_GameObjectName();
                String resolvedName = newName;
                int index = 1;
                
                while (Main.activeScene.findGameObject(resolvedName) != null) {
                    resolvedName = newName + "[" + index + "]";
                    index++;
                }
                
                if (!resolvedName.equals(newName)) {
                    JOptionPane.showMessageDialog(
                        this,
                        "Name conflict detected. Object renamed to: '" + resolvedName + "'",
                        "Duplicate Name Resolved",
                        JOptionPane.WARNING_MESSAGE
                    );
                }
                
                CommandManager.getInstance().executeCommand(
                    new RenameObjectCommand(localTarget, oldName, resolvedName));
                nameField.setText(resolvedName);
            }

            // --- Position Change ---
            int newX = Integer.parseInt(xField.getText().trim());
            int newY = Integer.parseInt(yField.getText().trim());
            if (newX != localTarget.getGameObject_XPos() || newY != localTarget.getGameObject_YPos()) {
                int oldX = localTarget.getGameObject_XPos();
                int oldY = localTarget.getGameObject_YPos();
                CommandManager.getInstance().executeCommand(
                    new MoveObjectCommand(localTarget, oldX, oldY, newX, newY));
            }

            // --- Layer Change ---
            int newLayer = Integer.parseInt(layerField.getText().trim());
            if (newLayer != localTarget.getRenderLayer()) {
                int oldLayer = localTarget.getRenderLayer();
                CommandManager.getInstance().executeCommand(
                    new ChangeLayerCommand(localTarget, oldLayer, newLayer));
            }

            if (Main.activeScene != null) {
                Main.activeScene.markDirty();
            }
            if (Main.objpl != null) {
                Main.objpl.RefreshList();
            }

        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, 
                "Transform values must be valid integers.", "Validation Error", JOptionPane.ERROR_MESSAGE);
            showObject(localTarget); 
        } finally {
            isApplying = false;
        }
    }
    
    /**
     * Handles the native component attachment workflow.
     * Prevents duplicate components by filtering out types the GameObject already has.
     */
    private void handleAddComponent() {
        if (targetObject == null) return;
        
        String[] allComponents = {
            "UILabelComponent", 
            "UIButtonComponent", 
            "UIChatBoxComponent", 
            "UIShapeComponent",
            "UIColliderComponent",
            "CameraFollowComponent",
            "FollowParentTransform",
            "SpriteComponent",
            "AnimationComponent",
            "TilemapComponent",
            "ParticleEffectComponent",
            "SFXPlayerComponent",
            "MusicPlayerComponent",
            "LightComponent",
            "DayNightCycle",
            "NetworkIdentity",
            "NetworkTransform"
        };
        
        java.util.ArrayList<String> availableOptions = new java.util.ArrayList<>();
        
        for (String compName : allComponents) {
            boolean alreadyAttached = false;
            for (ScriptObject script : targetObject.getGameObjectScripts()) {
                if (script.getClass().getSimpleName().equals(compName)) {
                    alreadyAttached = true;
                    break;
                }
            }
            if (!alreadyAttached) {
                availableOptions.add(compName);
            }
        }
        
        if (availableOptions.isEmpty()) {
            JOptionPane.showMessageDialog(this, 
                "This GameObject already has all available native components attached.", 
                "Components Maxed Out", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        
        String selectedComponent = (String) JOptionPane.showInputDialog(
            this,
            "Select a component to attach:",
            "Add Engine Component",
            JOptionPane.PLAIN_MESSAGE,
            null,
            availableOptions.toArray(),
            availableOptions.get(0)
        );
        
        if (selectedComponent != null) {
            try {
                // Network components live in engine.net package, not components.
                Class<?> clazz;
                if (selectedComponent.equals("NetworkIdentity") || selectedComponent.equals("NetworkTransform")) {
                    clazz = Class.forName("engine.net." + selectedComponent);
                } else {
                    clazz = Class.forName("components." + selectedComponent);
                }
                ScriptObject newComp = (ScriptObject) clazz.getDeclaredConstructor().newInstance();
                
                targetObject.Add_Script(newComp);
                if (Main.activeScene != null) Main.activeScene.markDirty();
                showObject(targetObject); 
                
            } catch (Exception ex) {
                ex.printStackTrace();
                JOptionPane.showMessageDialog(this, 
                    "Failed to instantiate component: " + ex.getMessage(),
                    "Reflection Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }
    
    /**
     * Scans the currently selected ScriptObject and dynamically generates 
     * UI fields for its public, non-transient variables.
     * Also shows Execution Order and Render Order controls.
     */
    private void buildDynamicInspector() {
        dynamicPropertiesPanel.removeAll();
        
        if (targetObject == null || scriptsList.getSelectedIndex() == -1) {
            dynamicPropertiesPanel.revalidate();
            dynamicPropertiesPanel.repaint();
            return;
        }

        ScriptObject selectedScript = targetObject.getGameObjectScripts().get(scriptsList.getSelectedIndex());

        // --- Add Execution Order field ---
        main.inspector.DynamicFieldPanel.addOrderField(dynamicPropertiesPanel,
            "Execution Order", selectedScript.getExecutionOrder(),
            newValue -> {
                try {
                    Field f = selectedScript.getClass().getDeclaredField("executionOrder");
                    f.setAccessible(true);
                    f.setInt(selectedScript, newValue);
                } catch (NoSuchFieldException e) {
                    JOptionPane.showMessageDialog(this,
                        "This script uses the default execution order (0). Override getExecutionOrder() in your script to customize.",
                        "Default Order", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            },
            this::buildDynamicInspector);

        // --- Add Render Order field ---
        main.inspector.DynamicFieldPanel.addOrderField(dynamicPropertiesPanel,
            "Render Order", selectedScript.getRenderOrder(),
            newValue -> {
                try {
                    Field f = selectedScript.getClass().getDeclaredField("renderOrder");
                    f.setAccessible(true);
                    f.setInt(selectedScript, newValue);
                } catch (NoSuchFieldException e) {
                    JOptionPane.showMessageDialog(this,
                        "This script uses the default render order (0). Override getRenderOrder() in your script to customize.",
                        "Default Order", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            },
            this::buildDynamicInspector);

        // --- Animation component controls ---
        if (selectedScript instanceof components.AnimationComponent) {
            components.AnimationComponent animComp = (components.AnimationComponent) selectedScript;
            main.inspector.AnimationComponentInspector.buildControls(dynamicPropertiesPanel, animComp, targetObject);
        }

        // --- Audio component test controls ---
        if (selectedScript instanceof components.SFXPlayerComponent) {
            components.SFXPlayerComponent sfxComp = (components.SFXPlayerComponent) selectedScript;
            JLabel playLabel = new JLabel(" Test Play:");
            playLabel.setForeground(Color.WHITE);
            JButton playBtn = new JButton("Play");
            playBtn.setBackground(new Color(60, 120, 60));
            playBtn.setForeground(Color.WHITE);
            playBtn.setFocusPainted(false);
            playBtn.addActionListener(e -> sfxComp.playNow());
            JButton stopBtn = new JButton("Stop All");
            stopBtn.setBackground(new Color(140, 50, 50));
            stopBtn.setForeground(Color.WHITE);
            stopBtn.setFocusPainted(false);
            stopBtn.addActionListener(e -> AudioManager.stopAllSFX());
            JPanel btnPanel = new JPanel(new GridLayout(1, 2, 4, 0));
            btnPanel.setBackground(Color.DARK_GRAY);
            btnPanel.add(playBtn);
            btnPanel.add(stopBtn);
            dynamicPropertiesPanel.add(playLabel);
            dynamicPropertiesPanel.add(btnPanel);
        }

        if (selectedScript instanceof components.MusicPlayerComponent) {
            components.MusicPlayerComponent musicComp = (components.MusicPlayerComponent) selectedScript;
            JLabel playLabel = new JLabel(" Test Play:");
            playLabel.setForeground(Color.WHITE);

            JPanel btnPanel = new JPanel(new GridLayout(1, 2, 4, 0));
            btnPanel.setBackground(Color.DARK_GRAY);

            JButton playBtn = new JButton("Play");
            playBtn.setBackground(new Color(60, 120, 60));
            playBtn.setForeground(Color.WHITE);
            playBtn.setFocusPainted(false);
            playBtn.addActionListener(e -> musicComp.startMusic());

            JButton stopBtn = new JButton("Stop");
            stopBtn.setBackground(new Color(140, 50, 50));
            stopBtn.setForeground(Color.WHITE);
            stopBtn.setFocusPainted(false);
            stopBtn.addActionListener(e -> musicComp.stopMusic());

            btnPanel.add(playBtn);
            btnPanel.add(stopBtn);
            dynamicPropertiesPanel.add(playLabel);
            dynamicPropertiesPanel.add(btnPanel);
        }

        // --- NetworkIdentity: per-component sync checkboxes ---
        if (selectedScript instanceof engine.net.NetworkIdentity) {
            engine.net.NetworkIdentity netId = (engine.net.NetworkIdentity) selectedScript;
            buildSyncCheckboxes(dynamicPropertiesPanel, netId, targetObject);
        }

        // --- Dynamic fields ---
        main.inspector.DynamicFieldPanel.buildFields(dynamicPropertiesPanel, selectedScript, this::buildDynamicInspector);

        dynamicPropertiesPanel.revalidate();
        dynamicPropertiesPanel.repaint();
    }

    /**
     * Builds per-component sync checkboxes for a NetworkIdentity component.
     * Shows every other component on the same GameObject with a checkbox indicating
     * whether it is server-authoritative (synced=true) or client-local (synced=false).
     * <p>
     * engine.net.* components are always synced and shown as disabled.
     * </p>
     */
    private void buildSyncCheckboxes(javax.swing.JPanel panel,
                                      engine.net.NetworkIdentity netId,
                                      GameObject go) {
        if (go == null) return;

        // Section header
        JLabel header = new JLabel("  Per-Component Sync:", JLabel.LEFT);
        header.setForeground(new Color(100, 200, 255));
        panel.add(header);
        panel.add(new JLabel("")); // spacer

        for (ScriptObject script : go.getGameObjectScripts()) {
            if (script == netId) continue; // skip self

            String className = script.getClass().getName();
            String displayName = script.getClass().getSimpleName();

            // engine.net.* is always synced, show as disabled
            boolean isEngineNet = className.startsWith("engine.net.");
            Boolean override = netId.syncOverrides.get(className);
            // Default: synced=true for everything except engine.net.* which is always synced
            boolean isSynced = isEngineNet || (override != null ? override : true);

            JLabel label = new JLabel("  " + displayName + ":");
            label.setForeground(isEngineNet ? Color.GRAY : Color.WHITE);
            label.setToolTipText(className);

            javax.swing.JCheckBox checkBox = new javax.swing.JCheckBox("Synced", isSynced);
            checkBox.setEnabled(!isEngineNet);
            checkBox.setBackground(Color.DARK_GRAY);
            checkBox.setForeground(isEngineNet ? Color.GRAY : Color.WHITE);

            if (!isEngineNet) {
                final String fqcn = className;
                final boolean oldValue = isSynced;
                checkBox.addActionListener(e -> {
                    boolean newValue = checkBox.isSelected();
                    // Update the syncOverrides map explicitly
                    if (newValue) {
                        // synced = true (or remove to use default)
                        netId.syncOverrides.put(fqcn, true);
                    } else {
                        netId.syncOverrides.put(fqcn, false);
                    }
                    if (Main.activeScene != null) Main.activeScene.markDirty();
                });
            }

            panel.add(label);
            panel.add(checkBox);
        }
    }

}
