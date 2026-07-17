package main;

import java.awt.Color;
import java.awt.Dimension;
import java.io.File;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import java.util.ArrayList;
import engine.GameObject;


import java.awt.BorderLayout;

public class GamePanel extends JPanel{
	
	final int originalTileSize = 16;
	final int scaling_of_tiles = 3;
	
	final int tileSize = originalTileSize *scaling_of_tiles;
	final int maxScreenCol =16;
	final int maxScreenRow =12;
	
	final int screenWidth = maxScreenCol* tileSize;
	final int screenHeight = maxScreenRow* tileSize;
	
	private boolean isPlaying = false;
	private JPanel editorToolbar;
	
	public GamePanel() 
	{
		UI_Setup();
		GameLoop();
	}
	
	private void UI_Setup() {
	    this.setPreferredSize(new Dimension(screenWidth, screenHeight));
	    this.setBackground(Color.BLACK);
	    this.setDoubleBuffered(true);
	    this.setLayout(new BorderLayout());

	    editorToolbar = new JPanel();
	    editorToolbar.setBackground(Color.DARK_GRAY);
	    
	    javax.swing.JButton playBtn = new javax.swing.JButton("▶ Play");
	    javax.swing.JButton pauseBtn = new javax.swing.JButton("⏸ Pause"); 
	    javax.swing.JButton stopBtn = new javax.swing.JButton("⏹ Stop");
	    
	    pauseBtn.setEnabled(false);
	    stopBtn.setEnabled(false);

	    playBtn.addActionListener(e -> {
	        if (!stopBtn.isEnabled()) { 
	            compileAllScripts(); 
	        }
	        
	        isPlaying = true;
	        playBtn.setEnabled(false);
	        pauseBtn.setEnabled(true);
	        stopBtn.setEnabled(true);
	        editorToolbar.setBackground(new Color(100, 40, 40)); 
	        
	        if (Main.getViewportTabs() != null) {
	            Main.getViewportTabs().setSelectedIndex(1); 
	        }
	    });

	   
	    pauseBtn.addActionListener(e -> {
	        isPlaying = false; 
	        playBtn.setEnabled(true);
	        pauseBtn.setEnabled(false);
	        editorToolbar.setBackground(new Color(100, 100, 40));
	    });

	    stopBtn.addActionListener(e -> {
	        isPlaying = false;
	        playBtn.setEnabled(true);
	        pauseBtn.setEnabled(false);
	        stopBtn.setEnabled(false);
	        editorToolbar.setBackground(Color.DARK_GRAY);
	        
	        
	        if (Main.getViewportTabs() != null) {
	            Main.getViewportTabs().setSelectedIndex(0); 
	        }
	    });

	    editorToolbar.add(playBtn);
	    editorToolbar.add(pauseBtn); 
	    editorToolbar.add(stopBtn);
	    
	    
	}

	public JPanel getEditorToolbar() {
	    return this.editorToolbar;
	}
	
	private void GameLoop() {
	    Timer loop = new Timer(16, e -> {
	        if (isPlaying) {
	            updateEachObject();
	        }
	        repaint(); 
	    });
	    loop.start();
	}
	
	public void updateEachObject() {
	    if (main.Main.activeScene != null && main.Main.activeScene.GetGameObjects() != null) {
	        for (GameObject obj : main.Main.activeScene.GetGameObjects()) {
	            obj.UpdateEachScriptTheGameObjectHas();
	        }
	    }
	}
	
	public void AddLabelToScreen(String t, Object Anchor)
    {
        JLabel label = new JLabel("",SwingConstants.CENTER);
        label.setForeground(Color.YELLOW);
        this.add(label,Anchor);
        new TextDisplay(t, label);
    }
	
	public void AddLabelToScreen(String t, components.UILabelComponent targetScript)
    {
        new TextDisplay(t, targetScript);
    }
	
	private void compileAllScripts() {
	    System.out.println("Compiling all scripts...");
	    File scriptDir = new File("src/playerScripts");
	    File[] files = scriptDir.listFiles((dir, name) -> name.endsWith(".java"));
	    
	    if (files == null || files.length == 0) return;

	    javax.tools.JavaCompiler compiler = javax.tools.ToolProvider.getSystemJavaCompiler();
	    String classPath = "lib/gson-2.10.1.jar" + File.pathSeparator + "bin";

	    for (File sourceFile : files) {
	        int result = compiler.run(null, null, null, 
	            "-d", "bin", 
	            "-cp", classPath, 
	            sourceFile.getPath());
	            
	        if (result != 0) {
	            System.err.println("Failed to compile: " + sourceFile.getName());
	        }
	    }
	    System.out.println("Compilation finished.");
	}
	
	@Override
    protected void paintComponent(java.awt.Graphics g) {
        super.paintComponent(g); 

        
        if (main.Main.activeScene == null || main.Main.activeScene.GetGameObjects() == null) return;

        java.awt.Graphics2D g2 = (java.awt.Graphics2D) g;

        
        for (GameObject obj : main.Main.activeScene.GetGameObjects()) {
            if (obj.getGameObjectScripts() != null) {
                for (engine.ScriptObject script : obj.getGameObjectScripts()) {
                    script.Render(g2, obj); 
                }
            }
        }
    }
}
