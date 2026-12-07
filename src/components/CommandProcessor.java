package components;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;

import engine.EngineContext;
import engine.EngineLog;
import engine.GameObject;
import engine.PlayStartListener;
import engine.Scene;
import engine.SceneLoadListener;
import engine.ScriptObject;
import engine.story.InputAssist;
import engine.story.Suggestion;
import engine.story.WordKind;
import engine.story.WordSpan;
import engine.story.command.Command;
import engine.story.command.CommandContext;
import engine.story.command.CommandListener;
import engine.story.command.CommandParser;
import engine.story.command.ParsedCommand;
import engine.story.command.Vocabulary;

/**
 * The commands of a story game, and the one way to run them: typed lines from
 * a {@link UITextInputComponent} and clicks on a {@link CommandButton} both
 * end up in {@link #submit(String)}.
 * <p>
 * It writes the player's line and each reply into the scene's
 * {@link UIStoryLogComponent}, and helps every input box in the scene with
 * suggestions and word colours ({@link InputAssist}). It does nothing per
 * frame: everything happens when a line is submitted or a scene starts.
 * </p>
 */
public class CommandProcessor implements ScriptObject, InputAssist, CommandContext,
        PlayStartListener, SceneLoadListener {

    /** Most suggestions offered at once. */
    public static final int MAX_SUGGESTIONS = 5;

    private transient List<Command> commands;
    private transient Vocabulary vocabulary;
    private transient Map<String, String> shortcuts;
    private transient CommandParser parser;
    private transient List<CommandListener> commandListeners;
    private transient List<Runnable> changeListeners;
    private transient Map<UITextInputComponent, Boolean> wiredInputs;
    private transient GameObject owner;
    private transient boolean wiredOnce;
    private transient java.util.function.Consumer<String> pendingAnswer;

    private void init() {
        if (commands != null) return;
        commands = new CopyOnWriteArrayList<>();
        vocabulary = new Vocabulary();
        shortcuts = new LinkedHashMap<>();
        parser = new CommandParser(commands, vocabulary, shortcuts);
        commandListeners = new CopyOnWriteArrayList<>();
        changeListeners = new CopyOnWriteArrayList<>();
        wiredInputs = new IdentityHashMap<>();
    }

    // ==========================================
    // SETUP
    // ==========================================

    /** Adds a command, replacing one with the same name. */
    public void register(Command command) {
        init();
        if (command == null) return;
        commands.removeIf(c -> c.name().equals(command.name()));
        commands.add(command);
    }

    /** Removes the command with this name. */
    public void unregister(String name) {
        init();
        commands.removeIf(c -> c.name().equals(name));
    }

    /** @return the registered commands (read-only) */
    public List<Command> commands() {
        init();
        return Collections.unmodifiableList(commands);
    }

    /** @return the object words and their synonyms */
    public Vocabulary vocabulary() {
        init();
        return vocabulary;
    }

    /** Makes a whole line stand for another, like "n" for "go north". */
    public void addShortcut(String phrase, String expansion) {
        init();
        String p = CommandParser.normalize(phrase);
        if (!p.isEmpty()) shortcuts.put(p, CommandParser.normalize(expansion));
    }

    /** Hears every command that ran. */
    public void addCommandListener(CommandListener listener) {
        init();
        if (listener != null) commandListeners.add(listener);
    }

    public void removeCommandListener(CommandListener listener) {
        init();
        commandListeners.remove(listener);
    }

    /** Hears that the game may have changed what can run: after each line and each scene load. */
    public void addChangeListener(Runnable listener) {
        init();
        if (listener != null) changeListeners.add(listener);
    }

    public void removeChangeListener(Runnable listener) {
        init();
        changeListeners.remove(listener);
    }

    /** @return how many change listeners are registered */
    public int changeListenerCount() {
        init();
        return changeListeners.size();
    }

    /**
     * Tells buttons and input boxes that what can run may have changed, for
     * example after the World moved the player. Called after every submit.
     */
    public void notifyChanged() {
        init();
        for (UITextInputComponent box : wiredInputs.keySet()) box.refreshSuggestions();
        for (Runnable r : changeListeners) r.run();
    }

    // ==========================================
    // ASKING
    // ==========================================

    /**
     * Asks the player something: says {@code question}, and the next line
     * entered goes to {@code answer} as typed instead of running as a
     * command. While the question waits, the input box gets no command
     * suggestions or colours. The answer may ask the next question.
     *
     * <pre>{@code
     * commands.ask("What is thy name?", name ->
     *     commands.ask("Thou art " + name + "? (yes/no)", yes -> { ... }));
     * }</pre>
     */
    public void ask(String question, java.util.function.Consumer<String> answer) {
        init();
        if (question != null && !question.isBlank()) say(question);
        pendingAnswer = answer;
        notifyChanged();
    }

    /** @return {@code true} while a question waits for its answer */
    public boolean isAsking() {
        return pendingAnswer != null;
    }

    // ==========================================
    // RUNNING
    // ==========================================

    /**
     * Runs a line as the player's command: writes it to the story log, then
     * runs it or replies why it can't.
     *
     * @param input the line, as typed or as a button's command
     */
    public void submit(String input) {
        init();
        if (input == null || input.isBlank()) return;
        UIStoryLogComponent log = find(UIStoryLogComponent.class);
        if (log != null) log.log().player(input.trim());
        if (pendingAnswer != null) {
            java.util.function.Consumer<String> answer = pendingAnswer;
            pendingAnswer = null;
            try {
                answer.accept(input.trim());
            } catch (RuntimeException e) {
                EngineLog.info("[CommandProcessor] The answer failed: " + e);
            }
            notifyChanged();
            return;
        }
        CommandParser.Result result = parser.parse(input, this);
        if (!result.ok()) {
            say(result.error());
        } else {
            ParsedCommand parsed = result.command();
            try {
                parsed.command().execute(parsed, this);
            } catch (RuntimeException e) {
                EngineLog.info("[CommandProcessor] " + parsed.command().name() + " failed: " + e);
            }
            for (CommandListener l : commandListeners) l.commandRan(parsed);
        }
        notifyChanged();
    }

    /** @return {@code true} if the line parses and its command can run now */
    public boolean canRun(String input) {
        init();
        if (pendingAnswer != null) return false;
        CommandParser.Result result = parser.parse(input, this);
        return result.ok() && result.command().command().canRun(result.command(), this);
    }

    @Override
    public void say(String text) {
        UIStoryLogComponent log = find(UIStoryLogComponent.class);
        if (log != null) log.log().narrate(text);
        else EngineLog.info("[Story] " + text);
    }

    @Override
    public <T extends ScriptObject> T find(Class<T> type) {
        if (owner != null) {
            T own = owner.GetComponent(type);
            if (own != null) return own;
        }
        Scene scene = EngineContext.getActiveScene();
        if (scene == null) return null;
        for (GameObject obj : new ArrayList<>(scene.getAllGameObjectsFlat())) {
            T found = obj.GetComponent(type);
            if (found != null) return found;
        }
        return null;
    }

    // ==========================================
    // WIRING
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        owner = parent;
        if (!wiredOnce) {
            wiredOnce = true;
            wire(EngineContext.getActiveScene());
        }
    }

    @Override
    public void onPlayStarted(Scene scene) {
        wire(scene);
    }

    @Override
    public void onSceneLoaded(Scene scene) {
        wire(scene);
        notifyChanged();
    }

    /** Helps every input box in the scene and runs what is entered in it. */
    private void wire(Scene scene) {
        init();
        if (scene == null) return;
        for (GameObject obj : new ArrayList<>(scene.getAllGameObjectsFlat())) {
            if (owner == null && obj.getGameObjectScripts().contains(this)) owner = obj;
            UITextInputComponent box = obj.GetComponent(UITextInputComponent.class);
            if (box == null || wiredInputs.containsKey(box)) continue;
            wiredInputs.put(box, Boolean.TRUE);
            box.setAssist(this);
            box.addSubmitListener(this::submit);
        }
    }

    // ==========================================
    // SUGGESTIONS AND COLOURS
    // ==========================================

    @Override
    public List<Suggestion> suggest(String text) {
        init();
        String typed = text == null ? "" : text.replaceAll("^\\s+", "").toLowerCase().replaceAll("\\s+", " ");
        int space = typed.indexOf(' ');
        List<Suggestion> out = new ArrayList<>();
        if (pendingAnswer != null) return out;   // a question waits: the answer is free text
        if (space < 0) {
            if (typed.isEmpty()) return out;
            Set<String> words = new TreeSet<>();
            for (Command c : commands) {
                for (String v : c.verbs()) if (v.startsWith(typed)) words.add(v + (c.takesObject() ? " " : ""));
            }
            for (String s : shortcuts.keySet()) if (s.startsWith(typed)) words.add(s);
            for (String w : words) {
                if (out.size() >= MAX_SUGGESTIONS) break;
                out.add(new Suggestion(w, w.trim()));
            }
            return out;
        }
        String verb = typed.substring(0, space);
        String rest = typed.substring(space + 1);
        Command c = parser.commandFor(verb);
        if (c == null || !c.takesObject()) return out;
        for (String obj : new TreeSet<>(c.objects(this))) {
            if (out.size() >= MAX_SUGGESTIONS) break;
            if (obj.startsWith(rest)) out.add(new Suggestion(verb + " " + obj, obj));
        }
        return out;
    }

    @Override
    public List<WordSpan> classify(String text) {
        init();
        List<WordSpan> spans = new ArrayList<>();
        if (text == null || pendingAnswer != null) return spans;
        List<int[]> words = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\S+").matcher(text);
        while (m.find()) words.add(new int[] { m.start(), m.end() });
        if (words.isEmpty()) return spans;
        boolean endsInWord = !Character.isWhitespace(text.charAt(text.length() - 1));

        String line = CommandParser.normalize(text);
        if (shortcuts.containsKey(line)) {
            spans.add(new WordSpan(words.get(0)[0], words.get(words.size() - 1)[1], WordKind.VERB));
            return spans;
        }
        int[] first = words.get(0);
        String verb = text.substring(first[0], first[1]).toLowerCase();
        Command c = parser.commandFor(verb);
        if (c == null) {
            boolean stillTyping = words.size() == 1 && endsInWord && couldBecomeVerb(verb);
            if (!stillTyping) spans.add(new WordSpan(first[0], first[1], WordKind.UNKNOWN));
            return spans;
        }
        spans.add(new WordSpan(first[0], first[1], WordKind.VERB));
        if (words.size() == 1 || !c.takesObject()) return spans;

        int restStart = words.get(1)[0];
        int restEnd = words.get(words.size() - 1)[1];
        String rest = CommandParser.normalize(text.substring(restStart, restEnd));
        List<String> fit = c.objects(this);
        String object = vocabulary.canonical(rest);
        if (object == null && fit.contains(rest)) object = rest;
        if (object != null && fit.contains(object)) {
            spans.add(new WordSpan(restStart, restEnd, WordKind.OBJECT));
        } else if (!(endsInWord && couldBecomeObject(rest, fit))) {
            spans.add(new WordSpan(restStart, restEnd, WordKind.UNKNOWN));
        }
        return spans;
    }

    private boolean couldBecomeVerb(String prefix) {
        for (Command c : commands) for (String v : c.verbs()) if (v.startsWith(prefix)) return true;
        for (String s : shortcuts.keySet()) if (s.startsWith(prefix)) return true;
        return false;
    }

    private boolean couldBecomeObject(String prefix, List<String> fit) {
        for (String o : fit) if (o.startsWith(prefix)) return true;
        return false;
    }
}
