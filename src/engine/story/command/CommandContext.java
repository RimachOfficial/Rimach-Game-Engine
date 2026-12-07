package engine.story.command;

import engine.ScriptObject;

/** What a command can reach while it runs. */
public interface CommandContext {

    /** Tells the player something, in the story log. */
    void say(String text);

    /**
     * @return the first script of this type in the playing scene, or {@code null}
     */
    <T extends ScriptObject> T find(Class<T> type);
}
