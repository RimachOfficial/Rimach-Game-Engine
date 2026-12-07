package testScripts;

import java.awt.event.KeyEvent;
import java.awt.event.MouseWheelEvent;
import java.util.ArrayList;
import java.util.List;

import components.UITextInputComponent;
import engine.GameObject;
import engine.InputManager;
import engine.story.InputAssist;
import engine.story.Suggestion;
import engine.story.WordKind;
import engine.story.WordSpan;

/**
 * Typing: the input manager latches typed text, edit keys and the mouse wheel
 * per frame, and the text input box edits, submits and completes a line.
 */
public class TestTextInput {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;
    private final javax.swing.JPanel source = new javax.swing.JPanel();

    public void run() {
        results.add("=== TestTextInput ===");
        InputManager previous = InputManager.getCurrent();
        try {
            testTypedTextIsLatchedPerFrame();
            testControlCharactersAreNotText();
            testWheelIsLatchedPerFrame();
            testTypingInsertsAtTheCaret();
            testHeldBackspaceKeepsDeleting();
            testCaretKeys();
            testEnterSubmitsAndClears();
            testEmptyEnterSubmitsNothing();
            testUpAndDownWalkEarlierCommands();
            testTabAcceptsTheTopSuggestion();
            testSuggestionsFollowTheText();
            testWithoutAnAssistTabDoesNothing();
            testAnUnfocusedBoxIgnoresTyping();
        } finally {
            InputManager.setCurrent(previous);
        }
        results.add("TestTextInput: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() { return results; }

    private void check(boolean condition, String label) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label); failed++; }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private void type(InputManager in, String text) {
        for (char c : text.toCharArray()) {
            in.keyTyped(new KeyEvent(source, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, c));
        }
    }

    /** A key going down; a held key sends this again for every auto-repeat. */
    private void press(InputManager in, int code) {
        in.keyPressed(new KeyEvent(source, KeyEvent.KEY_PRESSED, 0, 0, code, KeyEvent.CHAR_UNDEFINED));
    }

    private void release(InputManager in, int code) {
        in.keyReleased(new KeyEvent(source, KeyEvent.KEY_RELEASED, 0, 0, code, KeyEvent.CHAR_UNDEFINED));
    }

    private void tap(InputManager in, int code) {
        press(in, code);
        release(in, code);
    }

    /** A box on an object, driven by its own input manager. */
    private static final class Box {
        final InputManager in = new InputManager();
        final UITextInputComponent box = new UITextInputComponent();
        final GameObject owner = new GameObject(0, 0, "Input");
        final List<String> submitted = new ArrayList<>();
        Box() {
            owner.Add_Script(box);
            box.addSubmitListener(submitted::add);
            InputManager.setCurrent(in);
        }
        /** One frame: the presses so far become this frame's, then the box updates. */
        void frame() {
            InputManager.setCurrent(in);
            in.beginFrame();
            box.Update(owner);
        }
    }

    /** Suggests whole commands that start with the text. */
    private static final class Commands implements InputAssist {
        final List<String> all = List.of("go north", "go south", "look", "take eye");
        @Override public List<Suggestion> suggest(String text) {
            List<Suggestion> out = new ArrayList<>();
            for (String c : all) if (!text.isEmpty() && c.startsWith(text)) out.add(new Suggestion(c, c));
            return out;
        }
        @Override public List<WordSpan> classify(String text) {
            return List.of(new WordSpan(0, text.length(), WordKind.VERB));
        }
    }

    // ==========================================
    // TESTS
    // ==========================================

    private void testTypedTextIsLatchedPerFrame() {
        InputManager in = new InputManager();
        type(in, "go");
        check(in.typedText().isEmpty(), "Typed text is not seen before the frame starts");
        in.beginFrame();
        check("go".equals(in.typedText()), "A frame sees the text typed since the last frame, in order");
        in.beginFrame();
        check(in.typedText().isEmpty(), "The next frame starts with no text");
    }

    private void testControlCharactersAreNotText() {
        InputManager in = new InputManager();
        type(in, "a\b\n\t\u001b\u007fb");
        in.beginFrame();
        check("ab".equals(in.typedText()), "Backspace, Enter, Tab, Escape and Delete are keys, not text");
    }

    private void testWheelIsLatchedPerFrame() {
        InputManager in = new InputManager();
        in.mouseWheelMoved(new MouseWheelEvent(source, MouseWheelEvent.MOUSE_WHEEL, 0, 0, 0, 0, 0, false,
            MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 1));
        in.mouseWheelMoved(new MouseWheelEvent(source, MouseWheelEvent.MOUSE_WHEEL, 0, 0, 0, 0, 0, false,
            MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 1));
        in.beginFrame();
        check(in.wheelRotation() == 2, "The wheel's notches since the last frame add up");
        in.beginFrame();
        check(in.wheelRotation() == 0, "And are used up by the frame");
    }

    private void testTypingInsertsAtTheCaret() {
        Box b = new Box();
        type(b.in, "gonorth");
        b.frame();
        check("gonorth".equals(b.box.getText()) && b.box.getCaret() == 7, "Typed text goes into the box");
        for (int i = 0; i < 5; i++) tap(b.in, KeyEvent.VK_LEFT);
        type(b.in, " ");
        b.frame();
        check("go north".equals(b.box.getText()), "Text is inserted at the caret");
        check(b.box.getCaret() == 3, "The caret moves past what was typed");
    }

