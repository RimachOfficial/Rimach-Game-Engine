package engine.story.command;

/** Hears every command that ran, after it ran. Game rules like scoring listen here. */
@FunctionalInterface
public interface CommandListener {

    /** @param command the command that just ran */
    void commandRan(ParsedCommand command);
}
