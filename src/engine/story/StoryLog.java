package engine.story;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The running story: what the game said and what the player typed, in order.
 * <p>
 * It only holds text and tells listeners about new entries; drawing it is
 * {@code UIStoryLogComponent}'s job. It writes into the list it is given, so
 * that list can be a saved field of a script.
 * </p>
 */
public final class StoryLog {

    /** Who an entry is from. */
    public enum Speaker { PLAYER, NARRATOR }

    /**
     * One entry of the story.
     *
     * @param speaker who said it
     * @param text    what was said; may hold line breaks
     */
    public record Entry(Speaker speaker, String text) {}

    /** Entries kept when no limit is set. */
    public static final int DEFAULT_LIMIT = 500;

    private final List<Entry> entries;
    private final List<StoryLogListener> listeners = new CopyOnWriteArrayList<>();
    private int limit = DEFAULT_LIMIT;

    /** @param backing the list entries are kept in (a saved field, for example) */
    public StoryLog(List<Entry> backing) {
        this.entries = backing;
    }

    /** Adds what the game says. */
    public void narrate(String text) {
        add(new Entry(Speaker.NARRATOR, text != null ? text : ""));
    }

    /** Adds what the player typed or chose. */
    public void player(String text) {
        add(new Entry(Speaker.PLAYER, text != null ? text : ""));
    }

    /** @return the entries, oldest first (read-only) */
    public List<Entry> entries() {
        return Collections.unmodifiableList(entries);
    }

    /** Keeps at most {@code limit} entries, dropping the oldest. */
    public void setLimit(int limit) {
        this.limit = Math.max(1, limit);
        trim();
    }

    public void clear() {
        entries.clear();
    }

    public void addListener(StoryLogListener listener) {
        if (listener != null) listeners.add(listener);
    }

    public void removeListener(StoryLogListener listener) {
        listeners.remove(listener);
    }

    private void add(Entry entry) {
        entries.add(entry);
        trim();
        for (StoryLogListener l : listeners) l.entryAdded(entry);
    }

    private void trim() {
        while (entries.size() > limit) entries.remove(0);
    }
}
