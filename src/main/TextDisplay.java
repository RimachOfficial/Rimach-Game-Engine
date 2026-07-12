package main;

import javax.swing.*;

public class TextDisplay {
	private final int text_speed = 30;
	public TextDisplay(String fullText,JLabel label) 
	{
	    StringBuilder tempText = new StringBuilder();
	    
	    Timer timer = new Timer(text_speed, e -> {
	        if (tempText.length() < fullText.length()) {
	            tempText.append(fullText.charAt(tempText.length()));
	            label.setText(tempText.toString());
	        } else {
	            ((Timer) e.getSource()).stop();
	        }
	    });
	    timer.start();
	}
	
    
}
