package main;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

public class FileSystemPanel extends JPanel {

    final int size = 14;
    final int panelWidth = 100 * size;
    final int panelHeight = 20 * size;
    
    private File currentDirectory;
    private DefaultListModel<String> listModel;
    private JList<String> fileList;
    private JLabel pathLabel;
    
    private JButton upButton;
    private JButton newFileButton;
    private JPopupMenu rightClickMenu;
    private JMenuItem newFileMenuItem;

    public FileSystemPanel() {
        initializeUI();
        setupContextMenu();
        setupListeners();
        refreshList();
    }

    // ==========================================
    // SETUP METHODS
    // ==========================================

    private void initializeUI() {
        this.setPreferredSize(new Dimension(panelWidth, panelHeight)); 
        this.setBackground(Color.DARK_GRAY); 
        this.setDoubleBuffered(true); 
        this.setLayout(new BorderLayout());
        
        currentDirectory = new File(System.getProperty("user.dir"));

        JPanel topToolbar = new JPanel(new BorderLayout());
        pathLabel = new JLabel(currentDirectory.getAbsolutePath(), SwingConstants.CENTER);
        topToolbar.add(pathLabel, BorderLayout.CENTER);
        topToolbar.setBackground(Color.WHITE);
        
        JPanel buttonPanel = new JPanel();
        upButton = new JButton("Up");
        newFileButton = new JButton("New File");
        buttonPanel.setBackground(Color.white);
        
        buttonPanel.add(upButton, BorderLayout.CENTER);
        buttonPanel.add(newFileButton, BorderLayout.CENTER);
        topToolbar.add(buttonPanel, BorderLayout.EAST);
        
        this.add(topToolbar, BorderLayout.NORTH);

        listModel = new DefaultListModel<>();
        fileList = new JList<>(listModel);
        
        fileList.setBackground(Color.DARK_GRAY);
        fileList.setForeground(Color.WHITE);
        
        JScrollPane scrollPanel = new JScrollPane(fileList);
        scrollPanel.getViewport().setBackground(Color.DARK_GRAY);
        
        this.add(scrollPanel, BorderLayout.CENTER);
    }

    private void setupContextMenu() {
        rightClickMenu = new JPopupMenu();
        newFileMenuItem = new JMenuItem("New File");
        rightClickMenu.add(newFileMenuItem);
    }

    private void setupListeners() {
        newFileMenuItem.addActionListener(e -> CreateNewFile());
        newFileButton.addActionListener(e -> CreateNewFile());

        upButton.addActionListener(e -> {
            File parent = currentDirectory.getParentFile();
            if (parent != null) {
                currentDirectory = parent;
                refreshList();
            }
        });

        fileList.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent evt) {
                if (SwingUtilities.isRightMouseButton(evt)) {
                    rightClickMenu.show(evt.getComponent(), evt.getX(), evt.getY());
                } 
                else if (SwingUtilities.isLeftMouseButton(evt) && evt.getClickCount() == 2) { 
                    String selectedItem = fileList.getSelectedValue();
                    if (selectedItem != null) {
                        String actualName = selectedItem.replace("[DIR] ", "").replace("[FILE] ", "");
                        File selectedFile = new File(currentDirectory, actualName);
                        
                        if (selectedFile.isDirectory()) {
                            currentDirectory = selectedFile;
                            refreshList();
                        } else if (selectedFile.isFile() && selectedFile.getName().endsWith("_scene.json")) {
                            // Load the scene file
                            Main.loadSceneFromFile(selectedFile.getAbsolutePath());
                        }
                        // For any other file type, do nothing
                    }
                }
            }
        });
    }

    // ==========================================
    // ACTION METHODS
    // ==========================================
    
    private void CreateNewFile() {
        String fileName = JOptionPane.showInputDialog(this, "Enter new file name (e.g., newScene.json):");
        if (fileName != null && !fileName.trim().isEmpty()) {
            File newFile = new File(currentDirectory, fileName);
            try {
                if (newFile.createNewFile()) {
                    refreshList(); 
                    System.out.println("File created: " + newFile.getName());
                } else {
                    JOptionPane.showMessageDialog(this, "File already exists!");
                }
            } catch (IOException ex) {
                System.err.println("Failed to create file.");
                ex.printStackTrace();
            }
        }
    }

    private void refreshList() {
        listModel.clear(); 
        pathLabel.setText(currentDirectory.getAbsolutePath()); 
        
        File[] files = currentDirectory.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) {
                    listModel.addElement("[DIR] " + f.getName());
                } else {
                    listModel.addElement("[FILE] " + f.getName());
                }
            }
        }
    }
}