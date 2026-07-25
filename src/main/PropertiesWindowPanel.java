package main;

import engine.GameObject;
import engine.ScriptObject;
import engine.commands.ChangeLayerCommand;
import engine.commands.ChangePropertyCommand;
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
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Handles the Inspector UI panel, allowing modification of GameObject properties
 * and management of attached ScriptObjects.
 */
public class PropertiesWindowPanel extends JPanel {

    private final int PANEL_WIDTH = SettingsManager.getScaledSize(200);
    private final int PANEL_HEIGHT = SettingsManager.getScaledSize(300);

    private JTextField layerField;
    private GameObject targetObject = null;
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
                        // Grab the actual script object so we can read its package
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
     * Shared class loader for loading compiled user scripts.
     * Reused across all script attachments to prevent Metaspace leaks.
     */
    private static URLClassLoader scriptClassLoader;
    
    /**
     * Creates or replaces the shared script class loader.
     * The old loader is explicitly closed before replacement to release resources.
     */
    private static URLClassLoader getScriptClassLoader() {
        if (scriptClassLoader == null) {
            try {
                File classesDir = new File("bin");
                scriptClassLoader = new URLClassLoader(new URL[]{classesDir.toURI().toURL()});
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return scriptClassLoader;
    }
    
    /**
     * Discards the current script class loader and creates a fresh one.
     * Call this after recompilation so that subsequent loads pick up new bytecode.
     */
    public static void reloadScriptClassLoader() {
        if (scriptClassLoader != null) {
            try {
                scriptClassLoader.close();
            } catch (IOException e) {
                e.printStackTrace();
            }
            scriptClassLoader = null;
        }
        // Also reload the ScriptObjectAdapter's class loader so scene deserialization
        // picks up fresh classes too.
        engine.ScriptObjectAdapter.reloadClassLoader();
    }

    /**
     * Compiles a Java source file at runtime and loads the resulting class into the JVM.
     * Dependencies and output paths are hardcoded to match the engine's build structure.
     * 
     * @param sourceFile The .java file to compile.
     * @return An instantiated ScriptObject, or null if compilation/loading fails.
     */
    private ScriptObject compileAndLoadScript(File sourceFile) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            ConsolePanel.writeLine("ERROR: JDK is required for runtime compilation. Ensure the engine is running on a JDK, not a JRE.");
            return null;
        }

        String binPath = "bin";
        String classPath = "lib/gson-2.14.0.jar" + File.pathSeparator + binPath;
        
        java.io.ByteArrayOutputStream errStream = new java.io.ByteArrayOutputStream();
        java.io.PrintStream errPrintStream = new java.io.PrintStream(errStream);
        
        int result = compiler.run(null, null, errPrintStream, 
            "-d", binPath, 
            "-cp", classPath, 
            sourceFile.getPath());

        errPrintStream.close();
        String errorOutput = errStream.toString();

        if (result != 0) {
            ConsolePanel.writeLine("FAILED: " + sourceFile.getName());
            ConsolePanel.writeLine(errorOutput);
            return null;
        }

        try {
        	String className = "userScripts." + sourceFile.getName().replace(".java", "");
            
            URLClassLoader classLoader = getScriptClassLoader();
            Class<?> clazz = Class.forName(className, true, classLoader);
            
            if (ScriptObject.class.isAssignableFrom(clazz)) {
                return (ScriptObject) clazz.getDeclaredConstructor().newInstance();
            } else {
                ConsolePanel.writeLine("ERROR: " + sourceFile.getName() + " must implement ScriptObject.");
            }
        } catch (Exception e) {
            ConsolePanel.writeLine("ERROR: Failed to load compiled class " + sourceFile.getName() + ".");
            ConsolePanel.writeLine(e.getMessage());
        }
        
        return null;
    }

