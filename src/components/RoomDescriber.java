package components;

/**
 * Implemented by scripts that change a room's description with the state of
 * the game: the witches after the brew is done, a poster once it's defaced.
 * Every script in the playing scene that implements it gets a turn, in scene
 * order, each time a room is described.
 */
public interface RoomDescriber {

    /**
     * @param world the World describing the room ({@code world.currentRoom()} is the room)
     * @param text  the description so far
     * @return the description to use
     */
    String describe(WorldComponent world, String text);
}
