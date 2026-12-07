package userScripts.macbeth;

import java.util.List;

import components.CommandProcessor;
import components.ParticleEffectComponent;
import components.RoomDescriber;
import components.UITextInputComponent;
import components.WorldComponent;
import engine.EngineContext;
import engine.GameObject;
import engine.PlayStartListener;
import engine.Scene;
import engine.ScreenShake;
import engine.ScriptObject;
import engine.save.GameSave;
import engine.story.WorldListener;
import engine.story.command.Command;
import engine.story.command.CommandContext;
import engine.story.command.ParsedCommand;

/**
 * The rules of the Macbeth adventure, on the hub next to the World:
 * <ul>
 *   <li>asks the player's name on a new game and remembers it with GameSave;</li>
 *   <li>SCORE (one point per ingredient in room 1 and per room visited, 15 in all),
 *       SAVE, RESTORE and QUIT;</li>
 *   <li>the defaced poster in room 2 and the quiet cave after the win;</li>
 *   <li>the win, when all five ingredients lie in room 1;</li>
 *   <li>thunder (particles and a screen shake) each time you enter the cave,
 *       and the cauldron boiling over at the win.</li>
 * </ul>
 * Everything happens in answer to commands and World events; nothing runs per frame.
 */
public class MacbethGame implements ScriptObject, PlayStartListener, WorldListener, RoomDescriber {

    /** The ingredients the witches need, as the World names them. */
    static final List<String> INGREDIENTS = List.of("eye", "toe", "leg", "wing", "hair");
    /** The room the ingredients must be brought to. */
    static final String CAULDRON_ROOM = "1";
    static final int MAX_SCORE = 15;

    private transient WorldComponent world;
    private transient CommandProcessor commands;

    @Override
    public void Update(GameObject parent) {}

    @Override
    public void onPlayStarted(Scene scene) {
        world = find(scene, WorldComponent.class);
        commands = find(scene, CommandProcessor.class);
        if (world == null || commands == null) return;
        world.addWorldListener(this);
        commands.register(new Score());
        commands.register(new Save());
        commands.register(new Restore());
        commands.register(new Quit());
        // The World described the starting room before this script was told play started
        if (CAULDRON_ROOM.equals(world.currentRoom())) thunder();
        greetOrAskName(scene);
    }

    // ==========================================
    // THE PLAYER'S NAME (GameSave on a single object)
    // ==========================================

    private void greetOrAskName(Scene scene) {
        GameObject player = scene.findGameObject("Player");
        if (player == null) return;
        if (GameSave.hasSave(player)) {
            GameSave.load(player);
            world.say("Welcome back, " + player.GetComponent(PlayerProfile.class).name
                + ". The witches are still waiting.");
        } else {
            askName(player);
        }
    }

    private void askName(GameObject player) {
        commands.ask("What is thy name, mortal?", name -> {
            if (!name.matches("[A-Za-z][A-Za-z '\\-]{1,23}")) {
                world.say("That is no name for a mortal.");
                askName(player);
                return;
            }
            commands.ask("Thou art " + name + "? (yes or no)", answer -> {
                if (answer.trim().toLowerCase().startsWith("y")) {
                    player.GetComponent(PlayerProfile.class).name = name;
                    GameSave.save("name", player);
                    world.say("Go then, " + name + ", and bring us what we need.");
                } else {
                    askName(player);
                }
            });
        });
    }

    // ==========================================
    // WORLD EVENTS
    // ==========================================

    @Override
    public void roomEntered(String room, boolean firstVisit) {
        if (CAULDRON_ROOM.equals(room) && !world.getBool("won")) thunder();
    }

    @Override
    public void itemTaken(String item) {
        if ("eye".equals(item)) world.set("poster_defaced", true);
    }

    @Override
    public void itemDropped(String item, String room) {
        if (!CAULDRON_ROOM.equals(room) || world.getBool("won")) return;
        if (world.itemsIn(CAULDRON_ROOM).containsAll(INGREDIENTS)) win();
    }

