package main;

import engine.EditorHooks;
import java.io.File;

import engine.GameObject;
import engine.Scene;
import engine.SceneListener;
import engine.commands.CommandManager;
import engine.commands.CutCommand;
import engine.commands.DuplicateObjectCommand;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;

public class Main {
    public static Scene activeScene = new Scene();
    public static ObjectPanel objpl = new ObjectPanel();
    public static PropertiesWindowPanel pwp = new PropertiesWindowPanel();
    
    // Clipboard for cut/copy/paste
    public static GameObject clipboardObject = null;
    
    private static JFrame window;
    private static GamePanel gp;
    private static FileSystemPanel fspl;
    private static JPanel parentPanel;
    public static EditorPanel editorPanel;
    private static JTabbedPane viewportTabs;

    /**
     * Returns the editor's main window frame.
     * Used by editor dialogs (e.g. Asset Manager) that need an owner frame.
     */
    public static JFrame getEditorFrame() {
        return window;
    }
    
    /** Engine-wide collision system with spatial grid partitioning. */
    private static final engine.CollisionSystem collisionSystem = new engine.CollisionSystem();

    /**
     * Returns the engine-wide collision system.
     * Used by components and scripts to register colliders each frame.
     */
    public static engine.CollisionSystem getCollisionSystem() {
        return collisionSystem;
    }

    /**
     * Sets the active scene and syncs it to {@link engine.EngineContext}.
     * <p>
     * This is the ONLY way to reassign the active scene. It ensures
     * {@code EngineContext} always has the correct scene reference, so
     * every script (user or native) that resolves via
     * {@code EngineContext.getActiveScene()} sees the current scene.
     * </p>
     * <p>
     * Call this instead of directly assigning {@code activeScene = ...}.
     * </p>
     */
    public static void setActiveScene(Scene scene) {
        activeScene = scene;
        engine.EngineContext.initialize(collisionSystem, scene);
    }

    /** The outer vertical split pane containing the viewport+side panels and the file system at bottom. */
    private static JSplitPane verticalSplit;
    /** The horizontal split pane containing the object panel and the center column. */
    private static JSplitPane leftSplit;
    /** The horizontal split pane containing the center column and the properties panel. */
    private static JSplitPane rightSplit;
    
    public static void main(String[] args) {
        // Check for --test / --headless flags for CLI test mode
        boolean testMode = false;
        boolean headless = false;
        for (String arg : args) {
            if ("--test".equals(arg) || "--tests".equals(arg)) {
                testMode = true;
            }
            if ("--headless".equals(arg) || "--no-gui".equals(arg)) {
                headless = true;
            }
        }

        if (testMode || headless) {
            // Run automated tests and exit
            int exitCode = 0;
            try {
                // Capture any leftover filter argument after --filter
                String filterArg = null;
                for (int i = 0; i < args.length; i++) {
                    if ("--filter".equals(args[i]) && i + 1 < args.length) {
                        filterArg = args[i + 1];
                        break;
                    }
                }

                // We need the testScripts package compiled in the classpath.
                // Invoke TestRunner.main directly via reflection to avoid
                // compile-time dependency in the main source tree.
                try {
                    Class<?> runnerClass = Class.forName("testScripts.TestRunner");
                    java.lang.reflect.Method mainMethod = runnerClass.getMethod("main", String[].class);
                    String[] runnerArgs = filterArg != null ? new String[]{"--filter", filterArg} : new String[0];
                    mainMethod.invoke(null, (Object) runnerArgs);
                } catch (ClassNotFoundException e) {
                    System.err.println("ERROR: TestRunner class not found.");
                    System.err.println("Make sure testScripts/ is compiled and in the classpath.");
                    exitCode = 1;
                } catch (Exception e) {
                    System.err.println("ERROR: Failed to run tests: " + e.getMessage());
                    e.printStackTrace();
                    exitCode = 1;
                }
            } catch (Exception e) {
                System.err.println("ERROR: " + e.getMessage());
                e.printStackTrace();
                exitCode = 1;
            }
            System.exit(exitCode);
            return;
        }

        // Normal GUI mode
        // Mark this JVM as the editor BEFORE any component can query it.
        // Components use EditorHooks.isEditorActive() (not Main.getViewportTabs())
        // so a fresh-JVM standalone client never triggers Main class init,
        // which deadlocks against Swing's AWTTreeLock (white window on Open Client).
        EditorHooks.setEditorActive(true);
        engine.EngineLog.setSink(ConsolePanel::writeLine);

        SettingsManager.loadSettings();
        engine.assets.AssetDatabase.ensureDirectories();
        engine.assets.AssetDatabase.forceRefresh();
        SettingsManager.applySettings(
            SettingsManager.windowWidth, 
            SettingsManager.windowHeight, 
            SettingsManager.globalScale, 
            SettingsManager.baseFontSize, 
            SettingsManager.isMaximized, 
            null 
        );

        SwingUtilities.invokeLater(() -> {
            initializeWindow();
            initializePanels();
            setupMenuBar();
            finalizeWindow();
            // Expose the editor's collision system and active scene to the
            // engine layer so every script (user or native) can resolve them
            // via EngineContext instead of coupling to this class.
            engine.EngineContext.initialize(collisionSystem, activeScene);
        });
    }
    
