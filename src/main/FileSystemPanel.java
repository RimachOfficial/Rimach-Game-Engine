package main;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Deque;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;

@SuppressWarnings("this-escape")
public class FileSystemPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    // ---- Size (scaled by globalScale) ----
    // Width is modest since the vertical split pane controls it; height is the key dimension.
    final int panelWidth = SettingsManager.getScaledSize(600);
    final int panelHeight = SettingsManager.getScaledSize(20 * 14);

    // ---- Core state ----
    private File currentDirectory;
    private File[] currentFiles = new File[0];

    private final FileTableModel tableModel;
    private final JTable fileTable;
    private final DefaultListModel<File> iconListModel;
    private final JList<File> iconList;

    private final JLabel pathLabel;
    private final JLabel statusLabel;

    // ---- View toggle ----
    private static final String ICON_VIEW = "ICON";
    private static final String DETAILS_VIEW = "DETAILS";
    private final CardLayout viewCardLayout;
    private final JPanel viewPanel;
    private final JButton viewToggleButton;
    private boolean showingIconView = true;

    // ---- Navigation history ----
    private final transient Deque<File> backStack = new ArrayDeque<>();
    private final transient Deque<File> forwardStack = new ArrayDeque<>();

    // ---- Clipboard state ----
    private File clipboardSource = null;
    private boolean clipboardIsCut = false;

    // ---- Toolbar buttons ----
    private final JButton backButton = new JButton("\u25C0");
    private final JButton forwardButton = new JButton("\u25B6");
    private final JButton upButton = new JButton("\u2191 Up");
    private final JButton newFileButton = new JButton("+ File");
    private final JButton newFolderButton = new JButton("+ Folder");
    private final JButton refreshButton = new JButton("\u21BB");

    // ---- Actions ----
    private final transient Action openAction = new AbstractAction() { private static final long serialVersionUID = 1L; public void actionPerformed(ActionEvent e) { openSelected(); } };
    private final transient Action deleteAction = new AbstractAction() { private static final long serialVersionUID = 1L; public void actionPerformed(ActionEvent e) { deleteSelected(); } };
    private final transient Action renameAction = new AbstractAction() { private static final long serialVersionUID = 1L; public void actionPerformed(ActionEvent e) { renameSelected(); } };
    private final transient Action copyAction = new AbstractAction() { private static final long serialVersionUID = 1L; public void actionPerformed(ActionEvent e) { copySelected(); } };
    private final transient Action cutAction = new AbstractAction() { private static final long serialVersionUID = 1L; public void actionPerformed(ActionEvent e) { cutSelected(); } };
    private final transient Action pasteAction = new AbstractAction() { private static final long serialVersionUID = 1L; public void actionPerformed(ActionEvent e) { pasteFiles(); } };
    private final transient Action refreshAction = new AbstractAction() { private static final long serialVersionUID = 1L; public void actionPerformed(ActionEvent e) { refreshList(); } };
    private final transient Action goUpAction = new AbstractAction() { private static final long serialVersionUID = 1L; public void actionPerformed(ActionEvent e) { goUp(); } };
    private final transient Action goBackAction = new AbstractAction() { private static final long serialVersionUID = 1L; public void actionPerformed(ActionEvent e) { goBack(); } };
    private final transient Action goForwardAction = new AbstractAction() { private static final long serialVersionUID = 1L; public void actionPerformed(ActionEvent e) { goForward(); } };

    // ==========================================

    public FileSystemPanel() {
        this.setPreferredSize(new Dimension(panelWidth, panelHeight));
        this.setMinimumSize(new Dimension(SettingsManager.getScaledSize(200), SettingsManager.getScaledSize(60)));
        this.setBackground(new Color(30, 30, 30));
        this.setDoubleBuffered(true);
        this.setLayout(new BorderLayout());

        currentDirectory = new File(System.getProperty("user.dir"));

        // ---------- View toggle button (must init BEFORE createToolbar) ----------
        viewToggleButton = new JButton("\uD83D\uDCC1 Icons");
        styleButton(viewToggleButton);
        viewToggleButton.addActionListener(e -> toggleView());

        // ---------- Toolbar ----------
        JPanel toolbar = createToolbar();
        this.add(toolbar, BorderLayout.NORTH);

        // ---------- Icon view (JList with custom renderer) ----------
        iconListModel = new DefaultListModel<>();
        iconList = new JList<>(iconListModel);
        iconList.setBackground(new Color(38, 38, 38));
        iconList.setForeground(Color.WHITE);
        iconList.setSelectionBackground(new Color(75, 110, 175));
        iconList.setSelectionForeground(Color.WHITE);
        iconList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        iconList.setLayoutOrientation(JList.HORIZONTAL_WRAP);
        iconList.setVisibleRowCount(-1);
        iconList.setFixedCellWidth(SettingsManager.getScaledSize(100));
        iconList.setFixedCellHeight(SettingsManager.getScaledSize(110));
        iconList.setCellRenderer(new FileIconRenderer());
        JScrollPane iconScroll = new JScrollPane(iconList);
        iconScroll.getViewport().setBackground(new Color(38, 38, 38));
        iconScroll.setBorder(BorderFactory.createLineBorder(new Color(60, 60, 60)));

        // ---------- Details view (JTable) ----------
        tableModel = new FileTableModel();
        fileTable = new JTable(tableModel);
        fileTable.setBackground(new Color(40, 40, 40));
        fileTable.setForeground(Color.LIGHT_GRAY);
        fileTable.setGridColor(new Color(60, 60, 60));
        fileTable.setSelectionBackground(new Color(75, 110, 175));
        fileTable.setSelectionForeground(Color.WHITE);
        fileTable.setRowHeight(SettingsManager.getScaledSize(26));
        fileTable.setShowGrid(true);
        fileTable.setIntercellSpacing(new Dimension(SettingsManager.getScaledSize(1), SettingsManager.getScaledSize(1)));
        fileTable.setFillsViewportHeight(true);
        fileTable.getTableHeader().setReorderingAllowed(false);
        fileTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        fileTable.setAutoCreateRowSorter(false); // we sort manually

        // Column widths
        fileTable.getColumnModel().getColumn(0).setPreferredWidth(SettingsManager.getScaledSize(280));
        fileTable.getColumnModel().getColumn(1).setPreferredWidth(SettingsManager.getScaledSize(80));
        fileTable.getColumnModel().getColumn(2).setPreferredWidth(SettingsManager.getScaledSize(80));
        fileTable.getColumnModel().getColumn(3).setPreferredWidth(SettingsManager.getScaledSize(140));
        fileTable.getColumnModel().getColumn(0).setCellRenderer(new FileNameRenderer());
        fileTable.setDefaultRenderer(String.class, new AlternatingRowRenderer());

        // Sort on header click
        fileTable.getTableHeader().addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                int col = fileTable.columnAtPoint(e.getPoint());
                if (col < 0) return;
                boolean asc;
                if (tableModel.getSortKey().ordinal() == col) {
                    asc = !tableModel.isSortAscending();
                } else {
                    asc = true;
                }
                int modelCol = fileTable.convertColumnIndexToModel(col);
                tableModel.sortByColumn(modelCol, asc);
            }
        });

        JScrollPane tableScroll = new JScrollPane(fileTable);
        tableScroll.getViewport().setBackground(new Color(40, 40, 40));
        tableScroll.setBorder(BorderFactory.createLineBorder(new Color(60, 60, 60)));

        // ---------- View panel (CardLayout to swap views) ----------
        viewCardLayout = new CardLayout();
        viewPanel = new JPanel(viewCardLayout);
        viewPanel.setBackground(new Color(38, 38, 38));
        viewPanel.add(iconScroll, ICON_VIEW);
        viewPanel.add(tableScroll, DETAILS_VIEW);
        this.add(viewPanel, BorderLayout.CENTER);

        // ---------- Status bar ----------
        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBackground(new Color(50, 50, 50));
        statusBar.setBorder(new EmptyBorder(2, 6, 2, 6));
        pathLabel = new JLabel(" ");
        pathLabel.setForeground(Color.LIGHT_GRAY);
        pathLabel.setFont(pathLabel.getFont().deriveFont((float)SettingsManager.getScaledSize(11)));
        statusLabel = new JLabel(" ");
        statusLabel.setForeground(new Color(180, 180, 180));
        statusLabel.setFont(statusLabel.getFont().deriveFont((float)SettingsManager.getScaledSize(11)));
        statusBar.add(pathLabel, BorderLayout.WEST);
        statusBar.add(statusLabel, BorderLayout.EAST);
        this.add(statusBar, BorderLayout.SOUTH);

        // ---------- Setup ----------
        setupListeners();
        setupKeyboardShortcuts();

        // Initial load
        refreshList();
        updateNavButtons();
    }

    // ==========================================
    // TOOLBAR
    // ==========================================

    private JPanel createToolbar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(new Color(50, 50, 50));
        bar.setBorder(new EmptyBorder(4, 4, 4, 4));

        JPanel left = new JPanel();
        left.setBackground(new Color(50, 50, 50));
        left.setLayout(new BoxLayout(left, BoxLayout.X_AXIS));

        styleButton(backButton);
        backButton.setToolTipText("Back (Alt+Left)");
        backButton.addActionListener(e -> goBack());
        left.add(backButton);

        styleButton(forwardButton);
        forwardButton.setToolTipText("Forward (Alt+Right)");
        forwardButton.addActionListener(e -> goForward());
        left.add(forwardButton);

        left.add(Box.createHorizontalStrut(4));

        styleButton(upButton);
        upButton.setToolTipText("Go up one directory (Alt+Up)");
        upButton.addActionListener(e -> goUp());
        left.add(upButton);

        left.add(Box.createHorizontalStrut(10));

        styleButton(newFileButton);
        newFileButton.setToolTipText("New File (Ctrl+N)");
        newFileButton.addActionListener(e -> createNewFile());
        left.add(newFileButton);

        styleButton(newFolderButton);
        newFolderButton.setToolTipText("New Folder (Ctrl+Shift+N)");
        newFolderButton.addActionListener(e -> createNewFolder());
        left.add(newFolderButton);

        left.add(Box.createHorizontalStrut(4));

        styleButton(refreshButton);
        refreshButton.setToolTipText("Refresh (F5)");
        refreshButton.addActionListener(e -> refreshList());
        left.add(refreshButton);

        left.add(Box.createHorizontalStrut(10));

        left.add(viewToggleButton);

        bar.add(left, BorderLayout.WEST);
        return bar;
    }

    private static void styleButton(JButton b) {
        b.setFont(b.getFont().deriveFont((float)SettingsManager.getScaledSize(11)));
        b.setBackground(new Color(70, 70, 70));
        b.setForeground(Color.WHITE);
        b.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(90, 90, 90)),
            new EmptyBorder(3, 8, 3, 8)
        ));
        b.setFocusPainted(false);
        b.setOpaque(true);
    }

    // ==========================================
    // VIEW TOGGLE
    // ==========================================

    private void toggleView() {
        showingIconView = !showingIconView;
        if (showingIconView) {
            viewCardLayout.show(viewPanel, ICON_VIEW);
            viewToggleButton.setText("\uD83D\uDCCB Details");
            viewToggleButton.setToolTipText("Switch to Details View");
        } else {
            viewCardLayout.show(viewPanel, DETAILS_VIEW);
            viewToggleButton.setText("\uD83D\uDCC1 Icons");
            viewToggleButton.setToolTipText("Switch to Icon View");
        }
        refreshList();
    }

    // ==========================================
    // LISTENERS
    // ==========================================

    private void setupListeners() {
        // Icon list listeners
        iconList.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                // Resolve the File at the click location directly from the model
                int idx = iconList.locationToIndex(e.getPoint());
                if (idx >= 0 && idx < iconListModel.getSize()) {
                    File clickedFile = iconListModel.getElementAt(idx);
                    iconList.setSelectedValue(clickedFile, true);
                }
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    openSelected();
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    showContextMenu(e.getX(), e.getY());
                }
            }
        });

        // Table listeners
        fileTable.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    openSelected();
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    int row = fileTable.rowAtPoint(e.getPoint());
                    if (row >= 0) {
                        fileTable.setRowSelectionInterval(row, row);
                    }
                    showContextMenu(e.getX(), e.getY());
                }
            }
        });

        // Arrow key navigation for icon list: Enter to open
        iconList.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    openSelected();
                }
            }
        });
    }

    private void setupKeyboardShortcuts() {
        // Apply shortcuts to both components
        JComponent[] comps = { iconList, fileTable };
        for (JComponent comp : comps) {
            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
            comp.getActionMap().put("open", openAction);

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "delete");
            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0), "delete");
            comp.getActionMap().put("delete", deleteAction);

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0), "rename");
            comp.getActionMap().put("rename", renameAction);

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_C, java.awt.event.InputEvent.CTRL_DOWN_MASK), "copy");
            comp.getActionMap().put("copy", copyAction);

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_X, java.awt.event.InputEvent.CTRL_DOWN_MASK), "cut");
            comp.getActionMap().put("cut", cutAction);

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_V, java.awt.event.InputEvent.CTRL_DOWN_MASK), "paste");
            comp.getActionMap().put("paste", pasteAction);

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "refresh");
            comp.getActionMap().put("refresh", refreshAction);

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_N, java.awt.event.InputEvent.CTRL_DOWN_MASK), "newFile");
            comp.getActionMap().put("newFile", new AbstractAction() { public void actionPerformed(ActionEvent e) { createNewFile(); } });

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_N, java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK), "newFolder");
            comp.getActionMap().put("newFolder", new AbstractAction() { public void actionPerformed(ActionEvent e) { createNewFolder(); } });

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, java.awt.event.InputEvent.ALT_DOWN_MASK), "goBack");
            comp.getActionMap().put("goBack", goBackAction);

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, java.awt.event.InputEvent.ALT_DOWN_MASK), "goForward");
            comp.getActionMap().put("goForward", goForwardAction);

            comp.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, java.awt.event.InputEvent.ALT_DOWN_MASK), "goUp");
            comp.getActionMap().put("goUp", goUpAction);
        }
    }

    // ==========================================
    // CONTEXT MENU
    // ==========================================

    private void showContextMenu(int x, int y) {
        JPopupMenu menu = new JPopupMenu();
        menu.setBackground(new Color(50, 50, 50));
        menu.setBorder(BorderFactory.createLineBorder(new Color(80, 80, 80)));

        boolean hasSelection = getSelectedFile() != null;

        // Check if paste is available from either internal clipboard or OS system clipboard
        boolean canPaste = clipboardSource != null || hasFilesOnSystemClipboard();

        JMenuItem openItem = styleMenuItem("Open", hasSelection);
        if (hasSelection) openItem.addActionListener(e -> openSelected());
        menu.add(openItem);

        menu.addSeparator();

        JMenuItem cutItem = styleMenuItem("Cut", hasSelection);
        if (hasSelection) cutItem.addActionListener(e -> cutSelected());
        menu.add(cutItem);

        JMenuItem copyItem = styleMenuItem("Copy", hasSelection);
        if (hasSelection) copyItem.addActionListener(e -> copySelected());
        menu.add(copyItem);

        JMenuItem pasteItem = styleMenuItem("Paste", canPaste);
        pasteItem.addActionListener(e -> pasteFiles());
        menu.add(pasteItem);

        menu.addSeparator();

        JMenuItem renameItem = styleMenuItem("Rename", hasSelection);
        if (hasSelection) renameItem.addActionListener(e -> renameSelected());
        menu.add(renameItem);

        JMenuItem deleteItem = styleMenuItem("Delete", hasSelection);
        if (hasSelection) deleteItem.addActionListener(e -> deleteSelected());
        menu.add(deleteItem);

        menu.addSeparator();

        JMenuItem newFileItem = styleMenuItem("New File", true);
        newFileItem.addActionListener(e -> createNewFile());
        menu.add(newFileItem);

        JMenuItem newFolderItem = styleMenuItem("New Folder", true);
        newFolderItem.addActionListener(e -> createNewFolder());
        menu.add(newFolderItem);

        // Show on the correct component
        if (showingIconView) {
            menu.show(iconList, x, y);
        } else {
            menu.show(fileTable, x, y);
        }
    }

    private static JMenuItem styleMenuItem(String text, boolean enabled) {
        JMenuItem item = new JMenuItem(text);
        item.setEnabled(enabled);
        item.setBackground(new Color(50, 50, 50));
        item.setForeground(Color.WHITE);
        item.setBorder(new EmptyBorder(4, 12, 4, 12));
        item.setFont(item.getFont().deriveFont((float)SettingsManager.getScaledSize(12)));
        return item;
    }

    // ==========================================
    // ACTIONS: Navigation
    // ==========================================

    private void goUp() {
        File parent = currentDirectory.getParentFile();
        if (parent != null) {
            backStack.push(currentDirectory);
            forwardStack.clear();
            currentDirectory = parent;
            refreshList();
            updateNavButtons();
        }
    }

    private void goBack() {
        if (backStack.isEmpty()) return;
        forwardStack.push(currentDirectory);
        currentDirectory = backStack.pop();
        refreshList();
        updateNavButtons();
    }

    private void goForward() {
        if (forwardStack.isEmpty()) return;
        backStack.push(currentDirectory);
        currentDirectory = forwardStack.pop();
        refreshList();
        updateNavButtons();
    }

    private void updateNavButtons() {
        backButton.setEnabled(!backStack.isEmpty());
        forwardButton.setEnabled(!forwardStack.isEmpty());
    }

    // ==========================================
    // ACTIONS: Open
    // ==========================================

    private void openSelected() {
        File file = getSelectedFile();
        if (file == null) return;

        if (file.isDirectory()) {
            backStack.push(currentDirectory);
            forwardStack.clear();
            currentDirectory = file;
            refreshList();
            updateNavButtons();
        } else if (file.isFile()) {
            if (file.getName().endsWith("_scene.json")) {
                Main.loadSceneFromFile(file.getAbsolutePath());
            } else {
                try {
                    if (Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().open(file);
                    } else {
                        JOptionPane.showMessageDialog(this,
                            "Cannot open file: " + file.getName(),
                            "Open File", JOptionPane.INFORMATION_MESSAGE);
                    }
                } catch (IOException ex) {
                    JOptionPane.showMessageDialog(this,
                        "Failed to open file: " + ex.getMessage(),
                        "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }
    }

    // ==========================================
    // ACTIONS: Clipboard
    // ==========================================

    private void copySelected() {
        File file = getSelectedFile();
        if (file == null) return;
        clipboardSource = file;
        clipboardIsCut = false;
        statusLabel.setText("Copied: " + file.getName());
    }

    private void cutSelected() {
        File file = getSelectedFile();
        if (file == null) return;
        clipboardSource = file;
        clipboardIsCut = true;
        statusLabel.setText("Cut: " + file.getName());
    }

    /**
     * Reads files from the OS system clipboard (e.g., from an external file manager).
     * Returns a List of files, or null if no file data is available.
     */
    @SuppressWarnings("unchecked")
    private java.util.List<File> getFilesFromSystemClipboard() {
        try {
            Clipboard systemClipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            Transferable contents = systemClipboard.getContents(this);
            if (contents == null) return null;
            if (contents.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                Object data = contents.getTransferData(DataFlavor.javaFileListFlavor);
                if (data instanceof java.util.List) {
                    return (java.util.List<File>) data;
                }
            }
        } catch (UnsupportedFlavorException | IOException | IllegalStateException e) {
            // System clipboard may be busy or contain non-file data — silently fall through
        }
        return null;
    }

    /**
     * Quickly checks if the OS system clipboard currently contains file data.
     * Used to enable/disable the Paste menu item.
     */
    private boolean hasFilesOnSystemClipboard() {
        try {
            Clipboard systemClipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            Transferable contents = systemClipboard.getContents(this);
            if (contents == null) return false;
            return contents.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        } catch (IllegalStateException e) {
            // System clipboard may be busy — treat as no files
            return false;
        }
    }

    private void pasteFiles() {
        File[] sources = null;
        boolean isCut = false;

        // 1. Try the internal clipboard first (files copied/cut within the app)
        if (clipboardSource != null) {
            if (!clipboardSource.exists()) {
                clipboardSource = null;
                statusLabel.setText("Clipboard source no longer exists");
                return;
            }
            sources = new File[]{ clipboardSource };
            isCut = clipboardIsCut;
        } else {
            // 2. Fall back to the OS system clipboard
            java.util.List<File> systemFiles = getFilesFromSystemClipboard();
            if (systemFiles != null && !systemFiles.isEmpty()) {
                sources = systemFiles.toArray(new File[0]);
            }
        }

        if (sources == null || sources.length == 0) return;

        int pastedCount = 0;
        int skippedCount = 0;

        for (File source : sources) {
            if (source == null || !source.exists()) {
                skippedCount++;
                continue;
            }

            File dest = new File(currentDirectory, source.getName());

            if (dest.exists()) {
                // Ask once for the first conflict; if the user says No, skip this file
                int choice = JOptionPane.showConfirmDialog(this,
                    "\"" + dest.getName() + "\" already exists. Overwrite?",
                    "Confirm Paste", JOptionPane.YES_NO_OPTION);
                if (choice != JOptionPane.YES_OPTION) {
                    skippedCount++;
                    continue;
                }
            }

            try {
                if (isCut) {
                    boolean ok = source.renameTo(dest);
                    if (!ok) {
                        Files.copy(source.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                        Files.delete(source.toPath());
                    }
                } else {
                    Files.copy(source.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                pastedCount++;
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this,
                    "Failed to paste \"" + source.getName() + "\": " + ex.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
                skippedCount++;
            }
        }

        // Clear internal clipboard only if we used it and the operation was a cut
        if (clipboardSource != null && clipboardIsCut) {
            clipboardSource = null;
        }

        String statusMsg;
        if (pastedCount > 0) {
            statusMsg = "Pasted " + pastedCount + " file(s)";
            if (skippedCount > 0) statusMsg += " (" + skippedCount + " skipped)";
        } else {
            statusMsg = "No files were pasted";
        }
        statusLabel.setText(statusMsg);
        refreshList();
    }

    // ==========================================
    // ACTIONS: Rename
    // ==========================================

    private void renameSelected() {
        File file = getSelectedFile();
        if (file == null) return;

        String newName = JOptionPane.showInputDialog(this,
            "Enter new name:", file.getName());
        if (newName == null || newName.trim().isEmpty()) return;

        File newFile = new File(currentDirectory, newName.trim());
        if (newFile.exists()) {
            JOptionPane.showMessageDialog(this,
                "A file with that name already exists.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        boolean ok = file.renameTo(newFile);
        if (ok) {
            refreshList();
            statusLabel.setText("Renamed to: " + newFile.getName());
        } else {
            JOptionPane.showMessageDialog(this,
                "Failed to rename file.", "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    // ==========================================
    // ACTIONS: Delete
    // ==========================================

    private void deleteSelected() {
        File file = getSelectedFile();
        if (file == null) return;

        String type = file.isDirectory() ? "folder" : "file";
        int choice = JOptionPane.showConfirmDialog(this,
            "Are you sure you want to delete " + type + " \"" + file.getName() + "\"?",
            "Confirm Delete", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) return;

        boolean ok = deleteRecursive(file);
        if (ok) {
            refreshList();
            statusLabel.setText("Deleted: " + file.getName());
        } else {
            JOptionPane.showMessageDialog(this,
                "Failed to delete " + type + ".", "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static boolean deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!deleteRecursive(child)) return false;
                }
            }
        }
        return f.delete();
    }

    // ==========================================
    // ACTIONS: Create
    // ==========================================

    private void createNewFile() {
        String fileName = JOptionPane.showInputDialog(this,
            "Enter new file name:", "New File", JOptionPane.PLAIN_MESSAGE);
        if (fileName == null || fileName.trim().isEmpty()) return;

        File newFile = new File(currentDirectory, fileName.trim());
        try {
            if (newFile.createNewFile()) {
                refreshList();
                statusLabel.setText("Created: " + newFile.getName());
                selectFile(newFile);
            } else {
                JOptionPane.showMessageDialog(this,
                    "File already exists!", "Error", JOptionPane.ERROR_MESSAGE);
            }
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this,
                "Failed to create file: " + ex.getMessage(),
                "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void createNewFolder() {
        String folderName = JOptionPane.showInputDialog(this,
            "Enter new folder name:", "New Folder", JOptionPane.PLAIN_MESSAGE);
        if (folderName == null || folderName.trim().isEmpty()) return;

        File newFolder = new File(currentDirectory, folderName.trim());
        if (newFolder.mkdir()) {
            refreshList();
            statusLabel.setText("Created folder: " + newFolder.getName());
            selectFile(newFolder);
        } else {
            JOptionPane.showMessageDialog(this,
                "Failed to create folder. It may already exist.",
                "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    // ==========================================
    // REFRESH & HELPERS
    // ==========================================

    private File getSelectedFile() {
        if (showingIconView) {
            return iconList.getSelectedValue();
        } else {
            int row = fileTable.getSelectedRow();
            if (row < 0) return null;
            int modelRow = fileTable.convertRowIndexToModel(row);
            return tableModel.getFileAt(modelRow);
        }
    }

    private void selectFile(File target) {
        if (showingIconView) {
            for (int i = 0; i < currentFiles.length; i++) {
                if (currentFiles[i].equals(target)) {
                    iconList.setSelectedIndex(i);
                    iconList.scrollRectToVisible(iconList.getCellBounds(i, i));
                    break;
                }
            }
        } else {
            for (int i = 0; i < tableModel.getRowCount(); i++) {
                if (tableModel.getFileAt(i).equals(target)) {
                    int viewRow = fileTable.convertRowIndexToView(i);
                    fileTable.setRowSelectionInterval(viewRow, viewRow);
                    fileTable.scrollRectToVisible(fileTable.getCellRect(viewRow, 0, true));
                    break;
                }
            }
        }
    }

    private void refreshList() {
        File[] allFiles = currentDirectory.listFiles();
        if (allFiles == null) allFiles = new File[0];
        // Filter out hidden files (names starting with ".")
        java.util.ArrayList<File> filtered = new java.util.ArrayList<>();
        for (File f : allFiles) {
            if (!f.getName().startsWith(".")) {
                filtered.add(f);
            }
        }
        currentFiles = filtered.toArray(new File[0]);

        pathLabel.setText(currentDirectory.getAbsolutePath());

        // Update both views
        iconListModel.clear();
        for (File f : currentFiles) {
            iconListModel.addElement(f);
        }

        tableModel.setFiles(currentFiles);

        // Status
        int dirs = 0;
        for (File f : currentFiles) {
            if (f.isDirectory()) dirs++;
        }
        statusLabel.setText(dirs + " folders, " + (currentFiles.length - dirs) + " files");
    }

    // ==========================================
    // ICON RENDERER — draws folder/file icons with Java2D
    // ==========================================

    private static class FileIconRenderer extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;
        private static final int ICON_SIZE = SettingsManager.getScaledSize(56);

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value,
                int index, boolean isSelected, boolean cellHasFocus) {

            File file = (File) value;
            JLabel label = (JLabel) super.getListCellRendererComponent(
                list, value, index, isSelected, cellHasFocus);

            // Icon + name laid out vertically
            IconPanel iconPanel = new IconPanel(file, isSelected);
            String name = file.getName();
            // Truncate long names
            int maxNameLen = Math.max(10, SettingsManager.getScaledSize(18));
            if (name.length() > maxNameLen) {
                name = name.substring(0, maxNameLen - 1) + "...";
            }
            label.setToolTipText(file.getName());

            // Use the label's text for the name
            label.setText(name);
            label.setIcon(null);
            label.setHorizontalTextPosition(JLabel.CENTER);
            label.setVerticalTextPosition(JLabel.BOTTOM);
            label.setHorizontalAlignment(JLabel.CENTER);

            // Set the icon panel as the label's icon
            label.setIcon(new javax.swing.Icon() {
            	public int getIconWidth() { return SettingsManager.getScaledSize(90); }
            	public int getIconHeight() { return ICON_SIZE + SettingsManager.getScaledSize(4); }
                public void paintIcon(Component c, Graphics g, int x, int y) {
                    iconPanel.paintIcon(g, x, y);
                }
            });

            label.setBackground(isSelected ? new Color(75, 110, 175) : new Color(38, 38, 38));
            label.setForeground(isSelected ? Color.WHITE : Color.LIGHT_GRAY);
            label.setFont(label.getFont().deriveFont((float)SettingsManager.getScaledSize(10)));
            label.setBorder(new EmptyBorder(2, 4, 4, 4));

            return label;
        }
    }

    /**
     * Paints a folder or file icon using Java2D.
     */
    private static class IconPanel {
        private final File file;
        private final boolean selected;

        IconPanel(File file, boolean selected) {
            this.file = file;
            this.selected = selected;
        }

        void paintIcon(Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);

            int s = SettingsManager.getScaledSize(56); // icon size
            if (file.isDirectory()) {
                drawFolderIcon(g2, s);
            } else {
                drawFileIcon(g2, s);
            }

            g2.dispose();
        }

        private void drawFolderIcon(Graphics2D g2, int s) {
            // Folder body
            int w = s;
            int h = (int)(s * 0.75);
            int ox = 0;
            int oy = s - h;

            // Shadow
            g2.setColor(new Color(0, 0, 0, 40));
            g2.fillRoundRect(ox + 2, oy + 2, w, h, 4, 4);

            // Folder tab
            int tabW = (int)(w * 0.3);
            int tabH = (int)(h * 0.2);
            g2.setColor(new Color(200, 170, 50));
            g2.fillRect(ox + 2, oy - tabH + 1, tabW, tabH);
            g2.setColor(new Color(180, 150, 30));
            g2.drawRect(ox + 2, oy - tabH + 1, tabW, tabH);

            // Folder body
            g2.setColor(selected ? new Color(255, 220, 100) : new Color(230, 190, 60));
            g2.fillRoundRect(ox, oy, w, h, 6, 6);

            // Outline
            g2.setColor(selected ? new Color(220, 180, 40) : new Color(180, 150, 40));
            g2.drawRoundRect(ox, oy, w, h, 6, 6);

            // Highlight
            g2.setColor(new Color(255, 255, 200, 60));
            g2.fillRoundRect(ox + 4, oy + 4, w - 8, h / 3, 4, 4);
        }

        private void drawFileIcon(Graphics2D g2, int s) {
            int w = (int)(s * 0.8);
            int h = (int)(s * 0.9);
            int ox = (s - w) / 2;
            int oy = s - h;

            // Shadow
            g2.setColor(new Color(0, 0, 0, 30));
            g2.fillRoundRect(ox + 2, oy + 2, w, h, 3, 3);

            // Page body
            g2.setColor(selected ? new Color(230, 230, 240) : new Color(210, 210, 215));
            g2.fillRoundRect(ox, oy, w, h, 4, 4);

            // Folded corner
            int cornerSize = (int)(w * 0.3);
            int[] cx = { ox + w - cornerSize, ox + w, ox + w };
            int[] cy = { oy + cornerSize, oy + cornerSize, oy };
            g2.setColor(new Color(180, 180, 185));
            g2.fillPolygon(cx, cy, 3);

            // Outline
            g2.setColor(new Color(150, 150, 155));
            g2.drawRoundRect(ox, oy, w, h, 4, 4);

            // Lines (text hint)
            g2.setColor(new Color(180, 180, 185));
            int lineY = oy + (int)(h * 0.45);
            int lineGap = 5;
            int lineW = (int)(w * 0.6);
            for (int i = 0; i < 3; i++) {
                g2.drawLine(ox + 6, lineY + i * lineGap, ox + 6 + lineW - i * 4, lineY + i * lineGap);
            }
        }
    }

    // ==========================================
    // TABLE RENDERERS (for details view)
    // ==========================================

    private class FileNameRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            int modelRow = table.convertRowIndexToModel(row);
            File f = tableModel.getFileAt(modelRow);
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                table, value, isSelected, hasFocus, row, column);

            if (f != null && f.isDirectory()) {
                label.setText("\uD83D\uDCC1  " + value);
                label.setFont(label.getFont().deriveFont(Font.BOLD, (float)SettingsManager.getScaledSize(12)));
            } else {
                label.setText("\uD83D\uDCC4  " + value);
                label.setFont(label.getFont().deriveFont(Font.PLAIN, (float)SettingsManager.getScaledSize(12)));
            }

            if (!isSelected) {
                label.setBackground(row % 2 == 0 ? new Color(45, 45, 45) : new Color(40, 40, 40));
            }
            label.setBorder(new EmptyBorder(0, 4, 0, 4));
            return label;
        }
    }

    private class AlternatingRowRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                table, value, isSelected, hasFocus, row, column);
            label.setFont(label.getFont().deriveFont((float)SettingsManager.getScaledSize(11)));
            if (!isSelected) {
                label.setBackground(row % 2 == 0 ? new Color(45, 45, 45) : new Color(40, 40, 40));
            }
            label.setBorder(new EmptyBorder(0, 6, 0, 6));
            return label;
        }
    }
}