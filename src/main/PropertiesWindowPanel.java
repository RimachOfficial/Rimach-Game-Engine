package main;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import engine.GameObject;

public class PropertiesWindowPanel extends JPanel {

    final int size = 2;
    final int panelWidth = 200 * size;
    final int panelHeight = 300 * size;

    private GameObject targetObject = null;
    
    // UI Guard Flag to prevent double execution (Re-entrancy)
    private boolean isApplying = false; 

    // UI Input fields
    private JTextField nameField;
    private JTextField xField;
    private JTextField yField;

    public PropertiesWindowPanel() {
        initializeUI();
        setupListeners();
        showObject(null); // Initialize as empty/blank
    }

    private void initializeUI() {
        this.setPreferredSize(new Dimension(panelWidth, panelHeight));
        this.setBackground(Color.DARK_GRAY);
        this.setBorder(BorderFactory.createTitledBorder(
            BorderFactory.createLineBorder(Color.GRAY), "Inspector", 0, 0, null, Color.WHITE
        ));
        
        // A simple 3-row layout for Name, X, and Y
        this.setLayout(new GridLayout(3, 2, 10, 10));

        // Row 1: Name
        JLabel nameLabel = new JLabel(" Name:", JLabel.LEFT);
        nameLabel.setForeground(Color.WHITE);
        nameField = new JTextField();
        
        // Row 2: X Position
        JLabel xLabel = new JLabel(" Position X:", JLabel.LEFT);
        xLabel.setForeground(Color.WHITE);
        xField = new JTextField();
        
        // Row 3: Y Position
        JLabel yLabel = new JLabel(" Position Y:", JLabel.LEFT);
        yLabel.setForeground(Color.WHITE);
        yField = new JTextField();

        // Add them to the grid layout panel
        this.add(nameLabel);  this.add(nameField);
        this.add(xLabel);     this.add(xField);
        this.add(yLabel);     this.add(yField);
    }

    private void setupListeners() {
        registerSubmitBehavior(nameField);
        registerSubmitBehavior(xField);
        registerSubmitBehavior(yField);
    }

    // ==========================================
    // ACTION METHODS
    // ==========================================

    private void registerSubmitBehavior(JTextField field) {
        // 1. Submit hits Enter
        field.addActionListener(e -> applyChanges());
        
        // 2. Submit clicks away (loses focus)
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent evt) {
                applyChanges();
            }
        });
    }
    
    /**
     * Call this method to load a GameObject's data into the inspector fields.
     */
    public void showObject(GameObject obj) {
        this.targetObject = obj;

        if (obj == null) {
            // Disable everything if nothing is selected
            nameField.setText("");      nameField.setEnabled(false);
            xField.setText("");         xField.setEnabled(false);
            yField.setText("");         yField.setEnabled(false);
        } else {
            // Enable fields and populate with object data
            nameField.setEnabled(true); nameField.setText(obj.Get_GameObjectName());
            
            xField.setEnabled(true);    xField.setText(String.valueOf(obj.getGameObject_XPos()));
            yField.setEnabled(true);    yField.setText(String.valueOf(obj.getGameObject_YPos()));
        }
    }

    /**
     * Reads the text boxes and saves the values back into the active GameObject.
     */
    private void applyChanges() {
        if (isApplying) return; 

        GameObject localTarget = this.targetObject;
        if (localTarget == null) return;

        isApplying = true;

        try {
            // 1. Read and clean the input text
            String newName = nameField.getText().trim();
            
            // If the user tries to leave the name blank, revert it to the original name
            if (newName.isEmpty()) {
                nameField.setText(localTarget.Get_GameObjectName());
                return;
            }

            // Update the name (Only if they actually typed a different name)
            if (!newName.equals(localTarget.Get_GameObjectName())) {
                if (Main.activeScene != null) {
                    String resolvedName = newName;
                    int index = 1;
                    
                    // Smart Resolver: If another object is using this name, auto-append [index]
                    while (Main.activeScene.findGameObject(resolvedName) != null) {
                        resolvedName = newName + "[" + index + "]";
                        index++;
                    }
                    
                    if (!resolvedName.equals(newName)) {
                        javax.swing.JOptionPane.showMessageDialog(
                            this,
                            "The name '" + newName + "' is already in use by another GameObject.\n" +
                            "To prevent scene conflicts, it has been automatically changed to: '" + resolvedName + "'",
                            "Duplicate Name Resolved",
                            javax.swing.JOptionPane.WARNING_MESSAGE
                        );
                    }
                    
                    localTarget.Set_GameObjectName(resolvedName);
                    nameField.setText(resolvedName);
                }
            }

            // 2. Update positions (safely parses text into integers)
            localTarget.setGameObject_XPos(Integer.parseInt(xField.getText().trim()));
            localTarget.setGameObject_YPos(Integer.parseInt(yField.getText().trim())); 

            System.out.println("Applied changes to " + localTarget.Get_GameObjectName());

            // 3. Refresh the Hierarchy tree in case the name changed!
            if (Main.objpl != null) {
                Main.objpl.RefreshList();
            }

        } catch (NumberFormatException ex) {
            // Catch error if user types letters into X or Y coordinates
            javax.swing.JOptionPane.showMessageDialog(this, 
                "Positions must be numbers!", "Input Error", javax.swing.JOptionPane.ERROR_MESSAGE);
            showObject(localTarget); // Reset fields back to original values
        } finally {
            isApplying = false;
        }
    }
}