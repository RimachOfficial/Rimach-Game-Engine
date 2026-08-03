package main;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.text.DefaultCaret;

/**
 * A dedicated console panel that displays text output (e.g. compiler messages,
 * runtime logs, debug info) in a scrollable, non-editable text area.
 * 
 * <p>This panel follows the separation of concerns principle by isolating the
 * console display from the components that produce output. It can be reused
 * for any type of textual log or status message.</p>
 */
public class ConsolePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private static ConsolePanel instance;

    private final JTextArea textArea;

    /**
     * Returns {@code true} when the console has been created and can accept
     * text. Standalone launches (StandalonePlayer / exported games) never
     * create the editor ConsolePanel, so logging drops safely instead of
     * constructing Swing components on a non-EDT game thread (which previously
     * deadlocked standalone clients against Swing's AWTTreeLock).
     */
    public static boolean isConsoleAvailable() {
        return instance != null;
    }

    /**
     * Returns the singleton instance of the console panel, creating it if needed.
     * 
     * @return the shared ConsolePanel instance
     */
    public static synchronized ConsolePanel getInstance() {
        if (instance == null) {
            instance = new ConsolePanel();
        }
        return instance;
    }

    /**
     * Appends the given text to the console, followed by a newline.
     * This method is thread-safe and can be called from any thread.
     *
     * @param text the text to append
     */
    public static void writeLine(String text) {
        // In standalone mode there is no editor console — route to stdout so
        // logs are still visible in the terminal without touching Swing.
        if (instance == null) {
            System.out.println(text);
            return;
        }
        instance.appendText(text + "\n");
    }

    /**
     * Appends the given text to the console without a trailing newline.
     * This method is thread-safe and can be called from any thread.
     *
     * @param text the text to append
     */
    public static void write(String text) {
        if (instance == null) {
            System.out.print(text);
            return;
        }
        instance.appendText(text);
    }

    /**
     * Clears all text from the console. Thread-safe.
     */
    public static void clear() {
        if (instance == null) {
            return;
        }
        instance.clearText();
    }

    // -----------------------------------------------------------------------
    // Instance methods (used by the static helpers above)
    // -----------------------------------------------------------------------

    private ConsolePanel() {
        setLayout(new BorderLayout());
        setPreferredSize(new Dimension(SettingsManager.getScaledSize(600), SettingsManager.getScaledSize(200)));
        setMinimumSize(new Dimension(SettingsManager.getScaledSize(200), SettingsManager.getScaledSize(80)));

        int scaledFontSize = Math.max(9, SettingsManager.getScaledSize(12));
        textArea = new JTextArea();
        textArea.setEditable(false);
        textArea.setFont(new Font("Monospaced", Font.PLAIN, scaledFontSize));
        textArea.setBackground(new Color(30, 30, 30));
        textArea.setForeground(new Color(220, 220, 220));
        textArea.setCaretColor(Color.WHITE);

        // Auto-scroll to the bottom when new text is appended
        DefaultCaret caret = (DefaultCaret) textArea.getCaret();
        caret.setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);

        JScrollPane scrollPane = new JScrollPane(textArea);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_ALWAYS);
        add(scrollPane, BorderLayout.CENTER);
    }

    private void appendText(String text) {
        SwingUtilities.invokeLater(() -> {
            textArea.append(text);
        });
    }

    private void clearText() {
        SwingUtilities.invokeLater(() -> {
            textArea.setText("");
        });
    }
}