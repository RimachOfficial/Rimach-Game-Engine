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
import engine.commands.AddObjectCommand;
import engine.commands.CommandManager;
import engine.commands.DeleteObjectCommand;

@SuppressWarnings("this-escape")
public class ObjectPanel extends JPanel {
    private static final long serialVersionUID = 1L;
    
    final int panelWidth = SettingsManager.getScaledSize(200);
    final int panelHeight = SettingsManager.getScaledSize(300);        
    
    private JTree objectTree;
    private DefaultTreeModel treeModel;
    private DefaultMutableTreeNode rootNode;
    
    private JPopupMenu rightClickMenu;
    private JMenuItem newObjectMenuItem;
    private JMenuItem deleteObjectMenuItem;
    private JMenuItem duplicateObjectMenuItem;
    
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
        this.setMinimumSize(new Dimension(SettingsManager.getScaledSize(100), panelHeight));
        this.setBackground(Color.darkGray);
        this.setDoubleBuffered(true);
        this.setLayout(new BorderLayout());
        
        rootNode = new DefaultMutableTreeNode("Scene");
        treeModel = new DefaultTreeModel(rootNode);
        objectTree = new JTree(treeModel);
        objectTree.setBackground(Color.DARK_GRAY);
        
        DefaultTreeCellRenderer renderer = (DefaultTreeCellRenderer) objectTree.getCellRenderer();
        renderer.setBackgroundNonSelectionColor(Color.DARK_GRAY);
        renderer.setBackgroundSelectionColor(Color.GRAY);
        renderer.setTextNonSelectionColor(Color.WHITE);
        renderer.setTextSelectionColor(Color.WHITE);
        
        JScrollPane scrollPane = new JScrollPane(objectTree);
        scrollPane.getViewport().setBackground(Color.DARK_GRAY);
        