    private void testHeldBackspaceKeepsDeleting() {
        Box b = new Box();
        type(b.in, "look");
        b.frame();
        press(b.in, KeyEvent.VK_BACK_SPACE);
        press(b.in, KeyEvent.VK_BACK_SPACE);   // auto-repeat while held
        press(b.in, KeyEvent.VK_BACK_SPACE);
        b.frame();
        check("l".equals(b.box.getText()), "A held Backspace deletes once per auto-repeat");
        release(b.in, KeyEvent.VK_BACK_SPACE);
    }

    private void testCaretKeys() {
        Box b = new Box();
        type(b.in, "take");
        b.frame();
        tap(b.in, KeyEvent.VK_HOME);
        b.frame();
        check(b.box.getCaret() == 0, "Home goes to the start");
        tap(b.in, KeyEvent.VK_DELETE);
        b.frame();
        check("ake".equals(b.box.getText()), "Delete removes the character after the caret");
        tap(b.in, KeyEvent.VK_END);
        tap(b.in, KeyEvent.VK_RIGHT);
        b.frame();
        check(b.box.getCaret() == 3, "End goes to the end, and Right stops there");
        tap(b.in, KeyEvent.VK_LEFT);
        tap(b.in, KeyEvent.VK_BACK_SPACE);
        b.frame();
        check("ae".equals(b.box.getText()) && b.box.getCaret() == 1, "Backspace removes the character before the caret");
    }

    private void testEnterSubmitsAndClears() {
        Box b = new Box();
        type(b.in, "  go north  ");
        b.frame();
        tap(b.in, KeyEvent.VK_ENTER);
        b.frame();
        check(b.submitted.equals(List.of("go north")), "Enter submits the line, trimmed");
        check(b.box.getText().isEmpty() && b.box.getCaret() == 0, "And clears the box");
    }

    private void testEmptyEnterSubmitsNothing() {
        Box b = new Box();
        type(b.in, "   ");
        b.frame();
        tap(b.in, KeyEvent.VK_ENTER);
        b.frame();
        check(b.submitted.isEmpty(), "An empty line is not submitted");
    }

    private void testUpAndDownWalkEarlierCommands() {
        Box b = new Box();
        type(b.in, "look");
        tap(b.in, KeyEvent.VK_ENTER);
        b.frame();
        type(b.in, "go west");
        tap(b.in, KeyEvent.VK_ENTER);
        b.frame();
        tap(b.in, KeyEvent.VK_UP);
        b.frame();
        check("go west".equals(b.box.getText()), "Up brings back the last command");
        tap(b.in, KeyEvent.VK_UP);
        b.frame();
        check("look".equals(b.box.getText()), "Up again goes further back");
        tap(b.in, KeyEvent.VK_UP);
        b.frame();
        check("look".equals(b.box.getText()), "It stops at the oldest");
        tap(b.in, KeyEvent.VK_DOWN);
        b.frame();
        check("go west".equals(b.box.getText()), "Down comes forward again");
        tap(b.in, KeyEvent.VK_DOWN);
        b.frame();
        check(b.box.getText().isEmpty(), "Past the newest, the box is empty again");
    }

    private void testTabAcceptsTheTopSuggestion() {
        Box b = new Box();
        b.box.setAssist(new Commands());
        type(b.in, "go");
        b.frame();
        tap(b.in, KeyEvent.VK_TAB);
        b.frame();
        check("go north".equals(b.box.getText()), "Tab takes the top suggestion");
        check(b.box.getCaret() == 8, "With the caret at its end");
    }

    private void testSuggestionsFollowTheText() {
        Box b = new Box();
        b.box.setAssist(new Commands());
        type(b.in, "go");
        b.frame();
        check(b.box.getSuggestions().size() == 2, "The box shows what its assist suggests for the text");
        type(b.in, " s");
        b.frame();
        check(b.box.getSuggestions().size() == 1
            && "go south".equals(b.box.getSuggestions().get(0).text()), "Suggestions follow the text as it changes");
        check(b.box.getWordSpans().size() == 1 && b.box.getWordSpans().get(0).kind() == WordKind.VERB,
            "The box colours words the way its assist classifies them");
    }

    private void testWithoutAnAssistTabDoesNothing() {
        Box b = new Box();
        type(b.in, "Macbeth");
        tap(b.in, KeyEvent.VK_TAB);
        b.frame();
        check("Macbeth".equals(b.box.getText()), "Without an assist the box is a plain text field");
        check(b.box.getSuggestions().isEmpty(), "And suggests nothing");
    }

    private void testAnUnfocusedBoxIgnoresTyping() {
        Box b = new Box();
        b.box.focused = false;
        type(b.in, "hello");
        tap(b.in, KeyEvent.VK_ENTER);
        b.frame();
        check(b.box.getText().isEmpty() && b.submitted.isEmpty(), "A box without focus ignores the keyboard");
    }
}
