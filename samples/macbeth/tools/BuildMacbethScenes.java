import java.awt.Color;
import java.io.File;

import components.CommandButton;
import components.CommandProcessor;
import components.ParticleEffectComponent;
import components.RoomComponent;
import components.UIButtonComponent;
import components.UILabelComponent;
import components.UIShapeComponent;
import components.UIStoryLogComponent;
import components.UITextInputComponent;
import components.WorldComponent;
import engine.GameObject;
import engine.Scene;
import userScripts.macbeth.MacbethGame;
import userScripts.macbeth.PlayerProfile;

/**
 * Writes the Macbeth adventure's ten room scenes. The scenes in
 * samples/macbeth/scenes are the game; this only saves typing them in the
 * editor, and rebuilds them when the hub or a room text changes here.
 *
 * <pre>
 * ./build.sh
 * javac -cp build/classes:lib/gson-2.14.0.jar -d build/tools samples/macbeth/tools/BuildMacbethScenes.java
 * java -cp build/tools:build/classes:lib/gson-2.14.0.jar BuildMacbethScenes
 * </pre>
 */
public class BuildMacbethScenes {

    static final String DIR = "samples/macbeth/scenes/";

    // Layout, in game pixels (768 x 432)
    static final int PIC_X = 16, PIC_Y = 16, PIC_W = 280, PIC_H = 250;
    static final int LOG_X = 312, LOG_Y = 16, LOG_W = 440, LOG_H = 304;
    static final int INPUT_Y = 328;

    public static void main(String[] args) {
        new File(DIR).mkdirs();
        room("1", "The Witches' Cave", "#1E1A26", "3", "8", "6", "5",
            "You are in a dark cave. In the middle, there is a cauldron boiling.\n"
            + "With a clasp of thunder, three witches suddenly appear before you.",
            "The witches speak in unison:\n"
            + "   \"Mortal, we have summoned thee, make haste!\n"
            + "   And go forth into the farrow'd waste.\n"
            + "   Find eye of newt, and toe of frog,\n"
            + "   And deliver thus to this Scottish bog.\n"
            + "   Lizard's leg, and owlet's wing,\n"
            + "   And hair of cat that used to sing.\n"
            + "   These things we need t' brew our charm;\n"
            + "   Bring them forth - and suffer no 'arm.\n"
            + "   Leave us and go!\n"
            + "   'Tis no more to be said,\n"
            + "   Save if you fail, then thou be stricken, dead.\"",
            "The witches stand before you, glaring; they seem to be expecting something from you.");
        room("2", "Georgia, 1994", "#2A3550", "", "2", "3", "2",
            "You're transported back in time... you find yourself in Georgia during the midst of "
            + "a congressional campaign. Straw hats, brass bands and bunting are everywhere, and every "
            + "road out of town seems to bend back into it.",
            "", "");
        room("3", "The Blasted Heath", "#3B3A2A", "", "1", "4", "2",
            "You stand on a blasted heath. A cold wind whips the heather flat, and somewhere a drum "
            + "is beating. To the west a time portal shimmers in the air; to the east a crumbling "
            + "castle wall rises out of the mist; a path leads south, down into the witches' cave.",
            "", "");
        room("4", "Glamis Castle", "#40262A", "", "6", "6", "",
            "You are in the great hall of Glamis Castle. The banquet was abandoned in a hurry: "
            + "goblets lie spilled across the table, and the empty chair at its head seems to be "
            + "waiting for a ghost. Two passages slope down from here, one south and one east.",
            "", "");
        room("5", "Birnam Wood", "#1F3324", "", "", "1", "7",
            "You are in a misty birch wood. The trees seem to shuffle whenever you look away, and "
            + "you could swear they are edging toward Dunsinane. A path winds east, back to the cave; "
            + "another loops away into the fog to the west.",
            "", "");
        room("6", "The Gallows Crossroads", "#2C2C2C", "4", "8", "9", "1",
            "You are at a crossroads beside a gallows tree. A raven on a branch croaks a single "
            + "word at you: \"Nevermore.\" Wrong play, you tell it. Roads lead off in every direction.",
            "", "");
        room("7", "The Crunchy Frog Sketch", "#3A2A18", "2", "", "", "5",
            "You find yourself walking into a scene where the cast of Monty Python's Flying Circus "
            + "is performing the \"Crunchy Frog\" sketch. You see the confectioner as he replies, "
            + "\"If we took the bones out it wouldn't be crunchy now, would it?\" You see a box of "
            + "\"Crunchy Frog\" chocolates, the contents of which contains a dozen nicely cleaned "
            + "whole frogs that have been carefully hand-dipped in the finest chocolate.",
            "", "");
        room("8", "The Owlery", "#2B2438", "", "", "6", "",
            "You are in a ruined owlery at the top of a crooked tower. Feathers drift in the air, "
            + "and dozens of round eyes blink at you from the rafters. The only way down is the "
            + "stair to the east.",
            "", "");
        room("9", "The Kitchen Door", "#33302A", "6", "", "", "10",
            "As you step through the time portal, your head begins to spin; you're disoriented and "
            + "then awaken. You find yourself at the outside door of a dormitory kitchen. Listening, "
            + "you hear the Chef yelling, \"Stop! Stop!\" while several cats inside are singing a "
            + "serenade of the \"Meow Mix\" commercial theme. Suddenly, the repeated thump of a "
            + "cleaver puts an abrupt end to the music.",
            "", "");
        room("10", "The Dormitory Kitchen", "#3A3A3A", "", "", "9", "",
            "You are in the kitchen. Looking out into the cafeteria, you see students reaching for "
            + "Pepto-Bismol while trying to stomach the latest version of the Chef's Surprise. You "
            + "see the Chef as he finishes dumping fresh meat into his 50-quart stewing pot. You hear "
            + "the Chef muttering to himself, \"Prepared properly, cat tastes much like chicken...\"",
            "", "");
        System.out.println("Wrote 10 room scenes to " + DIR);
    }

