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
        // When the user edits the Name field and hits ENTER
        nameField.addActionListener(e -> applyChanges());

        // When the user edits the X field and hits ENTER
        xField.addActionListener(e -> applyChanges());

        // When the user edits the Y field and hits ENTER
        yField.addActionListener(e -> applyChanges());
    }

    // ==========================================
    // ACTION METHODS
    // ==========================================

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
            nameField.setEnabled(true); nameField.setText(obj.Name);
            

            xField.setEnabled(true);    xField.setText(String.valueOf(obj.getGameObject_XPos()));
            yField.setEnabled(true);    yField.setText(String.valueOf(obj.getGameObject_YPos()));
        }
    }

    /**
     * Reads the text boxes and saves the values back into the active GameObject.
     */
    private void applyChanges() {
        if (targetObject == null) return;

        try {
            // 1. Update the name
            String newName = nameField.getText().trim();
            if (!newName.isEmpty()) {
                targetObject.Name = newName;
            }

            // 2. Update positions (safely parses text into integers)
            targetObject.setGameObject_XPos(Integer.parseInt(xField.getText().trim()));
            targetObject.setGameObject_YPos(Integer.parseInt(yField.getText().trim())); 

            System.out.println("Applied changes to " + targetObject.Name);

            // 3. Refresh the Hierarchy tree in case the name changed!
            if (Main.objpl != null) {
                Main.objpl.RefreshList();
            }

        } catch (NumberFormatException ex) {
            // Catch error if user types letters into X or Y coordinates
            javax.swing.JOptionPane.showMessageDialog(this, 
                "Positions must be numbers!", "Input Error", javax.swing.JOptionPane.ERROR_MESSAGE);
            showObject(targetObject); // Reset fields back to original values
        }
    }
}