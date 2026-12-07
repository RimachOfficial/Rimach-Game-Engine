package engine.story;

/**
 * A run of typed input and what kind of word it is.
 *
 * @param start index of its first character
 * @param end   index after its last character
 * @param kind  what the word is
 */
public record WordSpan(int start, int end, WordKind kind) {}
