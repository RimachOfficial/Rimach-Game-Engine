package main;

import javax.swing.*;

import components.UIChatBoxComponent;
import components.UILabelComponent;

public class TextDisplay {
    private final int text_speed = 30;
    
    // ==========================================
    // OVERLOAD 1: Legacy Swing JLabel handling
    // ==========================================
    public TextDisplay(String fullText, JLabel label) {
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
    
    // ==========================================
    // OVERLOAD 2: Native Engine Script handling
    // ==========================================
    public TextDisplay(String fullText, UILabelComponent customLabel) {
        customLabel.text = ""; // Clear initial text
        StringBuilder tempText = new StringBuilder();
        
        Timer timer = new Timer(text_speed, e -> {
            if (tempText.length() < fullText.length()) {
                tempText.append(fullText.charAt(tempText.length()));
                customLabel.text = tempText.toString(); 
            } else {
                ((Timer) e.getSource()).stop();
            }
        });
        timer.start();
    }
    
 // ==========================================
    // OVERLOAD 3: Native Engine Chat Box handling
    // ==========================================
    public TextDisplay(String fullText, components.UIChatBoxComponent customBox) {
        customBox.currentText = "";
        StringBuilder tempText = new StringBuilder();
        
        Timer timer = new Timer(text_speed, e -> {
            if (tempText.length() < fullText.length()) {
                tempText.append(fullText.charAt(tempText.length()));
                customBox.currentText = tempText.toString(); 
            } else {
                ((Timer) e.getSource()).stop();
            }
        });
        timer.start();
    }
}