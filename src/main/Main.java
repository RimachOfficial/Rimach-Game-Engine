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


public class Main {
	public static Scene activeScene = new Scene();
	
	public static ObjectPanel objpl = new ObjectPanel();
	
	
	public static void main(String[] args) {
		
		
		//region window settings
		JFrame window = new JFrame();
		window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		window.setResizable(false);
		window.setTitle("Rimach Engine");
		//endregion
		
		//region panel settings
		GamePanel gp = new GamePanel();
		FileSystemPanel fspl = new FileSystemPanel();
		
		PropertiesWindowPanel pwp = new PropertiesWindowPanel();
		
		JPanel ParentPanel = new JPanel();
		
		ParentPanel.setLayout(new BorderLayout());
		ParentPanel.add(gp, BorderLayout.CENTER); // Game content takes most space
		ParentPanel.add(fspl, BorderLayout.SOUTH); // FileSystem at the bottom
		ParentPanel.add(objpl,BorderLayout.WEST); // Object panel on the left
		ParentPanel.add(pwp,BorderLayout.EAST); // Object panel on the right
		
		//endregion
		
		//region SAVE CLOSE OPEN LOGIC
        JMenuBar menuBar = new JMenuBar();
        JMenu fileMenu = new JMenu("File");
        JMenuItem saveItem = new JMenuItem("Save Scene");
        JMenuItem openItem = new JMenuItem("Open Scene");
        JMenuItem closeItem = new JMenuItem("Close");

        saveItem.addActionListener(e -> {
            String sceneName = JOptionPane.showInputDialog(window, "Enter scene name:");
            if (sceneName != null && !sceneName.trim().isEmpty()) {
                if (!sceneName.endsWith("_scene.json")) {
                    sceneName = sceneName + "_scene.json";
                }
                String savePath = System.getProperty("user.dir") + File.separator + sceneName;
                
                activeScene.saveScene(savePath); 
                
                JOptionPane.showMessageDialog(window, "Scene saved successfully as:\n" + sceneName);
            }
        });

        openItem.addActionListener(e -> {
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
                    
                    if (loadedScene != null) {
                        activeScene = loadedScene;
                        objpl.RefreshList();
                        JOptionPane.showMessageDialog(window, "Scene Loaded successfully!");
                    } else {
                        JOptionPane.showMessageDialog(window, "Failed to load scene data.", "Error", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }
        });

        closeItem.addActionListener(e -> System.exit(0));

        fileMenu.add(saveItem);
        fileMenu.add(openItem);
        fileMenu.addSeparator();
        fileMenu.add(closeItem);
        menuBar.add(fileMenu);
        window.setJMenuBar(menuBar);
		window.add(ParentPanel);
		
		//endregion

		
		
		gp.AddLabelToScreen("Welcome to Rimach Engine",BorderLayout.NORTH);
		
		window.pack();
		window.setLocationRelativeTo(null);
		window.setVisible(true);
	}

}
