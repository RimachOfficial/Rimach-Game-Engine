package components;

import engine.GameObject;
import engine.ScriptObject;

/**
 * Makes a scene a room of a text adventure: its name, where its exits lead,
 * and what it looks like. The {@link WorldComponent} reads it when the scene
 * is loaded.
 * <p>
 * An empty exit means there is no corridor that way, so a one-way corridor is
 * an exit on one side only.
 * </p>
 */
public class RoomComponent implements ScriptObject {

    /** The room's name, as the World and other rooms' exits call it. */
    public String roomName = "";
    public String north = "";
    public String south = "";
    public String east = "";
    public String west = "";
    /** Shown every time the room is described. */
    public String description = "";
    /** Added after the description on the first visit. */
    public String firstVisitText = "";
    /** Added after the description on later visits and on LOOK. */
    public String laterVisitText = "";

    /** The four directions, in the order exits are listed. */
    public static final java.util.List<String> DIRECTIONS = java.util.List.of("north", "south", "east", "west");

    /**
     * @param direction north, south, east or west
     * @return the room that way, or {@code null} if there is no exit
     */
    public String exit(String direction) {
        String to;
        switch (direction == null ? "" : direction) {
            case "north": to = north; break;
            case "south": to = south; break;
            case "east": to = east; break;
            case "west": to = west; break;
            default: to = null;
        }
        return to == null || to.isBlank() ? null : to.trim();
    }

    /** @return the directions that have an exit, in {@link #DIRECTIONS} order */
    public java.util.List<String> exits() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String d : DIRECTIONS) if (exit(d) != null) out.add(d);
        return out;
    }

    @Override
    public void Update(GameObject parent) {}
}
