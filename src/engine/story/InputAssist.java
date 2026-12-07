package engine.story;

import java.util.List;

/**
 * Helps a text input box while the player types: what could come next, and
 * which words are understood. A command system implements it; the input box
 * only asks, so it never needs to know what a command is.
 */
public interface InputAssist {

    /**
     * @param text everything typed so far
     * @return completions, best first (empty for none)
     */
    List<Suggestion> suggest(String text);

    /**
     * @param text everything typed so far
     * @return the words of {@code text} and what kind each is, in order
     */
    List<WordSpan> classify(String text);
}
