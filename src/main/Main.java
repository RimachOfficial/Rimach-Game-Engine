package main;

import java.awt.BorderLayout;
import java.io.File;

import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;

import engine.GameObject;
import engine.Scene;
import engine.SceneListener;

public class Main {
    
    public static Scene activeScene = new Scene();
    public static ObjectPanel objpl = new ObjectPanel();
    public static PropertiesWindowPanel pwp = new PropertiesWindowPanel();
    

    private static JFrame window;
    private static GamePanel gp;
    private static FileSystemPanel fspl;
    private static JPanel parentPanel;
    public static EditorPanel editorPanel;
    private static JTabbedPane viewportTabs;
    
    public static void main(String[] args) {
        initializeWindow();
        initializePanels();
        setupMenuBar();
        finalizeWindow();
    }
    
    // ==========================================
    // SETUP METHODS
    // ==========================================

    private static void initializeWindow() {
        window = new JFrame();
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        window.setResizable(false);
        window.setTitle("Rimach Engine");
    }
    
    private static void initializePanels() {
        gp = new GamePanel();
        fspl = new FileSystemPanel();
        pwp = new PropertiesWindowPanel();
        editorPanel = new EditorPanel();
        
        activeScene.addListener(new SceneListener() {
            @Override
            public void onHierarchyChanged() {
                objpl.RefreshList();
                editorPanel.repaint();
            }
        });
        
        setViewportTabs(new JTabbedPane());
        getViewportTabs().addTab("🎨 Scene Editor", editorPanel);
        getViewportTabs().addTab("🎮 Game Preview", gp);
        
        getViewportTabs().addChangeListener(e -> {
            if (getViewportTabs().getSelectedComponent() == editorPanel) {
                editorPanel.repaint();
            }
        });

        parentPanel = new JPanel();
        parentPanel.setLayout(new BorderLayout());
        
        parentPanel.add(getViewportTabs(), BorderLayout.CENTER); 
        parentPanel.add(fspl, BorderLayout.SOUTH); 
        parentPanel.add(objpl, BorderLayout.WEST); 
        parentPanel.add(pwp, BorderLayout.EAST); 
        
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
        
        menuBar.add(fileMenu);
        window.setJMenuBar(menuBar);
    }
    
    private static void finalizeWindow() {
        window.add(parentPanel);
        gp.AddLabelToScreen("Welcome to Rimach Engine", BorderLayout.NORTH);
        
        window.pack();
        window.setLocationRelativeTo(null);
        window.setVisible(true);
    }

    // ==========================================
    // ACTION METHODS
    // ==========================================

    private static void saveSceneAction() {
        if (activeScene.getFilePath() != null) {
            activeScene.saveScene(activeScene.getFilePath());
            System.out.println("Quick Saved: " + activeScene.getFilePath());
        } else {
            saveSceneAsAction();
        }
    }
    
    private static void saveSceneAsAction() {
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

    private static void openSceneAction() {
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
                    activeScene = loadedScene;
                    
                    activeScene.addListener(new SceneListener() {
                        @Override
                        public void onHierarchyChanged() {
                            objpl.RefreshList();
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

	
    public static JTabbedPane getViewportTabs() {
		return viewportTabs;
	}

	
    public static void setViewportTabs(JTabbedPane viewportTabs) {
		Main.viewportTabs = viewportTabs;
	}

    public static GamePanel getGamePanel() {
        return gp;
    }

}