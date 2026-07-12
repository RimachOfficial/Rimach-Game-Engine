package main;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;

import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import engine.GameObject;

public class ObjectPanel extends JPanel {
	

	final int size = 2;
	final int panelWidth = 200 * size;
	final int panelHeight = 300 * size;		
	

	private DefaultListModel<String> listModel;
	private JList<String> objectList;
	
	public ObjectPanel() 
	{
		this.setPreferredSize(new Dimension(panelWidth, panelHeight));
		this.setBackground(Color.darkGray);
		this.setDoubleBuffered(true);
		this.setLayout(new BorderLayout());
		
		listModel = new DefaultListModel<>();
		objectList = new JList<>(listModel);
		
		objectList.setBackground(Color.DARK_GRAY);
		objectList.setForeground(Color.WHITE);
		
		JScrollPane scrollPane = new JScrollPane(objectList);
		scrollPane.getViewport().setBackground(Color.DARK_GRAY); // Keeps the background dark
		
		this.add(scrollPane, BorderLayout.CENTER);
		RefreshList();
	}
	

	public void RefreshList() {
		listModel.clear();
		if (Main.activeScene != null && Main.activeScene.GetGameObjects() != null) {
			for (GameObject obj : Main.activeScene.GetGameObjects()) {
				listModel.addElement(obj.Name); 
			}
		}
	}
}