    /**
     * Writes standard boilerplate for a new ScriptObject implementation.
     */
    private void generateScriptBoilerplate(String className, File outputFile) throws IOException {
        String template = 
            "package userScripts;\n\n" +
            "import components.UIColliderComponent;\n" +
            "import engine.GameObject;\n" +
            "import engine.ScriptObject;\n" +
            "import java.awt.Graphics2D;\n\n" +
            "public class " + className + " implements ScriptObject {\n\n" +
            "    // Public variables here will automatically appear in the engine's Inspector window!\n" +
            "    public float exampleSpeed = 5.0f;\n\n" +
            "    // Execution order: lower values run first. Override to customize.\n" +
            "    // @Override\n" +
            "    // public int getExecutionOrder() { return 0; }\n" +
            "    // @Override\n" +
            "    // public int getRenderOrder() { return 0; }\n\n" +
            "    @Override\n" +
            "    public void EarlyUpdate(GameObject parent) {\n" +
            "        // Called first each frame. Use for input, camera setup.\n" +
            "    }\n\n" +
            "    @Override\n" +
            "    public void Update(GameObject parent) {\n" + 
            "        // Main gameplay logic. Runs ~60 times a second while playing.\n" +
            "        // Collision-aware movement example:\n" +
            "        //   UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);\n" +
            "        //   if (collider == null || !collider.isOverlapping(parent, otherObject)) {\n" +
            "        //       parent.setGameObject_XPos(parent.getGameObject_XPos() + (int) exampleSpeed);\n" +
            "        //   }\n" +
            "    }\n\n" +
            "    @Override\n" +
            "    public void LateUpdate(GameObject parent) {\n" +
            "        // Called after Update. Use for camera follow, UI positioning.\n" +
            "    }\n\n" +
            "    @Override\n" +
            "    public void FixedUpdate(GameObject parent) {\n" +
            "        // Called at fixed timestep (physics). Currently runs once per frame.\n" +
            "    }\n\n" +
            "    @Override\n" +
            "    public void Render(Graphics2D g2, GameObject parent) {\n" + 
            "        // Custom rendering logic. Sorted by getRenderOrder().\n" +
            "    }\n" +
            "}\n";
        java.nio.file.Files.writeString(outputFile.toPath(), template);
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
            "ParticleEffectComponent"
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
                Class<?> clazz = Class.forName("components." + selectedComponent);
                ScriptObject newComp = (ScriptObject) clazz.getDeclaredConstructor().newInstance();
                
                targetObject.Add_Script(newComp);
                if (Main.activeScene != null) Main.activeScene.markDirty();
                showObject(targetObject); 
                
            } catch (Exception ex) {
                ex.printStackTrace();
                JOptionPane.showMessageDialog(this, 
                    "Failed to instantiate component.", "Reflection Error", JOptionPane.ERROR_MESSAGE);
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

        // --- Add Execution Order field (special handling for interface method) ---
        addOrderField("Execution Order", selectedScript.getExecutionOrder(), 
            newValue -> {
                try {
                    // Use reflection to set the field if it exists, otherwise ignore
                    Field f = selectedScript.getClass().getDeclaredField("executionOrder");
                    f.setAccessible(true);
                    f.setInt(selectedScript, newValue);
                } catch (NoSuchFieldException e) {
                    // Script doesn't have an executionOrder field - it uses the default interface method
                    // We can't change the default, so we'd need the script to override getExecutionOrder()
                    // For now, show a message
                    JOptionPane.showMessageDialog(this, 
                        "This script uses the default execution order (0). Override getExecutionOrder() in your script to customize.",
                        "Default Order", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            });

        // --- Add Render Order field ---
        addOrderField("Render Order", selectedScript.getRenderOrder(),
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
            });

        // ==========================================
        // ANIMATION COMPONENT CONTROLS
        // ==========================================
        if (selectedScript instanceof components.AnimationComponent) {
            components.AnimationComponent animComp = (components.AnimationComponent) selectedScript;

            // Clip selector dropdown
            JLabel clipLabel = new JLabel(" Animation Clip:", JLabel.LEFT);
            clipLabel.setForeground(Color.WHITE);
            String[] clipNames = animComp.getClipNames();
            String[] comboItems = clipNames.length > 0 ? clipNames : new String[]{"(No clips)"};
            JComboBox<String> clipCombo = new JComboBox<>(comboItems);
            clipCombo.setToolTipText("Select the animation clip to play during gameplay (toolbar ▶). Frame animates when the game loop is running.");
            String currClip = animComp.currentClip;
            if (currClip != null && !currClip.isEmpty()) {
                clipCombo.setSelectedItem(currClip);
            } else {
                clipCombo.setSelectedIndex(0);
            }
            clipCombo.addActionListener(e -> {
                String selected = (String) clipCombo.getSelectedItem();
                if (selected != null && !selected.equals("(No clips)")) {
                    animComp.play(selected);
                    // Update the currentClip field text too
                    try {
                        java.lang.reflect.Field f = animComp.getClass().getField("currentClip");
                        f.set(animComp, selected);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                    if (Main.activeScene != null) Main.activeScene.markDirty();
                    buildDynamicInspector();
                }
            });
            dynamicPropertiesPanel.add(clipLabel);
            dynamicPropertiesPanel.add(clipCombo);

            // Play / Stop buttons row
            JPanel animButtonPanel = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.CENTER, 4, 0));
            animButtonPanel.setBackground(Color.DARK_GRAY);

            JButton playBtn = new JButton("Play");
            playBtn.setToolTipText("Resume animation playback. Frames advance during gameplay (toolbar ▶). In edit mode, snaps to frame 0 for preview.");
            playBtn.addActionListener(e -> {
                String selected = (String) clipCombo.getSelectedItem();
                if (selected != null && !selected.equals("(No clips)")) {
                    animComp.play(selected);
                    // Immediately apply frame 0 to SpriteComponent so user sees the first frame
                    components.AnimationComponent.AnimationClip clip = animComp.getClip(selected);
                    if (clip != null && targetObject != null) {
                        components.SpriteComponent sprite = targetObject.GetComponent(components.SpriteComponent.class);
                        if (sprite != null && clip.frameX != null && clip.frameX.length > 0) {
                            sprite.sourceX = clip.frameX[0];
                            sprite.sourceY = clip.frameY[0];
                            sprite.sourceWidth = clip.frameWidth;
                            sprite.sourceHeight = clip.frameHeight;
                        }
                    }
                    if (Main.editorPanel != null) Main.editorPanel.repaint();
                    if (Main.activeScene != null) Main.activeScene.markDirty();
                }
            });

            JButton stopBtn = new JButton("Stop");
            stopBtn.setToolTipText("Pause animation — freezes the current frame. Resume with Play. Only advances during gameplay (toolbar ▶).");
            stopBtn.addActionListener(e -> {
                animComp.stop();
                // Revert to frame 0 of the current clip so it shows the first frame
                String current = animComp.currentClip;
                if (current != null && !current.isEmpty()) {
                    components.AnimationComponent.AnimationClip clip = animComp.getClip(current);
                    if (clip != null && targetObject != null) {
                        components.SpriteComponent sprite = targetObject.GetComponent(components.SpriteComponent.class);
                        if (sprite != null && clip.frameX != null && clip.frameX.length > 0) {
                            sprite.sourceX = clip.frameX[0];
                            sprite.sourceY = clip.frameY[0];
                            sprite.sourceWidth = clip.frameWidth;
                            sprite.sourceHeight = clip.frameHeight;
                        }
                    }
                }
                if (Main.editorPanel != null) Main.editorPanel.repaint();
                if (Main.activeScene != null) Main.activeScene.markDirty();
            });

            JLabel frameInfoLabel = new JLabel("Frame: " + animComp.getCurrentFrameIndex());
            frameInfoLabel.setForeground(Color.CYAN);

            animButtonPanel.add(playBtn);
            animButtonPanel.add(stopBtn);
            animButtonPanel.add(frameInfoLabel);

            // Use a wrapper panel that spans both columns
            JPanel animControlsWrapper = new JPanel(new BorderLayout());
            animControlsWrapper.setBackground(Color.DARK_GRAY);
            animControlsWrapper.add(animButtonPanel, BorderLayout.CENTER);

            // Add a blank label to fill the label column, then the wrapper on the right
            dynamicPropertiesPanel.add(new JLabel(""));
            dynamicPropertiesPanel.add(animControlsWrapper);

        }

        // --- Regular public fields ---
        Field[] fields = selectedScript.getClass().getFields();

        for (Field field : fields) {
            int modifiers = field.getModifiers();
            
            // Exclude static, final, and transient fields (runtime-only data)
            if (Modifier.isTransient(modifiers) || Modifier.isStatic(modifiers) || Modifier.isFinal(modifiers)) {
                continue;
            }

            JLabel fieldLabel = new JLabel(" " + field.getName() + ":", JLabel.LEFT);
            fieldLabel.setForeground(Color.WHITE);

            // Special case: ParticleEffectComponent shape field → dropdown
            if (selectedScript instanceof components.ParticleEffectComponent && field.getName().equals("shape")) {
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
                    if (isApplying) return;
                    try {
                        String selected = (String) shapeCombo.getSelectedItem();
                        field.set(selectedScript, selected != null ? selected : "CIRCLE");
                        if (Main.activeScene != null) Main.activeScene.markDirty();
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                });
                dynamicPropertiesPanel.add(fieldLabel);
                dynamicPropertiesPanel.add(shapeCombo);
                continue;
            }

            // Handle GameObject-typed fields with a dropdown
            if (field.getType() == engine.GameObject.class) {
                JComboBox<String> combo = buildGameObjectDropdown(field, selectedScript);
                dynamicPropertiesPanel.add(fieldLabel);
                dynamicPropertiesPanel.add(combo);
            } 
            // Handle ScriptObject-typed fields (e.g. UILabelComponent) with a dropdown
            // that lists all matching components from every GameObject in the scene
            else if (engine.ScriptObject.class.isAssignableFrom(field.getType())) {
                @SuppressWarnings("unchecked")
                Class<? extends engine.ScriptObject> scriptFieldType = 
                    (Class<? extends engine.ScriptObject>) field.getType();
                JComboBox<String> combo = buildScriptComponentDropdown(field, selectedScript, scriptFieldType);
                dynamicPropertiesPanel.add(fieldLabel);
                dynamicPropertiesPanel.add(combo);
            } else {
                // Special case: texturePath fields get a file-picker button to the textures dir
                if (field.getName().equals("texturePath") && field.getType() == String.class) {
                    JTextField fieldInput = new JTextField();
                    try {
                        Object value = field.get(selectedScript);
                        fieldInput.setText(value != null ? value.toString() : "");
                    } catch (IllegalAccessException e) {
                        continue;
                    }
                    registerDynamicSubmitBehavior(fieldInput, field, selectedScript);
                    
                    JPanel filePickerPanel = new JPanel(new BorderLayout(4, 0));
                    filePickerPanel.setBackground(Color.DARK_GRAY);
                    filePickerPanel.add(fieldInput, BorderLayout.CENTER);
                    
                    JButton browseBtn = new JButton("Browse...");
                    browseBtn.setFont(browseBtn.getFont().deriveFont((float)SettingsManager.getScaledSize(10)));
                    browseBtn.addActionListener(evt -> {
                        JFileChooser chooser = new JFileChooser(SettingsManager.texturesDir);
                        chooser.setDialogTitle("Select Texture");
                        chooser.setFileFilter(new FileNameExtensionFilter(
                            "Image Files (PNG, JPG)", "png", "jpg", "jpeg"));
                        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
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
                    
                    dynamicPropertiesPanel.add(fieldLabel);
                    dynamicPropertiesPanel.add(filePickerPanel);
                // Special case: tilemapFilePath fields get a file-picker button to the tilemaps dir
                } else if (field.getName().equals("tilemapFilePath") && field.getType() == String.class) {
                    JTextField fieldInput = new JTextField();
                    try {
                        Object value = field.get(selectedScript);
                        fieldInput.setText(value != null ? value.toString() : "");
                    } catch (IllegalAccessException e) {
                        continue;
                    }
                    registerDynamicSubmitBehavior(fieldInput, field, selectedScript);
                    
                    JPanel filePickerPanel = new JPanel(new BorderLayout(4, 0));
                    filePickerPanel.setBackground(Color.DARK_GRAY);
                    filePickerPanel.add(fieldInput, BorderLayout.CENTER);
                    
                    JButton browseBtn = new JButton("Browse...");
                    browseBtn.setFont(browseBtn.getFont().deriveFont((float)SettingsManager.getScaledSize(10)));
                    browseBtn.addActionListener(evt -> {
                        JFileChooser chooser = new JFileChooser(SettingsManager.tilemapConfigsDir);
                        chooser.setDialogTitle("Select Tilemap Configuration File");
                        chooser.setFileFilter(new FileNameExtensionFilter(
                            "Tilemap JSON (*.json)", "json"));
                        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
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
                    
                    dynamicPropertiesPanel.add(fieldLabel);
                    dynamicPropertiesPanel.add(filePickerPanel);
                } else if (field.getType() == java.awt.Color.class || isHexColorField(field)) {
                    // Color or hex String field: palette button on left + text field on right
                    JTextField fieldInput = new JTextField();
                    try {
                        Object value = field.get(selectedScript);
                        fieldInput.setText(value != null ? value.toString() : "#FFFFFF");
                    } catch (IllegalAccessException e) {
                        continue;
                    }
                    registerDynamicSubmitBehavior(fieldInput, field, selectedScript);

                    JPanel colorPanel = new JPanel(new BorderLayout(4, 0));
                    colorPanel.setBackground(Color.DARK_GRAY);

                    JButton paletteBtn = buildColorPaletteButton(fieldInput, field, selectedScript);

                    colorPanel.add(paletteBtn, BorderLayout.WEST);
                    colorPanel.add(fieldInput, BorderLayout.CENTER);

                    dynamicPropertiesPanel.add(fieldLabel);
                    dynamicPropertiesPanel.add(colorPanel);
                } else {
                    JTextField fieldInput = new JTextField();
                    try {
                        Object value = field.get(selectedScript);
                        fieldInput.setText(value != null ? value.toString() : "");
                    } catch (IllegalAccessException e) {
                        continue;
                    }
                    registerDynamicSubmitBehavior(fieldInput, field, selectedScript);
                    dynamicPropertiesPanel.add(fieldLabel);
                    dynamicPropertiesPanel.add(fieldInput);
                }
            }
        }

        dynamicPropertiesPanel.revalidate();
        dynamicPropertiesPanel.repaint();
    }

    /**
     * Builds a JComboBox dropdown listing all GameObjects in the active scene
     * and binds it to the given GameObject-typed field.
     */
    private JComboBox<String> buildGameObjectDropdown(Field field, ScriptObject scriptInstance) {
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
            if (isApplying) return;
            isApplying = true;
            try {
                // Capture the old value before changing
                String oldLabel = "";
                try {
                    Object oldVal = field.get(scriptInstance);
                    if (oldVal != null) {
                        oldLabel = findComponentLabel((engine.ScriptObject) oldVal, 
                            Main.activeScene != null ? Main.activeScene.GetGameObjects() : null);
                        if (oldLabel == null) oldLabel = "";
                    }
                } catch (Exception ignored) {}
                
                String selected = (String) combo.getSelectedItem();
                String newLabel = selected != null ? selected : "";
                
                // Skip if nothing changed
                if (oldLabel.equals(newLabel)) return;
                
                if (selected == null || selected.equals("(None)")) {
                    field.set(scriptInstance, null);
                } else if (Main.activeScene != null) {
                    GameObject obj = Main.activeScene.findGameObject(selected);
                    if (obj != null) {
                        field.set(scriptInstance, obj);
                    }
                }
                
                // Mark scene as dirty
                if (Main.activeScene != null) {
                    Main.activeScene.markDirty();
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            } finally {
                isApplying = false;
            }
        });
        
        return combo;
    }
    
    /**
     * Builds a JComboBox dropdown listing all ScriptObject instances of the specified
     * type (e.g. UILabelComponent) found on any GameObject in the active scene.
     * Selecting an entry sets the field reference on the inspected script instance.
     */
    private JComboBox<String> buildScriptComponentDropdown(Field field, ScriptObject scriptInstance, 
            Class<? extends engine.ScriptObject> componentType) {
        java.util.ArrayList<String> entries = new java.util.ArrayList<>();
        entries.add("(None)");
        
        if (Main.activeScene != null) {
            collectAllComponentsOfType(Main.activeScene.GetGameObjects(), componentType, entries);
        }
        
        String[] items = entries.toArray(new String[0]);
        JComboBox<String> combo = new JComboBox<>(items);
        
        // Select the current value
        try {
            engine.ScriptObject current = (engine.ScriptObject) field.get(scriptInstance);
            if (current != null) {
                // Build a label like "PlayerObject:UILabelComponent"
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
            if (isApplying) return;
            isApplying = true;
            try {
                // Capture the old value before changing
                String oldLabel = "";
                try {
                    Object oldVal = field.get(scriptInstance);
                    if (oldVal != null) {
                        oldLabel = findComponentLabel((engine.ScriptObject) oldVal, 
                            Main.activeScene != null ? Main.activeScene.GetGameObjects() : null);
                        if (oldLabel == null) oldLabel = "";
                    }
                } catch (Exception ignored) {}
                
                String selected = (String) combo.getSelectedItem();
                String newLabel = selected != null ? selected : "";
                
                // Skip if nothing changed
                if (oldLabel.equals(newLabel)) return;
                
                if (selected == null || selected.equals("(None)")) {
                    field.set(scriptInstance, null);
                } else if (Main.activeScene != null) {
                    // Parse "GameObjectName:ComponentType" back to find the actual component
                    String objName = selected.substring(0, selected.lastIndexOf(':'));
                    GameObject obj = Main.activeScene.findGameObject(objName);
                    if (obj != null) {
                        engine.ScriptObject comp = obj.GetComponent(componentType);
                        field.set(scriptInstance, comp);
                    }
                }
                
                // Mark scene as dirty
                if (Main.activeScene != null) {
                    Main.activeScene.markDirty();
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            } finally {
                isApplying = false;
            }
        });
        
        return combo;
    }
    
    /**
     * Recursively scans all GameObjects in the hierarchy and collects display labels
     * for every component that is assignable to the given type.
     * Labels are formatted as "GameObjectName:ComponentType".
     */
    private void collectAllComponentsOfType(java.util.ArrayList<GameObject> objects,
            Class<? extends engine.ScriptObject> componentType, java.util.ArrayList<String> entries) {
        if (objects == null) return;
        for (GameObject obj : objects) {
            for (engine.ScriptObject script : obj.getGameObjectScripts()) {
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
    private String findComponentLabel(engine.ScriptObject target, java.util.ArrayList<GameObject> objects) {
        if (objects == null) return null;
        for (GameObject obj : objects) {
            for (engine.ScriptObject script : obj.getGameObjectScripts()) {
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
    private void collectAllNames(java.util.ArrayList<GameObject> objects, java.util.ArrayList<String> names) {
        for (GameObject obj : objects) {
            names.add(obj.Get_GameObjectName());
            collectAllNames(obj.getChildren(), names);
        }
    }
    
    /**
     * Adds a labeled integer field for execution/render order with a change listener.
     */
    private void addOrderField(String labelText, int currentValue, java.util.function.IntConsumer onChange) {
        JLabel label = new JLabel(" " + labelText + ":", JLabel.LEFT);
        label.setForeground(Color.WHITE);
        
        JTextField input = new JTextField(String.valueOf(currentValue));
        input.setToolTipText("Lower values execute/render first. Negative = earlier, Positive = later.");
        
        input.addActionListener(e -> {
            try {
                int newValue = Integer.parseInt(input.getText().trim());
                onChange.accept(newValue);
                // Refresh to show updated value
                buildDynamicInspector();
            } catch (NumberFormatException ex) {
                input.setText(String.valueOf(currentValue)); // Revert on invalid input
            }
        });
        
        input.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent evt) {
                try {
                    int newValue = Integer.parseInt(input.getText().trim());
                    onChange.accept(newValue);
                    buildDynamicInspector();
                } catch (NumberFormatException ex) {
                    input.setText(String.valueOf(currentValue));
                }
            }
        });

        dynamicPropertiesPanel.add(label);
        dynamicPropertiesPanel.add(input);
    }

    /**
     * Binds input validation and saving logic to dynamically generated text fields.
     */
    private void registerDynamicSubmitBehavior(JTextField fieldInput, Field field, ScriptObject scriptInstance) {
        java.awt.event.ActionListener saveAction = e -> applyDynamicChange(fieldInput, field, scriptInstance);
        
        fieldInput.addActionListener(saveAction);
        fieldInput.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent evt) {
                applyDynamicChange(fieldInput, field, scriptInstance);
            }
        });
    }

    /**
     * Updates the specific instance variable inside the target script component 
     * based on the text field's input.
     */
    private void applyDynamicChange(JTextField fieldInput, Field field, ScriptObject scriptInstance) {
        if (isApplying) return;
        isApplying = true;
        
        try {
            String newText = fieldInput.getText();
            String oldText = "";
            try {
                Object val = field.get(scriptInstance);
                oldText = val != null ? val.toString() : "";
            } catch (Exception ignored) {}
            
            // Only create command if the value actually changed
            if (oldText.equals(newText)) return;
            
            Class<?> type = field.getType();
            
            // Cast string input to the appropriate field type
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
            } else if (type == java.awt.Color.class) {
                field.set(scriptInstance, parseColorText(newText));
            }
            
            // Create undoable command for this property change
            CommandManager.getInstance().executeCommand(
                new ChangePropertyCommand(scriptInstance, field.getName(), oldText, newText));
            
            // Mark scene as dirty since a component property changed
            if (Main.activeScene != null) {
                Main.activeScene.markDirty();
            }
            
            // Repaint editor panel to show immediate visual updates if necessary
            if (Main.editorPanel != null) {
                Main.editorPanel.repaint();
            }
            
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, 
                "Invalid data type for field: " + field.getName(), "Validation Error", JOptionPane.ERROR_MESSAGE);
            
            // Revert field UI text on failure
            try {
                Object val = field.get(scriptInstance);
                fieldInput.setText(val != null ? val.toString() : "");
            } catch (Exception ignored) {}
        } finally {
            isApplying = false;
        }
    }

    /**
     * Returns true if the field is a String-typed color field
     * (hexColor, bgHexColor, textHexColor).
     */
    private static boolean isHexColorField(Field field) {
        if (field.getType() != String.class) return false;
        String name = field.getName();
        return name.equals("hexColor") || name.equals("bgHexColor") || name.equals("textHexColor");
    }

    /**
     * Builds a button that opens a popup color palette with preset swatches.
     * Clicking a swatch fills the field and commits immediately.
     * Includes a "More..." button to open the full JColorChooser.
     */
    private JButton buildColorPaletteButton(JTextField fieldInput, Field field, ScriptObject scriptInstance) {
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
            java.awt.Color[] swatches = {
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

            for (java.awt.Color swatch : swatches) {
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
                            // Close the popup via the JPopupMenu reference, not window ancestor
                            javax.swing.JPopupMenu popupMenu = (javax.swing.JPopupMenu) 
                                javax.swing.SwingUtilities.getAncestorOfClass(javax.swing.JPopupMenu.class, swatchPanel);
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
                    java.awt.Color current = getCurrentColor(field, scriptInstance);
                    java.awt.Color chosen = javax.swing.JColorChooser.showDialog(
                        paletteBtn, "Choose " + field.getName(), current);
                    if (chosen != null) {
                        applyColor(fieldInput, field, scriptInstance, chosen, paletteBtn);
                    }
                    // Close the popup via the JPopupMenu reference
                    javax.swing.JPopupMenu popupMenu = (javax.swing.JPopupMenu) 
                        javax.swing.SwingUtilities.getAncestorOfClass(javax.swing.JPopupMenu.class, bottomPanel);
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
            javax.swing.JPopupMenu popup = new javax.swing.JPopupMenu();
            popup.setLayout(new BorderLayout());
            popup.add(content);
            popup.show(paletteBtn, 0, paletteBtn.getHeight());
        });

        return paletteBtn;
    }

    /**
     * Reads the current color value from the field (works for both Color and hex String fields).
     */
    private java.awt.Color getCurrentColor(Field field, ScriptObject scriptInstance) {
        try {
            Object val = field.get(scriptInstance);
            if (val instanceof java.awt.Color) {
                return (java.awt.Color) val;
            } else if (val instanceof String) {
                return parseColorText((String) val);
            }
        } catch (Exception ignored) {}
        return java.awt.Color.WHITE;
    }

    /**
     * Applies a selected color to the field (handles both Color and hex String fields)
     * and updates the UI.
     */
    private void applyColor(JTextField fieldInput, Field field, ScriptObject scriptInstance,
                            java.awt.Color color, JButton paletteBtn) {
        paletteBtn.setBackground(color);
        String hex = colorToHex(color);
        fieldInput.setText(hex);
        try {
            Class<?> type = field.getType();
            if (type == java.awt.Color.class) {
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

    /**
     * Converts a Color to a hex string for display in the inspector.
     */
    private static String colorToHex(java.awt.Color color) {
        if (color == null) return "#FFFFFF";
        return String.format("#%02X%02X%02X", color.getRed(), color.getGreen(), color.getBlue());
    }

    /**
     * Parses a color string to a Color object.
     * Supports three formats:
     * <ul>
     *   <li>{@code java.awt.Color[r=255,g=255,b=255]} — full toString() format</li>
     *   <li>{@code [r=255,g=255,b=255]} — abbreviated bracket format</li>
     *   <li>{@code #RRGGBB} or {@code #AARRGGBB} — hex format (with or without #)</li>
     * </ul>
     * Returns white on parse failure.
     */
    private static java.awt.Color parseColorText(String text) {
        if (text == null || text.isBlank()) return java.awt.Color.WHITE;
        String cleaned = text.trim();

        // Format 1: java.awt.Color[r=255,g=255,b=255]
        if (cleaned.startsWith("java.awt.Color[r=") || cleaned.startsWith("[r=")) {
            try {
                // Extract just the r,g,b [,a] portion
                String inner;
                if (cleaned.startsWith("java.awt.Color[")) {
                    inner = cleaned.substring("java.awt.Color[".length());
                } else {
                    inner = cleaned.substring(1); // strip leading [
                }
                if (inner.endsWith("]")) {
                    inner = inner.substring(0, inner.length() - 1);
                }
                String[] parts = inner.split(",");
                int r = 0, g = 0, b = 0, a = 255;
                for (String part : parts) {
                    part = part.trim();
                    if (part.startsWith("r=")) r = Integer.parseInt(part.substring(2));
                    else if (part.startsWith("g=")) g = Integer.parseInt(part.substring(2));
                    else if (part.startsWith("b=")) b = Integer.parseInt(part.substring(2));
                    else if (part.startsWith("a=")) a = Integer.parseInt(part.substring(2));
                }
                return new java.awt.Color(r, g, b, a);
            } catch (Exception e) {
                // Fall through to hex parsing
            }
        }

        // Format 2: hex (#RRGGBB or #AARRGGBB, with or without #)
        return parseHexColor(cleaned);
    }

    /**
     * Parses a hex color string (e.g. "#FF0000", "FF0000") to a Color.
     * Returns white on parse failure.
     */
    private static java.awt.Color parseHexColor(String hex) {
        if (hex == null || hex.isBlank()) return java.awt.Color.WHITE;
        String cleaned = hex.trim();
        if (!cleaned.startsWith("#")) {
            cleaned = "#" + cleaned;
        }
        try {
            return java.awt.Color.decode(cleaned);
        } catch (NumberFormatException e) {
            return java.awt.Color.WHITE;
        }
    }
}
