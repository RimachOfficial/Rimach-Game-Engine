package engine.story.command;

import java.util.List;

/**
 * One thing the player can do, like "go", "take" or "look". A game adds a
 * command by writing a class and registering it on the scene's
 * {@code CommandProcessor}; typed lines and command buttons both reach it.
 */
public interface Command {

    /** @return a short unique name, like {@code "go"} */
    String name();

    /** @return the words that start this command, lower case, like {@code "go", "move"} */
    List<String> verbs();

    /** @return {@code true} if the command needs an object, like the direction after "go" */
    default boolean takesObject() { return false; }

    /**
     * The objects that fit this command right now, as canonical words of the
     * vocabulary: only exits that exist, only items you can take. Used to
     * accept the object, to suggest completions and to colour words.
     *
     * @param context the game the command runs in
     * @return the objects that fit now (empty if none)
     */
    default List<String> objects(CommandContext context) { return List.of(); }

    /**
     * @return {@code false} if the parsed command can't run now even though it
     *         parses; command buttons hide while this is false
     */
    default boolean canRun(ParsedCommand command, CommandContext context) { return true; }

    /** @return the reply when the object is missing, like "Go where?" */
    default String missingObjectReply(String verb) {
        return Character.toUpperCase(verb.charAt(0)) + verb.substring(1) + " what?";
    }

    /** @return the reply when a known object doesn't fit now, like "You don't see that here." */
    default String unfitObjectReply(String verb, String object) {
        return "You can't " + verb + " that.";
    }

    /**
     * Does the command. Replies go to the story with {@code context.say(...)}.
     *
     * @param command what was typed, parsed
     * @param context the game the command runs in
     */
    void execute(ParsedCommand command, CommandContext context);
}
