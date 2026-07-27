package main;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.io.File;
import java.io.IOException;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * Export Project dialog — the UI frontend to {@code export_game.sh}.
 * <p>
 * Accessible from File → Export Project... in the editor menu.
 * Lets the user pick a scene, set a game name, and run the export
 * pipeline, with live console output shown in a text area.
 * </p>
 */
@SuppressWarnings("this-escape")
public class ExportDialog extends JDialog {
    private static final long serialVersionUID = 1L;

    // ==========================================
    // CONSTANTS
    // ==========================================

    private static final int DIALOG_WIDTH  = 700;
    private static final int DIALOG_HEIGHT = 500;

    // ==========================================
    // STATE
    // ==========================================

    private final JComboBox<String> sceneCombo;
    private final JTextField nameField;
    private final JComboBox<String> platformCombo;
    private final JCheckBox debugCheckbox;
    private final JTextArea outputArea;
    private final JButton exportBtn;
    private final JButton closeBtn;

    private transient Process exportProcess;

    // ==========================================
    // FACTORY
    // ==========================================

    /**
     * Opens the export dialog, modal over the given parent frame.
     *
     * @param parent the main editor window
     */
    public static void open(JFrame parent) {
        ExportDialog dialog = new ExportDialog(parent);
        dialog.setVisible(true);
    }

    // ==========================================
    // CONSTRUCTION
    // ==========================================

