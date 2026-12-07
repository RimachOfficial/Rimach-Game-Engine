package engine.story.command;

/**
 * A line the player entered, understood.
 *
 * @param command the command it runs
 * @param verb    the verb as typed, lower case, like "move"
 * @param object  the object's canonical word, like "toe" for "frog", or {@code null}
 * @param input   the whole line after shortcuts, lower case, single-spaced
 */
public record ParsedCommand(Command command, String verb, String object, String input) {}
