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

import engine.GameObject;
import engine.Scene;
import engine.SceneListener;

public class Main {
    
    public static Scene activeScene = new Scene();
    public static ObjectPanel objpl = new ObjectPanel();
    public static PropertiesWindowPanel pwp = new PropertiesWindowPanel();
    
    // UI Components we need globally for the setup process
    private static JFrame window;
    private static GamePanel gp;
    private static FileSystemPanel fspl;
    private static JPanel parentPanel;
    
    public static void main(String[] args) {
        // The master entry point is now a simple checklist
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
        
        activeScene.addListener(new SceneListener() {
            @Override
            public void onHierarchyChanged() {
                objpl.RefreshList();
            }
        });
        
        parentPanel = new JPanel();
        parentPanel.setLayout(new BorderLayout());
        
        parentPanel.add(gp, BorderLayout.CENTER); // Game content takes most space
        parentPanel.add(fspl, BorderLayout.SOUTH); // FileSystem at the bottom
        parentPanel.add(objpl, BorderLayout.WEST); // Object panel on the left
        parentPanel.add(pwp, BorderLayout.EAST); // Properties panel on the right
    }
    
    private static void setupMenuBar() {
        JMenuBar menuBar = new JMenuBar();
        JMenu fileMenu = new JMenu("File");
        
        JMenuItem saveItem = new JMenuItem("Save Scene");
        JMenuItem openItem = new JMenuItem("Open Scene");
        JMenuItem closeItem = new JMenuItem("Close");

        // Listeners cleanly route to separated action methods
        saveItem.addActionListener(e -> saveSceneAction());
        openItem.addActionListener(e -> openSceneAction());
        closeItem.addActionListener(e -> System.exit(0));

        fileMenu.add(saveItem);
        fileMenu.add(openItem);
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
        String sceneName = JOptionPane.showInputDialog(window, "Enter scene name:");
        if (sceneName != null && !sceneName.trim().isEmpty()) {
            if (!sceneName.endsWith("_scene.json")) {
                sceneName = sceneName + "_scene.json";
            }
            String savePath = System.getProperty("user.dir") + File.separator + sceneName;
            
            activeScene.saveScene(savePath); 
            
            JOptionPane.showMessageDialog(window, "Scene saved successfully as:\n" + sceneName);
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
                    objpl.RefreshList();
                    pwp.showObject(null); // <-- Add this to clear the inspector safely
                    JOptionPane.showMessageDialog(window, "Scene Loaded successfully!");
                }
                else 
                {
                    JOptionPane.showMessageDialog(window, "Failed to load scene data.", "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }
    }
}