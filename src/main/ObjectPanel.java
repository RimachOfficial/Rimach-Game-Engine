package main;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.event.TreeSelectionEvent;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.DefaultTreeCellRenderer;


import engine.GameObject;

public class ObjectPanel extends JPanel {
    
    final int size = 2;
    final int panelWidth = 200 * size;
    final int panelHeight = 300 * size;        
    
    private JTree objectTree;
    private DefaultTreeModel treeModel;
    private DefaultMutableTreeNode rootNode;
    
    private JPopupMenu rightClickMenu;
    private JMenuItem newObjectMenuItem;
    private JMenuItem deleteObjectMenuItem;
    
    private JMenuItem clearSelectionMenuItem;
    
    public ObjectPanel() {
        initializeUI();
        setupContextMenu();
        setupListeners();
        RefreshList();
    }
    
    // ==========================================
    // SETUP METHODS
    // ==========================================

    private void initializeUI() {
        this.setPreferredSize(new Dimension(panelWidth, panelHeight));
        this.setBackground(Color.darkGray);
        this.setDoubleBuffered(true);
        this.setLayout(new BorderLayout());
        
        rootNode = new DefaultMutableTreeNode("Scene");
        treeModel = new DefaultTreeModel(rootNode);
        objectTree = new JTree(treeModel);
        objectTree.setBackground(Color.DARK_GRAY);
        
        // Style the icons and text inside the JTree
        DefaultTreeCellRenderer renderer = (DefaultTreeCellRenderer) objectTree.getCellRenderer();
        renderer.setBackgroundNonSelectionColor(Color.DARK_GRAY);
        renderer.setBackgroundSelectionColor(Color.GRAY);
        renderer.setTextNonSelectionColor(Color.WHITE);
        renderer.setTextSelectionColor(Color.WHITE);
        
        // Wrap it in a scroll pane and add to panel
        JScrollPane scrollPane = new JScrollPane(objectTree);
        scrollPane.getViewport().setBackground(Color.DARK_GRAY);
        
        this.add(scrollPane, BorderLayout.CENTER);
    }

    private void setupContextMenu() {
        rightClickMenu = new JPopupMenu();
        
        newObjectMenuItem = new JMenuItem("➕ Create New GameObject");
        newObjectMenuItem.addActionListener(e -> CreateNewObject());
        
        deleteObjectMenuItem = new JMenuItem("🗑️ Delete Selected Object");
        deleteObjectMenuItem.addActionListener(e -> DeleteSelectedObject());
        
        // Add a Deselect button
        clearSelectionMenuItem = new JMenuItem("↩️ Clear Selection");
        clearSelectionMenuItem.addActionListener(e -> clearSelectionAction());
        
        rightClickMenu.add(newObjectMenuItem);
        rightClickMenu.add(deleteObjectMenuItem);
        rightClickMenu.addSeparator(); // Adds a nice visual line separation
        rightClickMenu.add(clearSelectionMenuItem);
    }

