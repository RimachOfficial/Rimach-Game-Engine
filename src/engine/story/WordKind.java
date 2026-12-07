package engine.story;

/** What a word of typed input is, for colouring it while the player types. */
public enum WordKind {
    /** A word that starts a command, like "go" or "take". */
    VERB,
    /** A word the command it follows understands, like "north" after "go". */
    OBJECT,
    /** A word the game doesn't understand here. */
    UNKNOWN
}
