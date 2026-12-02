package engine;

import java.util.function.Consumer;
import javax.swing.Timer;

/**
 * Reveals text one character at a time, for label and chat-box components.
 * <p>
 * Each step runs on the Swing event thread every {@link #CHAR_INTERVAL_MS}
 * milliseconds and passes the text revealed so far to the given setter.
 * </p>
 */
public final class TypewriterEffect {

    /** Delay between characters, in milliseconds. */
    public static final int CHAR_INTERVAL_MS = 30;

    private TypewriterEffect() {}

    /**
     * Starts revealing {@code fullText}. The setter receives "" first, then one more
     * character on each step until the whole text is shown.
     *
     * @param fullText the text to reveal
     * @param setter   receives the text revealed so far
     * @return the running timer (stop it to cancel the effect)
     */
    public static Timer start(String fullText, Consumer<String> setter) {
        String text = fullText != null ? fullText : "";
        setter.accept("");
        StringBuilder shown = new StringBuilder();
        Timer timer = new Timer(CHAR_INTERVAL_MS, e -> {
            if (shown.length() < text.length()) {
                shown.append(text.charAt(shown.length()));
                setter.accept(shown.toString());
            } else {
                ((Timer) e.getSource()).stop();
            }
        });
        timer.start();
        return timer;
    }
}
