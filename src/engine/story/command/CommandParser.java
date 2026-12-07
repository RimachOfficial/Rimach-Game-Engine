package engine.story.command;

import java.util.List;
import java.util.Map;

/**
 * Turns a typed line into a {@link ParsedCommand}: a verb, then an optional
 * object of one or more words. Case and extra spaces don't matter, a whole
 * line can be a shortcut ("n" for "go north"), and object words go through
 * the {@link Vocabulary}.
 */
public final class CommandParser {

    /** The reply to a line whose verb no command knows. */
    public static final String UNKNOWN_VERB = "I don't understand that.";

    /**
     * What a line parsed to: a command, or the reply that explains why not.
     *
     * @param command the parsed command, or {@code null}
     * @param error   the reply when it didn't parse, or {@code null}
     */
    public record Result(ParsedCommand command, String error) {
        public boolean ok() { return command != null; }
    }

    private final List<Command> commands;
    private final Vocabulary vocabulary;
    private final Map<String, String> shortcuts;

    /**
     * @param commands   the commands, read each time (may change later)
     * @param vocabulary the object words
     * @param shortcuts  whole lines and what they stand for, normalized
     */
    public CommandParser(List<Command> commands, Vocabulary vocabulary, Map<String, String> shortcuts) {
        this.commands = commands;
        this.vocabulary = vocabulary;
        this.shortcuts = shortcuts;
    }

    /** @return {@code text} in lower case, trimmed, with single spaces */
    public static String normalize(String text) {
        return text == null ? "" : text.trim().toLowerCase().replaceAll("\\s+", " ");
    }

    /** @return the line with a whole-line shortcut expanded */
    public String expand(String input) {
        String line = normalize(input);
        String expanded = shortcuts.get(line);
        return expanded != null ? expanded : line;
    }

    /** @return the command started by {@code verb}, or {@code null} */
    public Command commandFor(String verb) {
        for (Command c : commands) if (c.verbs().contains(verb)) return c;
        return null;
    }

    /**
     * @param input   the typed line
     * @param context passed to {@link Command#objects} to check the object fits now
     */
    public Result parse(String input, CommandContext context) {
        String line = expand(input);
        if (line.isEmpty()) return new Result(null, UNKNOWN_VERB);
        int space = line.indexOf(' ');
        String verb = space < 0 ? line : line.substring(0, space);
        String rest = space < 0 ? "" : line.substring(space + 1);
        Command command = commandFor(verb);
        if (command == null) return new Result(null, UNKNOWN_VERB);
        if (!command.takesObject()) return new Result(new ParsedCommand(command, verb, null, line), null);
        if (rest.isEmpty()) return new Result(null, command.missingObjectReply(verb));
        String object = vocabulary.canonical(rest);
        if (object == null && command.objects(context).contains(rest)) object = rest;   // a word only the command knows
        if (object == null) return new Result(null, "I don't know what \"" + rest + "\" is.");
        if (!command.objects(context).contains(object)) {
            return new Result(null, command.unfitObjectReply(verb, object));
        }
        return new Result(new ParsedCommand(command, verb, object, line), null);
    }
}
