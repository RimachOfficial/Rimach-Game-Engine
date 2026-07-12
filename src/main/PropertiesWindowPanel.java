package main;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

public class PropertiesWindowPanel extends JPanel{

	//screen settings
	final int size =2;
	final int panelWidth = 200* size;
	final int panelHeight = 300* size;		
	public PropertiesWindowPanel() 
	{
		this.setPreferredSize(new Dimension(panelWidth,panelHeight));
		this.setBackground(Color.darkGray);
		this.setDoubleBuffered(true);
		BorderLayout borderLayoutManager = new BorderLayout();
		this.setLayout(borderLayoutManager);
		
		
		JLabel welcomeFileManagerPanelLabel = new JLabel("",SwingConstants.CENTER);
		welcomeFileManagerPanelLabel.setForeground(Color.WHITE);
        this.add(welcomeFileManagerPanelLabel,BorderLayout.NORTH);
		new TextDisplay("This is the Ojbect Tree panel",welcomeFileManagerPanelLabel);
	}	
	
}
