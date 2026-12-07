package engine.story;

/**
 * Hears what happens in a text adventure's World. Game rules (scoring,
 * winning, a boss appearing) listen here instead of polling the World.
 */
public interface WorldListener {

    /**
     * The player walked into a room and it was described.
     *
     * @param room       the room's name
     * @param firstVisit {@code true} the first time the player is here
     */
    default void roomEntered(String room, boolean firstVisit) {}

    /** The player picked an item up. */
    default void itemTaken(String item) {}

    /** The player put an item down in {@code room}. */
    default void itemDropped(String item, String room) {}
}