    private void setupListeners() {
    	// 1. MOUSE CLICK DETECTOR (Right click menu & Left click free space)
        objectTree.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent evt) {
                
                // A. If they right-click, show the context menu
                if (SwingUtilities.isRightMouseButton(evt)) {
                    rightClickMenu.show(evt.getComponent(), evt.getX(), evt.getY());
                } 
                
                // B. If they left-click, check if they hit free space
                else if (SwingUtilities.isLeftMouseButton(evt)) {
                    // Check if a tree row exists at the exact pixel X and Y of the mouse click
                    javax.swing.tree.TreePath path = objectTree.getPathForLocation(evt.getX(), evt.getY());
                    
                    // If path is null, they clicked completely empty space!
                    if (path == null) {
                        clearSelectionAction(); // Wipe selection, reset inspector, clear highlights
                    }
                }
            }
        });
            
     // 2. SELECT THE GAME OBJECT WITH LEFT CLICK
        objectTree.addTreeSelectionListener(new javax.swing.event.TreeSelectionListener() {
            public void valueChanged(TreeSelectionEvent e) {
                DefaultMutableTreeNode node = 
                    (DefaultMutableTreeNode) objectTree.getLastSelectedPathComponent();

                if (node == null || node.isRoot()) {
                    if (Main.activeScene != null) {
                        Main.activeScene.setSelectedObject(null);
                        Main.pwp.showObject(null); // 🔥 CLEAR INSPECTOR IF DESELECTED
                    }
                    return;
                }

                String clickedName = node.getUserObject().toString();
                
                if (Main.activeScene != null) {
                    GameObject foundObj = Main.activeScene.findGameObject(clickedName);
                    
                    if (foundObj != null) {
                        Main.activeScene.setSelectedObject(foundObj);
                        Main.pwp.showObject(foundObj); // 🔥 SHOW OBJECT IN INSPECTOR ON CLICK!
                        System.out.println("Selected Object: " + foundObj.Get_GameObjectName());
                    }
                }
            }
        });
        
        // 3. DELETE KEY DELETES SELECTED GAMEOBJECT
        objectTree.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent e) {
                if (e.getKeyCode() == java.awt.event.KeyEvent.VK_DELETE) {
                    DeleteSelectedObject();
                }
            }
        });
    }

    // ==========================================
    // ACTION METHODS
    // ==========================================

    private void DeleteSelectedObject() {
        if (Main.activeScene != null) {
            GameObject objToDelete = Main.activeScene.getSelectedObject();
            if (objToDelete != null) {
                Main.activeScene.remove_GameObject(objToDelete);
                Main.activeScene.setSelectedObject(null); 
            }
        }
    }

    private void CreateNewObject() {
        String objectName = javax.swing.JOptionPane.showInputDialog(
            this, 
            "Enter GameObject Name:", 
            "New GameObject", 
            javax.swing.JOptionPane.PLAIN_MESSAGE
        );
        
        if (objectName != null && !objectName.trim().isEmpty()) {
            GameObject newObj = new GameObject(0, 0, objectName);
            if (Main.activeScene != null) {
                
                // Get the currently selected object (if any)
                GameObject selectedParent = Main.activeScene.getSelectedObject();
                
                // Add it to the scene, assigning the selected object as its parent!
                Main.activeScene.Add_GameObjects(newObj, selectedParent); 
                
                // Automatically select the newly created object
                Main.activeScene.setSelectedObject(newObj);
            }
        }
    }

    public void RefreshList() {
        if (Main.activeScene != null) {
            rootNode.setUserObject("📂 " + Main.activeScene.getName());
            rootNode.removeAllChildren();
            
            if (Main.activeScene.GetGameObjects() != null) {
                for (GameObject obj : Main.activeScene.GetGameObjects()) {
                    DefaultMutableTreeNode childNode = new DefaultMutableTreeNode(obj.Get_GameObjectName());
                    rootNode.add(childNode);
                    
                    // Jump into the recursive loop to build out all children!
                    buildTreeRecursive(obj, childNode); 
                }
            }
            treeModel.reload();
            
            for (int i = 0; i < objectTree.getRowCount(); i++) {
                objectTree.expandRow(i);
            }
        }
    }
    
    private void buildTreeRecursive(GameObject parentObj, DefaultMutableTreeNode parentNode) {
        for (GameObject child : parentObj.getChildren()) {
            DefaultMutableTreeNode childNode = new DefaultMutableTreeNode(child.Get_GameObjectName());
            parentNode.add(childNode);
            
            // Call itself again in case this child ALSO has children
            buildTreeRecursive(child, childNode); 
        }
    }
    
    private void clearSelectionAction() {
        if (Main.activeScene != null) {
            Main.activeScene.setSelectedObject(null);
        }
        objectTree.clearSelection(); 
        Main.pwp.showObject(null);
    }
}