    static void room(String name, String title, String colour, String n, String s, String e, String w,
                     String description, String first, String later) {
        Scene scene = new Scene();
        scene.setName("Macbeth room " + name);
        scene.Add_GameObjects(hub());

        GameObject room = new GameObject(0, 0, "Room");
        RoomComponent r = new RoomComponent();
        r.roomName = name;
        r.north = n;
        r.south = s;
        r.east = e;
        r.west = w;
        r.description = description;
        r.firstVisitText = first;
        r.laterVisitText = later;
        room.Add_Script(r);
        scene.Add_GameObjects(room);

        // The picture is in the world (the camera stays at 0,0), so particles draw over it;
        // screen-space UI is drawn after particles and would cover them.
        GameObject backdrop = new GameObject(PIC_X, PIC_Y, "Backdrop");
        backdrop.Add_Script(worldShape(PIC_W, PIC_H, colour, false));
        scene.Add_GameObjects(backdrop);

        GameObject label = new GameObject(PIC_X + 10, PIC_Y + 22, "RoomTitle");
        UILabelComponent l = new UILabelComponent();
        l.screenSpace = true;
        l.targetText = title;
        l.fontSize = 16;
        l.hexColor = "#E8C46A";
        label.Add_Script(l);
        scene.Add_GameObjects(label);

        if (name.equals("1")) cauldron(scene);
        scene.saveScene(DIR + "room" + name + "_scene.json");
    }

    /** The cauldron in room 1: a pot, a steady boil, and the thunderclap. */
    static void cauldron(Scene scene) {
        GameObject pot = new GameObject(PIC_X + 100, PIC_Y + 170, "Pot");
        pot.Add_Script(worldShape(80, 50, "#111111", true));
        scene.Add_GameObjects(pot);

        GameObject boil = new GameObject(PIC_X + 140, PIC_Y + 175, "Cauldron");
        ParticleEffectComponent p = new ParticleEffectComponent();
        p.emitOnUpdate = true;
        p.particlesPerSecond = 24f;
        p.burstCount = 3;
        p.lifetimeMin = 0.6f;
        p.lifetimeMax = 1.6f;
        p.speedMin = 10f;
        p.speedMax = 40f;
        p.gravity = -40f;
        p.startSize = 6f;
        p.endSize = 1f;
        p.startColor = new Color(120, 255, 120);
        p.endColor = new Color(40, 120, 40, 0);
        boil.Add_Script(p);
        scene.Add_GameObjects(boil);

        GameObject thunder = new GameObject(PIC_X + 140, PIC_Y + 60, "Thunder");
        ParticleEffectComponent t = new ParticleEffectComponent();
        t.emitOnUpdate = false;
        t.burstCount = 80;
        t.lifetimeMin = 0.2f;
        t.lifetimeMax = 0.7f;
        t.speedMin = 60f;
        t.speedMax = 220f;
        t.startSize = 4f;
        t.endSize = 1f;
        t.startColor = new Color(255, 255, 200);
        t.endColor = new Color(140, 160, 255, 0);
        thunder.Add_Script(t);
        scene.Add_GameObjects(thunder);
    }