    // ==========================================
    // SETUP METHODS
    // ==========================================

    private static void initializeWindow() {
        window = new JFrame("Rimach Engine");
        window.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        window.setResizable(true); 
        window.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent windowEvent) {
                // Check if scene has unsaved changes or no file path
                if (activeScene.isDirty() || activeScene.getFilePath() == null) {
                    int choice = JOptionPane.showConfirmDialog(
                        window,
                        "Save current scene before exiting?",
                        "Save Scene",
                        JOptionPane.YES_NO_CANCEL_OPTION
                    );
                    if (choice == JOptionPane.CANCEL_OPTION) return;
                    if (choice == JOptionPane.YES_OPTION) {
                        saveSceneAction();
                        // If user cancelled the save dialog, filePath will still be null
                        if (activeScene.getFilePath() == null) return;
                    }
                }
                SettingsManager.saveSettings();
                System.exit(0);
            }
        });
    }
    
    private static void initializePanels() {
        gp = new GamePanel();
        fspl = new FileSystemPanel();
        pwp = new PropertiesWindowPanel();
        editorPanel = new EditorPanel();
        
        // Wire the editor refresh callback into the engine's Scene
        // so hierarchy mutations (Add/Remove/Clear) can trigger editor repaints
        // without the engine layer holding a direct reference to editor classes.
        activeScene.setEditorRefreshCallback(() -> {
            editorPanel.markDirty();
        });

        activeScene.addListener(new SceneListener() {
            @Override
            public void onHierarchyChanged() {
                objpl.RefreshList();
                editorPanel.markDirty();
                editorPanel.repaint();
            }
        });
        
        setViewportTabs(new JTabbedPane());
        getViewportTabs().addTab("Scene Editor", editorPanel);
        getViewportTabs().addTab("Game Preview", gp);
        getViewportTabs().addTab("Console", ConsolePanel.getInstance());
        EditorHooks.setViewportTabSupplier(() -> getViewportTabs().getSelectedIndex());
        
        getViewportTabs().addChangeListener(e -> {
            if (getViewportTabs().getSelectedComponent() == editorPanel) {
                editorPanel.repaint();
            } else if (getViewportTabs().getSelectedComponent() == gp) {
                gp.requestFocusInWindow();
            }
        });

        parentPanel = new JPanel();
        parentPanel.setLayout(new BorderLayout());

        // --- BUILD RESIZABLE SPLIT PANE HIERARCHY ---
        // Layout:
        //   Outer = vertical split: [horizontal panel (left+center+right)]  |  [FileSystemPanel (bottom)]
        //   Horizontal panel = horizontal split: [ObjectPanel]  |  [center = leftSplit + rightSplit]
        //   Center = horizontal split: [viewportTabs]  |  [PropertiesWindowPanel]
        //
        // All dividers are set as percentages so they scale proportionally on resize.
        // Side panels get ~16% of width each, file system gets ~25% of height.
        
        // Center panel: viewport tabs + properties (right)
        rightSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, getViewportTabs(), pwp);
        rightSplit.setResizeWeight(1.0); // When resizing, viewport claims all extra space
        rightSplit.setOneTouchExpandable(true);
        rightSplit.setBorder(null);
        rightSplit.setDividerSize(6);
        
        // Left panel: object panel + rightSplit (center column)
        leftSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, objpl, rightSplit);
        leftSplit.setResizeWeight(0.0); // When resizing, left panel keeps its size, center column absorbs
        leftSplit.setOneTouchExpandable(true);
        leftSplit.setBorder(null);
        leftSplit.setDividerSize(6);
        
        // Outer panel: horizontal panel (left+center+right) + file system (bottom)
        verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, leftSplit, fspl);
        verticalSplit.setResizeWeight(0.75); // 75% of extra height goes to top, 25% to bottom — preserves 75/25 ratio
        verticalSplit.setOneTouchExpandable(true);
        verticalSplit.setBorder(null);
        verticalSplit.setDividerSize(6);
        
        parentPanel.add(verticalSplit, BorderLayout.CENTER);
        parentPanel.add(gp.getEditorToolbar(), BorderLayout.NORTH);
    }
    
    private static void setupMenuBar() {
        JMenuBar menuBar = new JMenuBar();
        JMenu fileMenu = new JMenu("File");
        
        // --- Save Scene (With Ctrl+S accelerator) ---
        JMenuItem saveItem = new JMenuItem("Save Scene");
        saveItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_S, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        
        // --- Save Scene As... ---
        JMenuItem saveAsItem = new JMenuItem("Save Scene As...");
        
        // --- Open Scene (With Ctrl+O accelerator) ---
        JMenuItem openItem = new JMenuItem("Open Scene");
        openItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_O, java.awt.event.InputEvent.CTRL_DOWN_MASK));
            
        JMenuItem closeItem = new JMenuItem("Close");

        JMenuItem preferencesItem = new JMenuItem("Preferences...");
        preferencesItem.addActionListener((ActionEvent e) -> {
            openPreferencesDialog(window); // See Step 3
        });
        
        JMenuItem exportItem = new JMenuItem("Export Project...");
        exportItem.addActionListener((ActionEvent e) -> {
            ExportDialog.open(window);
        });
        
        
        saveItem.addActionListener(e -> saveSceneAction());
        saveAsItem.addActionListener(e -> saveSceneAsAction());
        openItem.addActionListener(e -> openSceneAction());
        closeItem.addActionListener(e -> System.exit(0));

        fileMenu.add(openItem);
        fileMenu.addSeparator();
        fileMenu.add(saveItem);
        fileMenu.add(saveAsItem);
        fileMenu.addSeparator();
        fileMenu.add(closeItem);
        fileMenu.addSeparator();
        fileMenu.add(preferencesItem);
        fileMenu.add(exportItem);
        
        menuBar.add(fileMenu);
        
        // --- Tools Menu ---
        JMenu toolsMenu = new JMenu("Tools");
        
        JMenuItem spriteSheetEditorItem = new JMenuItem("Sprite Sheet Editor...");
        spriteSheetEditorItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_T, java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        spriteSheetEditorItem.addActionListener(e -> SpriteSheetEditorDialog.open(window));
        
        toolsMenu.add(spriteSheetEditorItem);
        
        JMenuItem tilemapEditorItem = new JMenuItem("Tilemap Editor...");
        tilemapEditorItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_T, java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK | java.awt.event.InputEvent.ALT_DOWN_MASK));
        tilemapEditorItem.addActionListener(e -> TilemapEditorDialog.open(window));
        
        toolsMenu.add(tilemapEditorItem);
        
        JMenuItem assetManagerItem = new JMenuItem("Asset Manager...");
        assetManagerItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_A, java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK | java.awt.event.InputEvent.ALT_DOWN_MASK));
        assetManagerItem.addActionListener(e -> AssetManagerDialog.open(window));
        
        toolsMenu.addSeparator();
        toolsMenu.add(assetManagerItem);
        
        menuBar.add(toolsMenu);
        
        // --- Edit Menu ---
        JMenu editMenu = new JMenu("Edit");
        
        JMenuItem copyItem = new JMenuItem("Copy");
        copyItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_C, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        copyItem.addActionListener(e -> copySelectedObject());
        
        JMenuItem cutItem = new JMenuItem("Cut");
        cutItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_X, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        cutItem.addActionListener(e -> cutSelectedObject());
        
        JMenuItem pasteItem = new JMenuItem("Paste as Child");
        pasteItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_V, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        pasteItem.addActionListener(e -> pasteAsChild());
        
        JMenuItem pasteSiblingItem = new JMenuItem("Paste as Sibling");
        pasteSiblingItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_V, java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        pasteSiblingItem.addActionListener(e -> pasteAsSibling());
        
        JMenuItem duplicateItem = new JMenuItem("Duplicate");
        duplicateItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_D, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        duplicateItem.addActionListener(e -> duplicateSelectedObject());
        
        editMenu.add(copyItem);
        editMenu.add(cutItem);
        editMenu.addSeparator();
        editMenu.add(pasteItem);
        editMenu.add(pasteSiblingItem);
        editMenu.addSeparator();
        editMenu.add(duplicateItem);
        
        menuBar.add(editMenu);
        
        window.setJMenuBar(menuBar);
    }
    
    private static void setupUndoRedoShortcuts() {
        // Register global keyboard shortcuts for Ctrl+Z (Undo) and Ctrl+Y (Redo)
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() == KeyEvent.KEY_PRESSED && (e.getModifiersEx() & KeyEvent.CTRL_DOWN_MASK) != 0) {
                // If the focus is on a text input field, let the clipboard shortcuts
                // (Ctrl+C/V/X) pass through normally instead of intercepting them.
                Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
                if (focusOwner instanceof javax.swing.text.JTextComponent) {
                    // Only intercept Ctrl+Z/Y for undo/redo even when in a text field
                    if (e.getKeyCode() == KeyEvent.VK_Z) {
                        CommandManager.getInstance().undo();
                        return true;
                    } else if (e.getKeyCode() == KeyEvent.VK_Y) {
                        CommandManager.getInstance().redo();
                        return true;
                    }
                    // Let all other clipboard shortcuts pass to the text field
                    return false;
                }
                
                if (e.getKeyCode() == KeyEvent.VK_Z) {
                    CommandManager.getInstance().undo();
                    return true;
                } else if (e.getKeyCode() == KeyEvent.VK_Y) {
                    CommandManager.getInstance().redo();
                    return true;
                } else if (e.getKeyCode() == KeyEvent.VK_D) {
                    duplicateSelectedObject();
                    return true;
                } else if (e.getKeyCode() == KeyEvent.VK_X) {
                    cutSelectedObject();
                    return true;
                } else if (e.getKeyCode() == KeyEvent.VK_C) {
                    copySelectedObject();
                    return true;
                } else if (e.getKeyCode() == KeyEvent.VK_V) {
                    if ((e.getModifiersEx() & KeyEvent.SHIFT_DOWN_MASK) != 0) {
                        pasteAsSibling();
                    } else {
                        pasteAsChild();
                    }
                    return true;
                }
            }
            return false;
        });
    }
    
    private static void finalizeWindow() {
        window.add(parentPanel);
        gp.AddLabelToScreen("Welcome to Rimach Engine", BorderLayout.NORTH);
        
        setupUndoRedoShortcuts();
        
        // Wire up the CommandManager log callback to the ConsolePanel
        CommandManager.getInstance().setLogCallback(message -> 
            javax.swing.SwingUtilities.invokeLater(() -> ConsolePanel.writeLine(message)));
        
        SettingsManager.applySettings(
                SettingsManager.windowWidth, 
                SettingsManager.windowHeight, 
                SettingsManager.globalScale, 
                SettingsManager.baseFontSize, 
                SettingsManager.isMaximized, 
                window
            );
        
        window.pack();
        
        // Set initial split pane divider positions as proportions of the total size.
        // Side panels (ObjectPanel + PropertiesPanel) each get ~16% of width.
        // File system panel gets ~25% of height.
        // The window.resizeWeight settings handle redistributing on subsequent resizes.
        SwingUtilities.invokeLater(() -> {
            leftSplit.setDividerLocation(0.16);  // ObjectPanel = 16% of total width
            rightSplit.setDividerLocation(0.84);  // PropertiesPanel starts at 84% (16% from right edge)
            verticalSplit.setDividerLocation(0.75); // 75% to viewports, 25% to file system
        });
        
        // No ComponentListener needed — the resizeWeight settings on each split pane
        // handle proportional redistribution automatically when the window is resized:
        //   - leftSplit.resizeWeight=0.0 → ObjectPanel keeps its size, center absorbs
        //   - rightSplit.resizeWeight=1.0 → PropertiesPanel keeps its size, viewport absorbs
        //   - verticalSplit.resizeWeight=0.75 → 75% of extra height to viewports, 25% to file system
        // Users can also manually drag dividers without the system fighting them.
        
        window.setLocationRelativeTo(null);
        window.setVisible(true);
    }

    // ==========================================
    // ACTION METHODS
    // ==========================================

    public static void saveSceneAction() {
        if (activeScene.getFilePath() != null) {
            activeScene.saveScene(activeScene.getFilePath());
            System.out.println("Quick Saved: " + activeScene.getFilePath());
        } else {
            saveSceneAsAction();
        }
    }
    
    public static void saveSceneAsAction() {
        JFileChooser fileChooser = new JFileChooser(System.getProperty("user.dir"));
        fileChooser.setDialogTitle("Select Where to Save Scene");
        
        fileChooser.setFileFilter(new javax.swing.filechooser.FileFilter() {
            public boolean accept(File f) {
                return f.isDirectory() || f.getName().endsWith("_scene.json");
            }
            public String getDescription() {
                return "Scene Files (*_scene.json)";
            }
        });

        if (fileChooser.showSaveDialog(window) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = fileChooser.getSelectedFile();
            String path = selectedFile.getAbsolutePath();
            
            if (!path.endsWith("_scene.json")) {
                if (path.endsWith(".json")) {
                    path = path.substring(0, path.lastIndexOf(".json")) + "_scene.json";
                } else {
                    path = path + "_scene.json";
                }
            }
            
            activeScene.saveScene(path);
            JOptionPane.showMessageDialog(window, "Scene saved successfully as:\n" + new File(path).getName());
        }
    }

    public static void openSceneAction() {
        JFileChooser fileChooser = new JFileChooser(System.getProperty("user.dir"));
        fileChooser.setFileFilter(new javax.swing.filechooser.FileFilter() {
            public boolean accept(File f) {
                return f.isDirectory() || f.getName().endsWith("_scene.json");
            }
            public String getDescription() {
                return "Scene Files (*_scene.json)";
            }
        });

        if (fileChooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = fileChooser.getSelectedFile();
            
            if (selectedFile.getName().endsWith("_scene.json")) {
                Scene loadedScene = Scene.loadScene(selectedFile.getAbsolutePath());
                
                if (loadedScene != null) 
                {
                    setActiveScene(loadedScene);
                    
                    // Wire the editor refresh callback
                    activeScene.setEditorRefreshCallback(() -> editorPanel.markDirty());
                    
                    // Clear undo/redo history when loading a new scene
                    CommandManager.getInstance().clear();
                    
                    // Mark editor as dirty so it rebuilds the flat list
                    editorPanel.markDirty();
                    
                    activeScene.addListener(new SceneListener() {
                        @Override
                        public void onHierarchyChanged() {
                            objpl.RefreshList();
                            editorPanel.markDirty();
                            editorPanel.repaint();
                        }
                    });
                    
                    objpl.RefreshList();
                    pwp.showObject(null); 
                    JOptionPane.showMessageDialog(window, "Scene Loaded successfully!");
                }
                else 
                {
                    JOptionPane.showMessageDialog(window, "Failed to load scene data.", "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }
    }

    /**
     * Loads a scene from the given file path and refreshes the entire UI.
     * Called when the user double‑clicks a scene file in the file browser.
     *
     * @param filePath Absolute path to the _scene.json file.
     */
    public static void loadSceneFromFile(String filePath) {
        Scene loadedScene = Scene.loadScene(filePath);
        if (loadedScene != null) {
            // Clear undo/redo history when loading a new scene
            CommandManager.getInstance().clear();
            
            // Replace the active scene
            setActiveScene(loadedScene);
            
            // Wire the editor refresh callback
            activeScene.setEditorRefreshCallback(() -> editorPanel.markDirty());
            
            // Mark editor as dirty so it rebuilds the flat list
            editorPanel.markDirty();

            // Re‑attach the hierarchy listener to keep the tree in sync
            activeScene.addListener(new SceneListener() {
                @Override
                public void onHierarchyChanged() {
                    objpl.RefreshList();
                    editorPanel.markDirty();
                    editorPanel.repaint();
                }
            });

            // Refresh the object tree and clear the inspector
            objpl.RefreshList();
            pwp.showObject(null);

            // Update the window title to reflect the loaded scene name
            window.setTitle("Rimach Engine - " + activeScene.getName());

            System.out.println("Scene loaded: " + filePath);
        } else {
            // Inform the user that loading failed
            JOptionPane.showMessageDialog(window,
                    "Failed to load scene from:\n" + filePath,
                    "Load Error",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    public static JTabbedPane getViewportTabs() {
		return viewportTabs;
	}

    public static void setViewportTabs(JTabbedPane viewportTabs) {
		Main.viewportTabs = viewportTabs;
	}

    public static GamePanel getGamePanel() {
        return gp;
    }
    
    /**
     * Duplicates the currently selected GameObject and places the copy
     * at a +50,+50 offset. Called from Ctrl+D or the context menu.
     */
    public static void duplicateSelectedObject() {
        if (activeScene == null) return;
        GameObject selected = activeScene.getSelectedObject();
        if (selected == null) return;
        
        DuplicateObjectCommand cmd = new DuplicateObjectCommand(activeScene, selected, 50, 50);
        CommandManager.getInstance().executeCommand(cmd);
        
        // Refresh the UI to show the newly duplicated object as selected
        objpl.RefreshList();
        pwp.showObject(activeScene.getSelectedObject());
    }
    
    /**
     * Cuts the currently selected GameObject (removes it and stores in clipboard).
     * Uses CutCommand so the operation is undoable.
     */
    public static void cutSelectedObject() {
        if (activeScene == null) return;
        GameObject selected = activeScene.getSelectedObject();
        if (selected == null) return;

        // Execute the cut as a command – this serializes, stores in clipboard, and removes
        CommandManager.getInstance().executeCommand(new CutCommand(selected));
        activeScene.setSelectedObject(null);
        objpl.RefreshList();
        pwp.showObject(null);
    }
    
    /**
     * Copies the currently selected GameObject to clipboard.
     */
    public static void copySelectedObject() {
        if (activeScene == null) return;
        GameObject selected = activeScene.getSelectedObject();
        if (selected == null) return;
        
        com.google.gson.Gson gson = new com.google.gson.GsonBuilder()
                .registerTypeAdapter(engine.ScriptObject.class, new engine.ScriptObjectAdapter())
                .create();
        engine.commands.EditorClipboard.json = gson.toJson(selected);
        clipboardObject = selected;
        engine.commands.EditorClipboard.isCut = false;
    }
    
    /**
     * Pastes the clipboard content as a child of the currently selected object,
     * or at root level if nothing is selected.
     */
    public static void pasteAsChild() {
        if (activeScene == null) return;
        GameObject selected = activeScene.getSelectedObject();
        
        // If nothing selected, paste at root
        GameObject parent = selected;
        
        engine.commands.PasteCommand cmd = new engine.commands.PasteCommand(activeScene, parent, true, 50, 50);
        engine.commands.CommandManager.getInstance().executeCommand(cmd);
        
        objpl.RefreshList();
        pwp.showObject(activeScene.getSelectedObject());
    }
    
    /**
     * Pastes the clipboard content as a sibling of the currently selected object,
     * or at root level if nothing is selected.
     */
    public static void pasteAsSibling() {
        if (activeScene == null) return;
        GameObject selected = activeScene.getSelectedObject();
        
        // If nothing selected, paste at root (same as paste as child at root)
        GameObject parent = selected;
        
        engine.commands.PasteCommand cmd = new engine.commands.PasteCommand(activeScene, parent, false, 50, 50);
        engine.commands.CommandManager.getInstance().executeCommand(cmd);
        
        objpl.RefreshList();
        pwp.showObject(activeScene.getSelectedObject());
    }

    // ==========================================
    // 16:9 RESOLUTIONS
    // ==========================================

    /** Common 16:9 resolutions starting from 320×180. */
    private static final int[][] SIXTEEN_NINE_RES = {
        { 320,  180 },
        { 640,  360 },
        { 768,  432 },
        { 854,  480 },
        { 960,  540 },
        { 1024, 576 },
        { 1152, 648 },
        { 1280, 720 },
        { 1366, 768 },
        { 1536, 864 },
        { 1600, 900 },
        { 1920, 1080 },
        { 2560, 1440 },
    };

    private static void openPreferencesDialog(JFrame parentFrame) {
        JDialog prefsDialog = new JDialog(parentFrame, "Preferences", true);
        prefsDialog.setLayout(new java.awt.GridLayout(7, 2, 10, 10));
        prefsDialog.setSize(380, 320);
        prefsDialog.setLocationRelativeTo(parentFrame);

        // --- Window base dimensions (editor window) ---
        prefsDialog.add(new JLabel(" Base Width:"));
        JTextField widthField = new JTextField(String.valueOf(SettingsManager.windowWidth));
        prefsDialog.add(widthField);

        prefsDialog.add(new JLabel(" Base Height:"));
        JTextField heightField = new JTextField(String.valueOf(SettingsManager.windowHeight));
        prefsDialog.add(heightField);

        // --- Game resolution ---
        prefsDialog.add(new JLabel(" Game Resolution (16:9):"));
        JComboBox<String> resCombo = new JComboBox<>();
        int selectedIdx = 0;
        for (int i = 0; i < SIXTEEN_NINE_RES.length; i++) {
            String label = SIXTEEN_NINE_RES[i][0] + " × " + SIXTEEN_NINE_RES[i][1];
            resCombo.addItem(label);
            if (SIXTEEN_NINE_RES[i][0] == SettingsManager.gameResWidth
             && SIXTEEN_NINE_RES[i][1] == SettingsManager.gameResHeight) {
                selectedIdx = i;
            }
        }
        resCombo.setSelectedIndex(selectedIdx);
        prefsDialog.add(resCombo);

        // --- UI scale ---
        prefsDialog.add(new JLabel(" Custom UI Scale:"));
        JTextField scaleField = new JTextField(String.valueOf(SettingsManager.globalScale));
        prefsDialog.add(scaleField);

        // --- Font size ---
        prefsDialog.add(new JLabel(" Base Font Size:"));
        JTextField fontSizeField = new JTextField(String.valueOf(SettingsManager.baseFontSize));
        prefsDialog.add(fontSizeField);

        // --- Maximize ---
        prefsDialog.add(new JLabel(" Maximize & Auto-scale:"));
        JCheckBox maximizeCheckBox = new JCheckBox();
        maximizeCheckBox.setSelected(SettingsManager.isMaximized);
        prefsDialog.add(maximizeCheckBox);

        // --- Apply button ---
        JButton applyButton = new JButton("Apply");
        applyButton.addActionListener(e -> {
            try {
                int newWidth = Integer.parseInt(widthField.getText());
                int newHeight = Integer.parseInt(heightField.getText());
                float newScale = Float.parseFloat(scaleField.getText());
                int newFontSize = Integer.parseInt(fontSizeField.getText());
                boolean maximize = maximizeCheckBox.isSelected();

                // Save game resolution from combo box
                int sel = resCombo.getSelectedIndex();
                if (sel >= 0 && sel < SIXTEEN_NINE_RES.length) {
                    SettingsManager.gameResWidth  = SIXTEEN_NINE_RES[sel][0];
                    SettingsManager.gameResHeight = SIXTEEN_NINE_RES[sel][1];
                }

                SettingsManager.applySettings(newWidth, newHeight, newScale, newFontSize, maximize, parentFrame);

                // Sync the game panel's resolution constants
                GamePanel.refreshFromSettings();

                prefsDialog.dispose();
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(prefsDialog, "Please enter valid numbers.", "Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        prefsDialog.add(new JLabel());
        prefsDialog.add(applyButton);
        prefsDialog.setVisible(true);
    }
}