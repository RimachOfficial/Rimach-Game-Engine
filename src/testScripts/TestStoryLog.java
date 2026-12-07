package testScripts;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import components.UIStoryLogComponent;
import engine.GameObject;
import engine.InputManager;
import engine.save.GameSave;
import engine.story.LogLayout;
import engine.story.StoryLog;
import engine.story.StoryLog.Speaker;

/**
 * The story log keeps what the game said and what the player typed, lays it
 * out with its line breaks, scrolls back, and saves like any other script.
 */
public class TestStoryLog {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestStoryLog ===");
        InputManager previous = InputManager.getCurrent();
        try {
            testNarrateAndPlayerLinesAreKeptInOrder();
            testListenersHearNewEntries();
            testTheLimitDropsTheOldest();
            testLayoutKeepsLineBreaksAndBreaksLongWords();
            testPlayerLinesShowAPrompt();
            testAtTheBottomTheViewFollows();
            testScrolledUpTheViewStaysPut();
            testScrollingStopsAtBothEnds();
            testTheWheelScrolls();
            testNewNarrationTypesOut();
            testTheLogSavesAndLoads();
        } finally {
            InputManager.setCurrent(previous);
        }
        results.add("TestStoryLog: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() { return results; }

    private void check(boolean condition, String label) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label); failed++; }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    /** Metrics of a monospaced font, so a width holds a known number of characters. */
    private static FontMetrics mono() {
        BufferedImage img = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setFont(new Font("Monospaced", Font.PLAIN, 14));
        FontMetrics fm = g.getFontMetrics();
        g.dispose();
        return fm;
    }

    private static List<String> texts(List<LogLayout.Line> lines) {
        List<String> out = new ArrayList<>();
        for (LogLayout.Line l : lines) out.add(l.text());
        return out;
    }

    /** A log box showing a few lines, with typing off unless a test turns it on. */
    private static UIStoryLogComponent box() {
        UIStoryLogComponent box = new UIStoryLogComponent();
        box.typeOut = false;
        box.height = box.padding * 2 + box.lineHeight() * 4;   // four lines visible
        return box;
    }

    // ==========================================
    // TESTS
    // ==========================================

    private void testNarrateAndPlayerLinesAreKeptInOrder() {
        StoryLog log = new StoryLog(new ArrayList<>());
        log.narrate("You are in a dark cave.");
        log.player("go north");
        log.narrate("You can't go that way.");
        check(log.entries().size() == 3, "Every line is kept");
        check(log.entries().get(1).speaker() == Speaker.PLAYER && "go north".equals(log.entries().get(1).text()),
            "What the player typed is kept as the player's line");
        check(log.entries().get(2).speaker() == Speaker.NARRATOR, "The game's replies are the narrator's");
    }

    private void testListenersHearNewEntries() {
        StoryLog log = new StoryLog(new ArrayList<>());
        List<String> heard = new ArrayList<>();
        log.addListener(e -> heard.add(e.text()));
        log.narrate("Thunder.");
        log.player("look");
        check(heard.equals(List.of("Thunder.", "look")), "Listeners hear each new entry");
    }

    private void testTheLimitDropsTheOldest() {
        StoryLog log = new StoryLog(new ArrayList<>());
        log.setLimit(3);
        for (int i = 1; i <= 5; i++) log.narrate("line " + i);
        check(log.entries().size() == 3 && "line 3".equals(log.entries().get(0).text()),
            "Past the limit the oldest entries are dropped");
    }

    private void testLayoutKeepsLineBreaksAndBreaksLongWords() {
        FontMetrics fm = mono();
        int tenChars = fm.charWidth('m') * 10;
        List<StoryLog.Entry> entries = List.of(
            new StoryLog.Entry(Speaker.NARRATOR, "Double, double\n\ntoil and trouble"),
            new StoryLog.Entry(Speaker.NARRATOR, "abcdefghijklmnopqrstuvwxy"));
        List<String> lines = texts(LogLayout.wrap(entries, fm, tenChars));
        check(lines.subList(0, 4).equals(List.of("Double,", "double", "", "toil and")),
            "Words wrap to the width and \\n and blank lines are kept: " + lines);
        check(lines.contains("abcdefghij") && lines.contains("klmnopqrst") && lines.contains("uvwxy"),
            "A word longer than the width is broken across lines");
        int gap = lines.indexOf("trouble") + 1;
        check(gap < lines.size() && lines.get(gap).isEmpty(), "Entries are separated by a blank line");
    }

    private void testPlayerLinesShowAPrompt() {
        List<LogLayout.Line> lines = LogLayout.wrap(
            List.of(new StoryLog.Entry(Speaker.PLAYER, "take eye")), mono(), 500);
        check("> take eye".equals(lines.get(0).text()) && lines.get(0).speaker() == Speaker.PLAYER,
            "The player's lines are shown after a > prompt, marked as the player's");
    }

    private void testAtTheBottomTheViewFollows() {
        UIStoryLogComponent box = box();
        for (int i = 0; i < 10; i++) box.log().narrate("line " + i);
        check(box.isAtBottom() && !box.hasMoreBelow(), "At the bottom, new text stays in view");
        List<String> shown = texts(box.visibleLines());
        check(shown.get(shown.size() - 1).equals("line 9"), "The newest line is the last one shown");
    }

    private void testScrolledUpTheViewStaysPut() {
        UIStoryLogComponent box = box();
        for (int i = 0; i < 10; i++) box.log().narrate("line " + i);
        box.scrollBy(-6);
        List<String> before = texts(box.visibleLines());
        box.log().narrate("new line");
        check(texts(box.visibleLines()).equals(before), "Scrolled up, new text doesn't move what you're reading");
        check(box.hasMoreBelow(), "And the box shows there is more below");
    }

    private void testScrollingStopsAtBothEnds() {
        UIStoryLogComponent box = box();
        for (int i = 0; i < 10; i++) box.log().narrate("line " + i);
        box.scrollBy(-1000);
        check("line 0".equals(texts(box.visibleLines()).get(0)), "Scrolling up stops at the first line");
        box.scrollBy(1000);
        check(box.isAtBottom(), "Scrolling down stops at the newest line");
    }

    private void testTheWheelScrolls() {
        UIStoryLogComponent box = box();
        GameObject owner = new GameObject(0, 0, "Log");
        owner.Add_Script(box);
        for (int i = 0; i < 10; i++) box.log().narrate("line " + i);
        InputManager in = new InputManager();
        InputManager.setCurrent(in);
        javax.swing.JPanel src = new javax.swing.JPanel();
        in.mouseWheelMoved(new java.awt.event.MouseWheelEvent(src, java.awt.event.MouseEvent.MOUSE_WHEEL, 0, 0,
            0, 0, 0, false, java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, -1));
        in.beginFrame();
        box.Update(owner);
        check(!box.isAtBottom(), "Turning the wheel away from you scrolls back");
    }

    private void testNewNarrationTypesOut() {
        UIStoryLogComponent box = box();
        box.typeOut = true;
        box.log().narrate("With a clasp of thunder, three witches appear.");
        String shown = texts(box.visibleLines()).toString();
        check(!shown.contains("witches appear."), "New narration starts typing out, not all at once");
        box.finishTyping();
        check(texts(box.visibleLines()).toString().contains("witches appear."), "Finishing shows the whole text");
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 12; i++) longText.append("verse line ").append(i).append('\n');
        box.typeCharsPerSecond = 1;   // so almost nothing of it is typed yet
        box.log().narrate(longText.toString().trim());
        List<String> view = texts(box.visibleLines());
        check(!view.contains("verse line 11"), "A long narration starts typing...");
        check(view.toString().contains("appear."),
            "...right under the text before it, not after a screen of blank lines it will fill later: " + view);
        box.log().player("look");
        check(!box.isTyping(), "What the player types is never typed out");
    }

    private void testTheLogSavesAndLoads() {
        File dir = new File(System.getProperty("java.io.tmpdir"), "story_log_" + System.nanoTime());
        GameSave.setDirectory(dir.getPath());
        GameSave.useSlot("log");
        try {
            GameObject a = new GameObject(0, 0, "StoryLog");
            UIStoryLogComponent logA = box();
            a.Add_Script(logA);
            logA.log().narrate("You are in a dark cave.");
            logA.log().player("north");
            GameSave.save("history", a);

            GameObject b = new GameObject(0, 0, "StoryLog");
            UIStoryLogComponent logB = box();
            b.Add_Script(logB);
            GameSave.load(b);
            check(logB.log().entries().size() == 2
                && logB.log().entries().get(1).speaker() == Speaker.PLAYER
                && "north".equals(logB.log().entries().get(1).text()),
                "The history, with what the player typed, comes back through GameSave");
            logB.log().narrate("more");
            check(logB.history.size() == 3, "The loaded log keeps writing into its saved history");
        } finally {
            GameSave.flush();
            File[] files = dir.listFiles();
            if (files != null) for (File f : files) f.delete();
            dir.delete();
            GameSave.setDirectory("saves");
            GameSave.useSlot("save");
        }
    }
}
