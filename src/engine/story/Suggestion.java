package engine.story;

/**
 * A possible completion of what the player is typing.
 *
 * @param text  the whole input if the suggestion is taken, like "go north"
 * @param label what the suggestion list shows, like "north"
 */
public record Suggestion(String text, String label) {}