        this.add(scrollPane, BorderLayout.CENTER);
    }

    private void setupContextMenu() {
        rightClickMenu = new JPopupMenu();
        
        newObjectMenuItem = new JMenuItem("Create New GameObject");
        newObjectMenuItem.addActionListener(e -> CreateNewObject());
        
        deleteObjectMenuItem = new JMenuItem("Delete Selected Object");
        deleteObjectMenuItem.addActionListener(e -> DeleteSelectedObject());
        
        duplicateObjectMenuItem = new JMenuItem("Duplicate");
        duplicateObjectMenuItem.addActionListener(e -> Main.duplicateSelectedObject());
        
        JMenuItem copyMenuItem = new JMenuItem("Copy");
        copyMenuItem.addActionListener(e -> Main.copySelectedObject());
        
        JMenuItem cutMenuItem = new JMenuItem("Cut");
        cutMenuItem.addActionListener(e -> Main.cutSelectedObject());
        
        JMenuItem pasteChildMenuItem = new JMenuItem("Paste as Child");
        pasteChildMenuItem.addActionListener(e -> Main.pasteAsChild());
        
        JMenuItem pasteSiblingMenuItem = new JMenuItem("Paste as Sibling");
        pasteSiblingMenuItem.addActionListener(e -> Main.pasteAsSibling());
        
        JMenuItem savePrefabMenuItem = new JMenuItem("Save as Prefab...");
        savePrefabMenuItem.addActionListener(e -> saveSelectedAsPrefab());

        clearSelectionMenuItem = new JMenuItem("Clear Selection");
        clearSelectionMenuItem.addActionListener(e -> clearSelectionAction());
        
        rightClickMenu.add(newObjectMenuItem);
        rightClickMenu.add(duplicateObjectMenuItem);
        rightClickMenu.addSeparator();
        rightClickMenu.add(copyMenuItem);
        rightClickMenu.add(cutMenuItem);
        rightClickMenu.addSeparator();
        rightClickMenu.add(pasteChildMenuItem);
        rightClickMenu.add(pasteSiblingMenuItem);
        rightClickMenu.addSeparator();
        rightClickMenu.add(savePrefabMenuItem);
        rightClickMenu.addSeparator();
        rightClickMenu.add(deleteObjectMenuItem);
        rightClickMenu.addSeparator(); 
        rightClickMenu.add(clearSelectionMenuItem);
    }

    /**
     * Saves the selected object and its children as a prefab in
     * {@link engine.EngineSettings#prefabsDir}, e.g. for a PlayerSpawner.
     */
    private void saveSelectedAsPrefab() {
        if (Main.activeScene == null) return;
        GameObject selected = Main.activeScene.getSelectedObject();
        if (selected == null) {
            javax.swing.JOptionPane.showMessageDialog(this, "Select an object to save as a prefab.",
                "Save as Prefab", javax.swing.JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String name = selected.Get_GameObjectName().replaceAll("[^A-Za-z0-9_.-]", "_");
        java.io.File file = new java.io.File(engine.EngineSettings.prefabsDir,
            name + engine.scene.Prefab.EXTENSION);
        if (file.exists()) {
            int answer = javax.swing.JOptionPane.showConfirmDialog(this,
                file.getPath() + " already exists. Replace it?", "Save as Prefab",
                javax.swing.JOptionPane.YES_NO_OPTION);
            if (answer != javax.swing.JOptionPane.YES_OPTION) return;
        }
        try {
            engine.scene.Prefab.save(selected, file);
            System.out.println("Saved prefab " + file.getPath());
            javax.swing.JOptionPane.showMessageDialog(this,
                "Saved " + file.getPath() + "\nUse this path as a PlayerSpawner's player prefab.",
                "Save as Prefab", javax.swing.JOptionPane.INFORMATION_MESSAGE);
        } catch (java.io.IOException ex) {
            javax.swing.JOptionPane.showMessageDialog(this, "Could not save the prefab: " + ex.getMessage(),
                "Save as Prefab", javax.swing.JOptionPane.ERROR_MESSAGE);
        }
    }

    private void setupListeners() {
        objectTree.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent evt) {
                
                if (SwingUtilities.isRightMouseButton(evt)) {
                    rightClickMenu.show(evt.getComponent(), evt.getX(), evt.getY());
                } 
                
                else if (SwingUtilities.isLeftMouseButton(evt)) {
                    javax.swing.tree.TreePath path = objectTree.getPathForLocation(evt.getX(), evt.getY());
                    
                    if (path == null) {
                        clearSelectionAction();
                    }
                }
            }
        });
            
        objectTree.addTreeSelectionListener(new javax.swing.event.TreeSelectionListener() {
            public void valueChanged(TreeSelectionEvent e) {
                DefaultMutableTreeNode node = 
                    (DefaultMutableTreeNode) objectTree.getLastSelectedPathComponent();

                if (node == null || node.isRoot()) {
                    if (Main.activeScene != null) {
                        Main.activeScene.setSelectedObject(null);
                        Main.pwp.showObject(null);
                    }
                    return;
                }

                String clickedName = node.getUserObject().toString();
                
                if (Main.activeScene != null) {
                    GameObject foundObj = Main.activeScene.findGameObject(clickedName);
                    
                    if (foundObj != null) {
                        Main.activeScene.setSelectedObject(foundObj);
                        Main.pwp.showObject(foundObj);
                        System.out.println("Selected Object: " + foundObj.Get_GameObjectName());
                    }
                }
            }
        });
        
        objectTree.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent e) {
                if (e.getKeyCode() == java.awt.event.KeyEvent.VK_DELETE) {
                    DeleteSelectedObject();
                }
            }
        });
        
        // The Ctrl+D shortcut is handled globally in Main.java
    }

    // ==========================================
    // ACTION METHODS
    // ==========================================

    private void DeleteSelectedObject() {
        if (Main.activeScene != null) {
            GameObject objToDelete = Main.activeScene.getSelectedObject();
            if (objToDelete != null) {
                CommandManager.getInstance().executeCommand(new DeleteObjectCommand(objToDelete));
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
                
                GameObject selectedParent = Main.activeScene.getSelectedObject();
                
                CommandManager.getInstance().executeCommand(new AddObjectCommand(newObj, selectedParent));
                
                Main.activeScene.setSelectedObject(newObj);
            }
        }
    }

    public void RefreshList() {
        if (Main.activeScene != null) {
            rootNode.setUserObject(Main.activeScene.getName());
            rootNode.removeAllChildren();
            
            if (Main.activeScene.GetGameObjects() != null) {
                for (GameObject obj : Main.activeScene.GetGameObjects()) {
                    DefaultMutableTreeNode childNode = new DefaultMutableTreeNode(obj.Get_GameObjectName());
                    rootNode.add(childNode);
                    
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