    /** The hub: the World, the commands, the story log, the input box and the buttons. Kept on load. */
    static GameObject hub() {
        GameObject hub = new GameObject(0, 0, "Hub");
        hub.setKeepOnLoad(true);

        WorldComponent world = new WorldComponent();
        for (int i = 1; i <= 10; i++) world.addRoom(String.valueOf(i), DIR + "room" + i + "_scene.json");
        world.startRoom = "1";
        world.addItem("eye", "an eye of newt", "An eye of newt, cut from a campaign poster, lies here.", "2",
            "eye of newt", "newt");
        world.item("eye").initialText = "There is a campaign poster of Newt Gingrich, the Speaker of the House "
            + "of Representatives, on the wall, with his large eyes looking right at you.";
        world.addItem("toe", "a toe of frog", "A chocolate-dipped toe of frog lies here.", "7",
            "frog", "toe of frog");
        world.item("toe").initialText = "One of the chocolate frogs has lost a toe. It lies on the counter, "
            + "still crunchy.";
        world.addItem("leg", "a lizard's leg", "A lizard's leg lies here.", "4", "lizard's leg", "lizard");
        world.item("leg").initialText = "Among the scraps on the banquet table you spot a roasted lizard's leg.";
        world.addItem("wing", "an owlet's wing", "An owlet's wing lies here.", "8", "owlet's wing", "owlet");
        world.item("wing").initialText = "An owlet's wing, soft and grey, lies among the feathers on the floor.";
        world.addItem("hair", "a clump of cat hair", "A clump of cat hair lies here.", "10", "cat hair", "cat");
        world.item("hair").initialText = "There are clumps of cat hair on the butcher's block.";
        hub.Add_Script(world);

        hub.Add_Script(new CommandProcessor());

        UIStoryLogComponent log = new UIStoryLogComponent();
        log.screenSpace = true;
        log.offsetX = LOG_X;
        log.offsetY = LOG_Y;
        log.width = LOG_W;
        log.height = LOG_H;
        log.fontSize = 12;
        hub.Add_Script(log);

        hub.Add_Script(new MacbethGame());

        Scene holder = new Scene();   // to give the hub its children with the usual parent links
        holder.Add_GameObjects(hub);

        GameObject input = new GameObject(LOG_X, INPUT_Y, "Input");
        UITextInputComponent box = new UITextInputComponent();
        box.screenSpace = true;
        box.width = LOG_W;
        box.height = 26;
        box.fontSize = 13;
        box.maxSuggestions = 3;
        box.placeholder = "Type a command, like: go north";
        input.Add_Script(box);
        holder.Add_GameObjects(input, hub);

        GameObject player = new GameObject(0, 0, "Player");
        player.Add_Script(new PlayerProfile());
        holder.Add_GameObjects(player, hub);

        // Compass under the picture, the other commands under it
        int cx = PIC_X + PIC_W / 2 - 30, cy = PIC_Y + PIC_H + 8;
        button(holder, hub, "North", "go north", cx, cy, 60, true);
        button(holder, hub, "West", "go west", cx - 66, cy + 24, 60, true);
        button(holder, hub, "East", "go east", cx + 66, cy + 24, 60, true);
        button(holder, hub, "South", "go south", cx, cy + 48, 60, true);
        int by = cy + 80, bw = 64;
        button(holder, hub, "Look", "look", PIC_X, by, bw, false);
        button(holder, hub, "Inventory", "inventory", PIC_X + 72, by, bw + 8, false);
        button(holder, hub, "Score", "score", PIC_X + 152, by, bw - 8, false);
        button(holder, hub, "Save", "save", PIC_X + 216, by, bw, false);
        return hub;
    }

    static void button(Scene holder, GameObject hub, String text, String command, int x, int y, int w,
                       boolean hide) {
        GameObject b = new GameObject(x, y, text + "Button");
        UIButtonComponent ui = new UIButtonComponent();
        ui.screenSpace = true;
        ui.text = text;
        ui.width = w;
        ui.height = 22;
        ui.fontSize = 12;
        ui.bgHexColor = "#2E2A3A";
        ui.textHexColor = "#E8E8E8";
        b.Add_Script(ui);
        CommandButton cb = new CommandButton();
        cb.command = command;
        cb.hideWhenUnavailable = hide;
        b.Add_Script(cb);
        holder.Add_GameObjects(b, hub);
    }

    static UIShapeComponent worldShape(int w, int h, String colour, boolean oval) {
        UIShapeComponent s = new UIShapeComponent();
        s.screenSpace = false;
        s.width = w;
        s.height = h;
        s.hexColor = colour;
        s.isOval = oval;
        return s;
    }
}
