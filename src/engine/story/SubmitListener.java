package engine.story;

/** Hears a line the player entered in a text input box. */
@FunctionalInterface
public interface SubmitListener {

    /** @param text the entered line, trimmed and never empty */
    void submitted(String text);
}
