package components;

import java.util.ArrayList;
import java.util.List;

import engine.story.command.Command;
import engine.story.command.CommandContext;
import engine.story.command.ParsedCommand;

/**
 * The commands every {@link WorldComponent} game gets: go, look, take, drop
 * and inventory, with the direction and item words they need.
 */
final class WorldCommands {

    private WorldCommands() {}

    /** Registers the commands and words on {@code commands} (again is harmless). */
    static void install(WorldComponent world, CommandProcessor commands) {
        commands.register(new Go(world));
        commands.register(new Look(world));
        commands.register(new Take(world));
        commands.register(new Drop(world));
        commands.register(new Inventory(world));
        for (String d : RoomComponent.DIRECTIONS) {
            String letter = d.substring(0, 1);
            commands.vocabulary().addSynonyms(d, letter);
            commands.addShortcut(d, "go " + d);
            commands.addShortcut(letter, "go " + d);
        }
        for (WorldComponent.Item it : world.items) {
            commands.vocabulary().addSynonyms(it.name, it.words.toArray(new String[0]));
        }
    }

    static final class Go implements Command {
        private final WorldComponent world;
        Go(WorldComponent world) { this.world = world; }
        @Override public String name() { return "go"; }
        @Override public List<String> verbs() { return List.of("go", "move", "walk"); }
        @Override public boolean takesObject() { return true; }
        @Override public List<String> objects(CommandContext c) {
            RoomComponent here = world.currentRoomComponent();
            return here != null ? here.exits() : List.of();
        }
        @Override public String missingObjectReply(String verb) { return "Go where?"; }
        @Override public String unfitObjectReply(String verb, String object) { return "You can't go that way."; }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            if (!world.move(p.object())) c.say("You can't go that way.");
        }
    }

    static final class Look implements Command {
        private final WorldComponent world;
        Look(WorldComponent world) { this.world = world; }
        @Override public String name() { return "look"; }
        @Override public List<String> verbs() { return List.of("look", "l"); }
        @Override public void execute(ParsedCommand p, CommandContext c) { world.describeCurrentRoom(); }
    }

    static final class Take implements Command {
        private final WorldComponent world;
        Take(WorldComponent world) { this.world = world; }
        @Override public String name() { return "take"; }
        @Override public List<String> verbs() { return List.of("take", "get"); }
        @Override public boolean takesObject() { return true; }
        @Override public List<String> objects(CommandContext c) { return world.itemsIn(world.currentRoom()); }
        @Override public String unfitObjectReply(String verb, String object) { return "You don't see that here."; }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            if (!world.itemsIn(world.currentRoom()).contains(p.object())) {
                c.say("You don't see that here.");
                return;
            }
            c.say("Taken.");               // before the World tells its listeners, so their text follows
            world.take(p.object());
        }
    }

    static final class Drop implements Command {
        private final WorldComponent world;
        Drop(WorldComponent world) { this.world = world; }
        @Override public String name() { return "drop"; }
        @Override public List<String> verbs() { return List.of("drop"); }
        @Override public boolean takesObject() { return true; }
        @Override public List<String> objects(CommandContext c) { return world.inventory(); }
        @Override public String unfitObjectReply(String verb, String object) { return "You aren't carrying that."; }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            if (!world.inventory().contains(p.object())) {
                c.say("You aren't carrying that.");
                return;
            }
            c.say("Dropped.");             // before the World tells its listeners, so their text follows
            world.drop(p.object());
        }
    }

    static final class Inventory implements Command {
        private final WorldComponent world;
        Inventory(WorldComponent world) { this.world = world; }
        @Override public String name() { return "inventory"; }
        @Override public List<String> verbs() { return List.of("inventory", "inv", "i"); }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            List<String> carried = world.inventory();
            if (carried.isEmpty()) {
                c.say("You are carrying nothing.");
                return;
            }
            List<String> lines = new ArrayList<>();
            for (String name : carried) {
                WorldComponent.Item it = world.item(name);
                lines.add("  " + (it != null && !it.title.isBlank() ? it.title : name));
            }
            c.say("You are carrying:\n" + String.join("\n", lines));
        }
    }
}
