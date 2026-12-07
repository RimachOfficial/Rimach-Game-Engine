package engine.story;

/** Hears each entry added to a {@link StoryLog}. */
@FunctionalInterface
public interface StoryLogListener {

    /** @param entry the entry just added */
    void entryAdded(StoryLog.Entry entry);
}
