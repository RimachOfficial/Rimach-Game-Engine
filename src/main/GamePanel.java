package main;

import java.awt.Color;
import java.awt.Dimension;


import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import java.util.ArrayList;
import engine.GameObject;

import java.awt.BorderLayout;

public class GamePanel extends JPanel{
	
	//screen settings
	final int originalTileSize = 16;
	final int scaling_of_tiles = 3;
	
	final int tileSize = originalTileSize *scaling_of_tiles;
	final int maxScreenCol =16;
	final int maxScreenRow =12;
	
	final int screenWidth = maxScreenCol* tileSize;
	final int screenHeight = maxScreenRow* tileSize;
	
	public GamePanel() 
	{
		UI_Setup();
		GameLoop();
	}
	
	private void UI_Setup() 
	{
		this.setPreferredSize(new Dimension(screenWidth,screenHeight));
		this.setBackground(Color.BLACK);
		this.setDoubleBuffered(true);
		BorderLayout borderLayoutManager = new BorderLayout();
		this.setLayout(borderLayoutManager);
	}
	
	private void GameLoop()
	{
		//THE GAME LOOP
		Timer loop = new Timer(16, e -> {
			updateEachObject();// Call our update method
		    repaint(); // Redraw the screen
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
	
	public void AddLabelToScreen(String t,Object Anchor)
	{
		JLabel label = new JLabel("",SwingConstants.CENTER);
		label.setForeground(Color.YELLOW);
        this.add(label,Anchor);
        new TextDisplay(t, label);
	}
	
	
	
}