    private void win() {
        world.set("won", true);
        world.say(MacbethText.WIN);
        ParticleEffectComponent cauldron = particles("Cauldron");
        if (cauldron != null) {
            cauldron.burstCount = 40;
            cauldron.particlesPerSecond = 240f;
            cauldron.speedMax = 160f;
            cauldron.emitBurst(EngineContext.getActiveScene().findGameObject("Cauldron"));
        }
        ScreenShake.shake(6f, 0.8f);
    }

    private void thunder() {
        GameObject flash = EngineContext.getActiveScene() != null
            ? EngineContext.getActiveScene().findGameObject("Thunder") : null;
        ParticleEffectComponent p = flash != null ? flash.GetComponent(ParticleEffectComponent.class) : null;
        if (p != null) p.emitBurst(flash);
        ScreenShake.shake(4f, 0.4f);
    }

    // ==========================================
    // TEXT THAT DEPENDS ON THE GAME
    // ==========================================

    @Override
    public String describe(WorldComponent w, String text) {
        if ("2".equals(w.currentRoom()) && w.getBool("poster_defaced")) {
            return text + "\n\n" + MacbethText.POSTER_DEFACED;
        }
        if (CAULDRON_ROOM.equals(w.currentRoom()) && w.getBool("won")) {
            return text.split("\n\n")[0] + "\n\n" + MacbethText.AFTER_WIN;
        }
        return text;
    }

    // ==========================================
    // COMMANDS
    // ==========================================

    int score() {
        int points = world.visited.size();
        for (String item : world.itemsIn(CAULDRON_ROOM)) if (INGREDIENTS.contains(item)) points++;
        return points;
    }

    private final class Score implements Command {
        @Override public String name() { return "score"; }
        @Override public List<String> verbs() { return List.of("score"); }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            c.say("Your score is " + score() + " of " + MAX_SCORE + ".");
        }
    }

    private final class Save implements Command {
        @Override public String name() { return "save"; }
        @Override public List<String> verbs() { return List.of("save"); }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            c.say("The witches will remember where you are. Your progress is saved.");
            GameSave.save(hub());
        }
    }

    private final class Restore implements Command {
        @Override public String name() { return "restore"; }
        @Override public List<String> verbs() { return List.of("restore", "load"); }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            GameObject hub = hub();
            if (!GameSave.hasSave(hub)) {
                c.say("There is no saved game.");
                return;
            }
            GameSave.load(hub);   // the World walks back to the saved room and describes it
        }
    }

    private final class Quit implements Command {
        @Override public String name() { return "quit"; }
        @Override public List<String> verbs() { return List.of("quit", "q"); }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            commands.ask("Dost thou truly flee? (yes or no)", answer -> {
                if (!answer.trim().toLowerCase().startsWith("y")) {
                    world.say("Then make haste, and find what the witches need.");
                    return;
                }
                world.say(MacbethText.QUIT);
                UITextInputComponent box = find(EngineContext.getActiveScene(), UITextInputComponent.class);
                if (box != null) box.focused = false;
            });
        }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private GameObject hub() {
        Scene scene = EngineContext.getActiveScene();
        for (GameObject o : scene.getAllGameObjectsFlat()) if (o.getGameObjectScripts().contains(this)) return o;
        return null;
    }

    private static ParticleEffectComponent particles(String objectName) {
        Scene scene = EngineContext.getActiveScene();
        GameObject o = scene != null ? scene.findGameObject(objectName) : null;
        return o != null ? o.GetComponent(ParticleEffectComponent.class) : null;
    }

    private static <T extends ScriptObject> T find(Scene scene, Class<T> type) {
        if (scene == null) return null;
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            T t = o.GetComponent(type);
            if (t != null) return t;
        }
        return null;
    }
}
