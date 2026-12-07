package testScripts;

import java.util.ArrayList;
import java.util.List;

import components.CommandButton;
import components.CommandProcessor;
import components.UIButtonComponent;
import components.UIStoryLogComponent;
import components.UITextInputComponent;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameObject;
import engine.InputManager;
import engine.Scene;
import engine.story.StoryLog;
import engine.story.Suggestion;
import engine.story.WordKind;
import engine.story.WordSpan;
import engine.story.command.Command;
import engine.story.command.CommandContext;
import engine.story.command.ParsedCommand;

/**
 * Commands: typed lines and clicked buttons go through one command processor,
 * which parses verbs, objects and synonyms, answers in the story log, and
 * helps the input box with suggestions and word colours.
 */
public class TestStoryCommands {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestStoryCommands ===");
        Scene previousScene = EngineContext.getActiveScene();
        InputManager previousInput = InputManager.getCurrent();
        try {
            testAVerbWithItsObjectRuns();
            testSynonymsAreTheSameWord();
            testShortcutsExpand();
            testCaseAndSpacesDoNotMatter();
            testErrorReplies();
            testThePlayerLineAndTheReplyGoToTheLog();
            testListenersHearCommandsThatRan();
            testSuggestionsCompleteVerbsThenObjects();
            testSuggestionsOnlyOfferObjectsThatFitNow();
            testWordsAreColouredByKind();
            testTheInputBoxIsWiredOnPlay();
            testAButtonSubmitsItsCommand();
            testAButtonHidesWhileItsCommandCannotRun();
            testAskSendsTheNextLineToTheAnswer();
            testAnAnswerCanAskAgain();
            testWhileAskingTheBoxIsPlainText();
        } finally {
            EngineContext.initialize(new CollisionSystem(), previousScene);
            InputManager.setCurrent(previousInput);
        }
        results.add("TestStoryCommands: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() { return results; }

    private void check(boolean condition, String label) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label); failed++; }
    }

    // ==========================================
    // A TINY GAME
    // ==========================================

    /** Where the player can go and what lies here; the commands read it. */
    private static final class Place {
        final List<String> exits = new ArrayList<>(List.of("north"));
        final List<String> items = new ArrayList<>(List.of("eye"));
        final List<String> done = new ArrayList<>();
    }

    private static final class Go implements Command {
        final Place place;
        Go(Place place) { this.place = place; }
        @Override public String name() { return "go"; }
        @Override public List<String> verbs() { return List.of("go", "move"); }
        @Override public boolean takesObject() { return true; }
        @Override public List<String> objects(CommandContext c) { return place.exits; }
        @Override public String missingObjectReply(String verb) { return "Go where?"; }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            place.done.add("go " + p.object());
            c.say("You go " + p.object() + ".");
        }
    }

    private static final class Take implements Command {
        final Place place;
        Take(Place place) { this.place = place; }
        @Override public String name() { return "take"; }
        @Override public List<String> verbs() { return List.of("take", "get"); }
        @Override public boolean takesObject() { return true; }
        @Override public List<String> objects(CommandContext c) { return place.items; }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            place.done.add("take " + p.object());
            c.say("Taken.");
        }
    }

    private static final class Look implements Command {
        final Place place;
        Look(Place place) { this.place = place; }
        @Override public String name() { return "look"; }
        @Override public List<String> verbs() { return List.of("look", "l"); }
        @Override public void execute(ParsedCommand p, CommandContext c) {
            place.done.add("look");
            c.say("A dark cave.");
        }
    }

    /** A scene with a story log and a command processor that knows the tiny game. */
    private static final class Game {
        final Place place = new Place();
        final Scene scene = new Scene();
        final GameObject hub = new GameObject(0, 0, "Hub");
        final CommandProcessor commands = new CommandProcessor();
        final UIStoryLogComponent log = new UIStoryLogComponent();
        Game() {
            log.typeOut = false;
            hub.Add_Script(commands);
            hub.Add_Script(log);
            scene.Add_GameObjects(hub);
            EngineContext.initialize(new CollisionSystem(), scene);
            commands.register(new Go(place));
            commands.register(new Take(place));
            commands.register(new Look(place));
            commands.vocabulary().addSynonyms("north", "n");
            commands.vocabulary().addSynonyms("south", "s");
            commands.vocabulary().addSynonyms("eye", "eye of newt");
            commands.vocabulary().addSynonyms("toe", "frog");
            commands.addShortcut("north", "go north");
            commands.addShortcut("n", "go north");
        }
        List<String> said() {
            List<String> out = new ArrayList<>();
            for (StoryLog.Entry e : log.log().entries()) if (e.speaker() == StoryLog.Speaker.NARRATOR) out.add(e.text());
            return out;
        }
        String lastSaid() {
            List<String> s = said();
            return s.isEmpty() ? null : s.get(s.size() - 1);
        }
    }

    private static List<String> labels(List<Suggestion> s) {
        List<String> out = new ArrayList<>();
        for (Suggestion x : s) out.add(x.text());
        return out;
    }

    private static WordKind kindAt(List<WordSpan> spans, int index) {
        for (WordSpan w : spans) if (index >= w.start() && index < w.end()) return w.kind();
        return null;
    }

    // ==========================================
    // TESTS
    // ==========================================

    private void testAVerbWithItsObjectRuns() {
        Game g = new Game();
        g.commands.submit("go north");
        check(g.place.done.equals(List.of("go north")), "\"go north\" runs the go command with north");
        g.commands.submit("look");
        check(g.place.done.get(1).equals("look"), "A command without an object runs on its verb alone");
    }

    private void testSynonymsAreTheSameWord() {
        Game g = new Game();
        g.commands.submit("move n");
        g.commands.submit("get eye of newt");
        g.commands.submit("l");
        check(g.place.done.equals(List.of("go north", "take eye", "look")),
            "Verb and object synonyms, even several words long, mean the same thing: " + g.place.done);
    }

    private void testShortcutsExpand() {
        Game g = new Game();
        g.commands.submit("north");
        g.commands.submit("n");
        check(g.place.done.equals(List.of("go north", "go north")), "\"north\" and \"n\" are short for \"go north\"");
    }

    private void testCaseAndSpacesDoNotMatter() {
        Game g = new Game();
        g.commands.submit("  Go   NORTH ");
        check(g.place.done.equals(List.of("go north")), "Case and extra spaces don't matter");
    }

    private void testErrorReplies() {
        Game g = new Game();
        g.commands.submit("dance");
        check("I don't understand that.".equals(g.lastSaid()), "An unknown verb: " + g.lastSaid());
        g.commands.submit("take");
        check("Take what?".equals(g.lastSaid()), "A missing object: " + g.lastSaid());
        g.commands.submit("go");
        check("Go where?".equals(g.lastSaid()), "A command can word its own missing-object reply");
        g.commands.submit("take xyzzy");
        check("I don't know what \"xyzzy\" is.".equals(g.lastSaid()), "An unknown object: " + g.lastSaid());
        g.commands.submit("take frog");
        check("You can't take that.".equals(g.lastSaid()), "A known object that doesn't fit now: " + g.lastSaid());
        check(g.place.done.isEmpty(), "Nothing ran");
    }

    private void testThePlayerLineAndTheReplyGoToTheLog() {
        Game g = new Game();
        g.commands.submit("look");
        List<StoryLog.Entry> e = g.log.log().entries();
        check(e.size() == 2 && e.get(0).speaker() == StoryLog.Speaker.PLAYER && "look".equals(e.get(0).text()),
            "What the player typed goes into the log as the player's line");
        check("A dark cave.".equals(e.get(1).text()), "The command's reply follows it");
    }

    private void testListenersHearCommandsThatRan() {
        Game g = new Game();
        List<String> heard = new ArrayList<>();
        g.commands.addCommandListener(p -> heard.add(p.command().name() + ":" + p.object()));
        g.commands.submit("take eye");
        g.commands.submit("dance");
        check(heard.equals(List.of("take:eye")), "Listeners hear the commands that ran, and only those");
    }

    private void testSuggestionsCompleteVerbsThenObjects() {
        Game g = new Game();
        check(labels(g.commands.suggest("lo")).equals(List.of("look")), "A verb's start suggests the verb");
        check(labels(g.commands.suggest("g")).equals(List.of("get ", "go ")),
            "Verbs that take an object are suggested with a space, sorted: " + labels(g.commands.suggest("g")));
        check(labels(g.commands.suggest("go ")).equals(List.of("go north")), "After the verb, objects are suggested");
        check(labels(g.commands.suggest("take e")).equals(List.of("take eye")), "Objects complete from their start");
        check(g.commands.suggest("xyz").isEmpty(), "Nothing fits, nothing is suggested");
    }

    private void testSuggestionsOnlyOfferObjectsThatFitNow() {
        Game g = new Game();
        g.place.exits.add("south");
        check(labels(g.commands.suggest("go ")).equals(List.of("go north", "go south")), "Every exit that exists");
        g.place.exits.remove("north");
        check(labels(g.commands.suggest("go ")).equals(List.of("go south")), "Only exits that exist now");
    }

    private void testWordsAreColouredByKind() {
        Game g = new Game();
        List<WordSpan> spans = g.commands.classify("take eye");
        check(kindAt(spans, 0) == WordKind.VERB && kindAt(spans, 5) == WordKind.OBJECT,
            "A verb and an object it understands now");
        spans = g.commands.classify("dance now");
        check(kindAt(spans, 0) == WordKind.UNKNOWN, "An unknown verb is marked unknown");
        spans = g.commands.classify("take frog");
        check(kindAt(spans, 5) == WordKind.UNKNOWN, "An object that doesn't fit now is marked unknown");
        spans = g.commands.classify("lo");
        check(kindAt(spans, 0) == null, "A word still being typed that could become a verb stays plain");
        spans = g.commands.classify("north");
        check(kindAt(spans, 0) == WordKind.VERB, "A shortcut counts as a verb");
    }

    private void testTheInputBoxIsWiredOnPlay() {
        Game g = new Game();
        GameObject inputObj = new GameObject(0, 0, "Input");
        UITextInputComponent box = new UITextInputComponent();
        inputObj.Add_Script(box);
        g.scene.Add_GameObjects(inputObj);
        g.commands.onPlayStarted(g.scene);
        check(box.getAssist() == g.commands, "When play starts, the processor helps every input box in the scene");
        InputManager in = new InputManager();
        InputManager.setCurrent(in);
        for (char c : "look".toCharArray()) {
            in.keyTyped(new java.awt.event.KeyEvent(new javax.swing.JPanel(), java.awt.event.KeyEvent.KEY_TYPED,
                0, 0, java.awt.event.KeyEvent.VK_UNDEFINED, c));
        }
        in.keyPressed(new java.awt.event.KeyEvent(new javax.swing.JPanel(), java.awt.event.KeyEvent.KEY_PRESSED,
            0, 0, java.awt.event.KeyEvent.VK_ENTER, java.awt.event.KeyEvent.CHAR_UNDEFINED));
        in.beginFrame();
        box.Update(inputObj);
        check(g.place.done.equals(List.of("look")), "And a line entered in the box runs as a command");
        g.commands.onSceneLoaded(g.scene);
        box.setText("");
        g.commands.submit("look");
        check(g.place.done.size() == 2, "Wiring again after a scene load doesn't run commands twice");
    }

    private void testAButtonSubmitsItsCommand() {
        Game g = new Game();
        GameObject b = new GameObject(0, 0, "LookButton");
        UIButtonComponent button = new UIButtonComponent();
        CommandButton cb = new CommandButton();
        cb.command = "look";
        b.Add_Script(button);
        b.Add_Script(cb);
        g.scene.Add_GameObjects(b);
        cb.Update(b);
        button.click();
        check(g.place.done.equals(List.of("look")), "Clicking a command button runs its command");
        check(g.log.log().entries().get(0).text().equals("look"), "Just as if it was typed");
    }

    private void testAButtonHidesWhileItsCommandCannotRun() {
        Game g = new Game();
        GameObject b = new GameObject(0, 0, "SouthButton");
        UIButtonComponent button = new UIButtonComponent();
        CommandButton cb = new CommandButton();
        cb.command = "go south";
        cb.hideWhenUnavailable = true;
        b.Add_Script(button);
        b.Add_Script(cb);
        g.scene.Add_GameObjects(b);
        cb.Update(b);
        check(!button.visible, "A button whose command can't run now is hidden");
        g.place.exits.add("south");
        g.commands.notifyChanged();
        check(button.visible, "It shows again when the game changes and the command can run");
        button.visible = false;
        button.click();
        check(g.place.done.isEmpty(), "A hidden button can't be clicked");
        cb.onPlayStopped();
        g.place.exits.remove("south");
        g.commands.notifyChanged();
        check(g.commands.changeListenerCount() == 0, "Its listener is removed from the processor");
    }

    private void testAskSendsTheNextLineToTheAnswer() {
        Game g = new Game();
        List<String> answers = new ArrayList<>();
        g.commands.ask("What is thy name, mortal?", answers::add);
        check(g.commands.isAsking(), "The processor is asking");
        check("What is thy name, mortal?".equals(g.lastSaid()), "The question goes into the story");
        g.commands.submit("Macbeth");
        check(answers.equals(List.of("Macbeth")), "The next line is the answer, as typed");
        check("Macbeth".equals(g.log.log().entries().get(1).text())
            && g.log.log().entries().get(1).speaker() == StoryLog.Speaker.PLAYER, "The answer is the player's line");
        check("What is thy name, mortal?".equals(g.lastSaid()), "It is not run as a command (no \"I don't understand\")");
        check(!g.commands.isAsking(), "The question is answered");
        g.commands.submit("look");
        check(g.place.done.equals(List.of("look")), "The line after the answer is a command again");
    }

    private void testAnAnswerCanAskAgain() {
        Game g = new Game();
        List<String> saved = new ArrayList<>();
        g.commands.ask("Name?", name -> g.commands.ask("Thou art " + name + "?", yes -> {
            if (yes.equalsIgnoreCase("yes")) saved.add(name);
        }));
        g.commands.submit("Banquo");
        check("Thou art Banquo?".equals(g.lastSaid()) && g.commands.isAsking(), "An answer can ask the next question");
        g.commands.submit("yes");
        check(saved.equals(List.of("Banquo")), "And the chain finishes with both answers");
    }

    private void testWhileAskingTheBoxIsPlainText() {
        Game g = new Game();
        g.commands.ask("Name?", a -> {});
        check(g.commands.suggest("lo").isEmpty() && g.commands.classify("look").isEmpty(),
            "While a question waits, typing isn't suggested or coloured as commands");
        check(!g.commands.canRun("look"), "And command buttons can't run");
    }
}