    private ExportDialog(JFrame parent) {
        super(parent, "Export Project", true);
        setLayout(new BorderLayout());
        setSize(DIALOG_WIDTH, DIALOG_HEIGHT);
        setLocationRelativeTo(parent);
        setResizable(true);
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        // ---- Top: Configuration panel ----
        JPanel configPanel = new JPanel(new GridLayout(0, 2, 8, 8));
        configPanel.setBorder(new EmptyBorder(12, 12, 8, 12));

        // Scene selection
        configPanel.add(new JLabel(" Scene file:"));
        sceneCombo = new JComboBox<>();
        populateSceneCombo();
        configPanel.add(sceneCombo);

        // Game name
        configPanel.add(new JLabel(" Game name:"));
        nameField = new JTextField("MyGame");
        configPanel.add(nameField);

        // Target platform
        configPanel.add(new JLabel(" Platform:"));
        platformCombo = new JComboBox<>(new String[]{"Linux", "Windows"});
        configPanel.add(platformCombo);

        // Debug mode checkbox
        debugCheckbox = new JCheckBox("Debug Build (FPS / frame time overlay)");
        debugCheckbox.setToolTipText("Enables debug HUD showing FPS, frame time, and tick profiling");
        configPanel.add(new JLabel(""));
        configPanel.add(debugCheckbox);

        add(configPanel, BorderLayout.NORTH);

        // ---- Center: Console output ----
        outputArea = new JTextArea();
        outputArea.setEditable(false);
        outputArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        outputArea.setBackground(Color.BLACK);
        outputArea.setForeground(new Color(0x00FF00));
        outputArea.setBorder(new EmptyBorder(4, 4, 4, 4));
        JScrollPane scrollPane = new JScrollPane(outputArea);
        scrollPane.setPreferredSize(new Dimension(DIALOG_WIDTH - 40, 280));
        add(scrollPane, BorderLayout.CENTER);

        // ---- Bottom: Buttons ----
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));

        exportBtn = new JButton("Export");
        exportBtn.addActionListener(e -> startExport());

        closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dispose());

        buttonPanel.add(exportBtn);
        buttonPanel.add(closeBtn);
        add(buttonPanel, BorderLayout.SOUTH);
    }

    // ==========================================
    // SCENE SCANNING
    // ==========================================

    /** Fills the combo box with {@code *_scene.json} files from the scenes/ directory. */
    private void populateSceneCombo() {
        sceneCombo.removeAllItems();

        File scenesDir = new File("scenes");
        if (!scenesDir.isDirectory()) {
            sceneCombo.addItem("(no scenes/ directory found)");
            return;
        }

        File[] files = scenesDir.listFiles((d, name) -> name.endsWith("_scene.json"));
        if (files == null || files.length == 0) {
            sceneCombo.addItem("(no scene files found)");
            return;
        }

        for (File f : files) {
            sceneCombo.addItem(f.getName());
        }

        // Select DEMO_scene.json if present
        sceneCombo.setSelectedItem("DEMO_scene.json");
    }

    // ==========================================
    // EXPORT
    // ==========================================

    private void startExport() {
        // Validate inputs
        String sceneName = (String) sceneCombo.getSelectedItem();
        if (sceneName == null || sceneName.startsWith("(")) {
            JOptionPane.showMessageDialog(this,
                "Please select a valid scene file.", "Export Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        String gameName = nameField.getText().trim();
        if (gameName.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                "Please enter a game name.", "Export Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // Disable the button to prevent double-runs
        exportBtn.setEnabled(false);
        outputArea.setText("");

        // Determine platform arg
        String platformArg = platformCombo.getSelectedItem().toString().toLowerCase();

        // Build the command: ./export_game.sh --scene scenes/<file> --name <name> --platform <platform>
        String scenePath = "scenes/" + sceneName;
        java.util.List<String> command = new java.util.ArrayList<>();
        command.add("./export_game.sh");
        command.add("--scene");
        command.add(scenePath);
        command.add("--name");
        command.add(gameName);
        command.add("--platform");
        command.add(platformArg);
        if (debugCheckbox.isSelected()) {
            command.add("--debug");
        }
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(new File(System.getProperty("user.dir")));
        pb.redirectErrorStream(true);

        // Run in a background thread so the UI stays responsive
        Thread worker = new Thread(() -> runExport(pb), "ExportWorker");
        worker.setDaemon(true);
        worker.start();
    }

    private void runExport(ProcessBuilder pb) {
        try {
            exportProcess = pb.start();

            // Read output line-by-line and stream to the text area
            try (java.io.BufferedReader reader =
                    new java.io.BufferedReader(new java.io.InputStreamReader(exportProcess.getInputStream()))) {

                String line;
                while ((line = reader.readLine()) != null) {
                    final String text = line;
                    SwingUtilities.invokeLater(() -> {
                        outputArea.append(text + "\n");
                        // Auto-scroll to the bottom
                        outputArea.setCaretPosition(outputArea.getDocument().getLength());
                    });
                }
            }

            int exitCode = exportProcess.waitFor();
            final String exitMsg = "\n--- Export process exited with code " + exitCode + " ---\n";
            SwingUtilities.invokeLater(() -> {
                outputArea.append(exitMsg);
                outputArea.setCaretPosition(outputArea.getDocument().getLength());
                if (exitCode == 0) {
                    // Show a brief success popup
                    JOptionPane.showMessageDialog(this,
                        "Export completed successfully!\n"
                        + "Native executable created in dist/" + nameField.getText().trim() + "/",
                        "Export Complete", JOptionPane.INFORMATION_MESSAGE);
                } else {
                    JOptionPane.showMessageDialog(this,
                        "Export failed with exit code " + exitCode
                        + ".\nCheck the console output for details.",
                        "Export Failed", JOptionPane.ERROR_MESSAGE);
                }
            });

        } catch (IOException e) {
            SwingUtilities.invokeLater(() -> {
                outputArea.append("ERROR: Could not launch export_game.sh — " + e.getMessage() + "\n");
                JOptionPane.showMessageDialog(this,
                    "Failed to start the export process.\n"
                    + "Make sure export_game.sh exists and is executable.",
                    "Export Error", JOptionPane.ERROR_MESSAGE);
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            SwingUtilities.invokeLater(() -> exportBtn.setEnabled(true));
            exportProcess = null;
        }
    }
}