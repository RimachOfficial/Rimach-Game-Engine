package components;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import engine.GameObject;
import engine.InputManager;
import engine.Scene;
import engine.ScreenSpaceRenderer;
import engine.ScriptObject;
import engine.math.ColorUtils;
import engine.save.LoadListener;
import engine.story.LogLayout;
import engine.story.StoryLog;

/**
 * Shows the story so far: what the game said and what the player typed, with
 * line breaks kept, the newest narration typed out, and scrollback with the
 * mouse wheel or Page Up / Page Down.
 * <p>
 * Scripts write to it through {@link #log()}:
 * {@code log.log().narrate("You are in a dark cave.")}. Its {@link #history}
 * is a normal field, so {@code GameSave.save("history", logObject)} saves it.
 * </p>
 */
public class UIStoryLogComponent implements ScriptObject, ScreenSpaceRenderer, LoadListener {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public int width = 600;
    public int height = 300;
    public int offsetX = 0;
    public int offsetY = 0;
    public int padding = 12;
    public int fontSize = 14;
    public String bgHexColor = "#0B0B12";
    public String borderHexColor = "#5A5A6A";
    public String textHexColor = "#E8E8E8";
    public String playerHexColor = "#E8C46A";
    /** Type new narration out a few characters at a time. */
    public boolean typeOut = true;
    /** How fast narration types out. */
    public int typeCharsPerSecond = 90;
    /** Most entries kept; the oldest are dropped. */
    public int limit = StoryLog.DEFAULT_LIMIT;
    /** Sit on the screen (laid out in game pixels) instead of in the world. */
    public boolean screenSpace = true;

    /** Everything said so far, oldest first. Saved with {@code GameSave}. */
    public ArrayList<StoryLog.Entry> history = new ArrayList<>();

    // ==========================================
    // INTERNAL STATE
    // ==========================================
    private transient StoryLog log;
    private transient GameObject owner;
    /** Lines scrolled up from the newest; 0 follows new text. */
    private transient int scrollFromBottom;
    private transient StoryLog.Entry typing;
    private transient long typingStartNanos;
    private transient List<LogLayout.Line> layoutCache;
    private transient int layoutWidth = -1;
    private transient FontMetrics metrics;
    private transient int metricsSize = -1;

    // ==========================================
    // API
    // ==========================================

    /** @return the story this box shows; write to it to tell the story */
    public StoryLog log() {
        if (log == null) {
            if (history == null) history = new ArrayList<>();
            log = new StoryLog(history);
            log.setLimit(limit);
            log.addListener(this::entryAdded);
        }
        return log;
    }

    /** Scrolls by {@code lines}: negative goes back to older text, positive towards the newest. */
    public void scrollBy(int lines) {
        int max = Math.max(0, lines().size() - visibleLineCount());
        scrollFromBottom = Math.max(0, Math.min(max, scrollFromBottom - lines));
    }

    /** @return {@code true} while the newest text is in view */
    public boolean isAtBottom() { return scrollFromBottom == 0; }

    /** @return {@code true} when scrolled back, with newer text below the view */
    public boolean hasMoreBelow() { return scrollFromBottom > 0; }

    /** @return {@code true} while the newest narration is still typing out */
    public boolean isTyping() {
        return typing != null && shownChars() < typing.text().length();
    }

    /** Shows the narration being typed out in full. */
    public void finishTyping() { typing = null; }

    /** @return the height of one line, in pixels */
    public int lineHeight() { return metrics().getHeight(); }

    /** @return the lines in view right now, top to bottom */
    public List<LogLayout.Line> visibleLines() {
        List<LogLayout.Line> all = lines();
        int end = Math.max(0, all.size() - scrollFromBottom);
        int start = Math.max(0, end - visibleLineCount());
        List<LogLayout.Line> view = new ArrayList<>(all.subList(start, end));
        if (isTyping() && scrollFromBottom == 0) hideUntyped(view);
        return view;
    }

    // ==========================================
    // EVENTS
    // ==========================================

    private void entryAdded(StoryLog.Entry entry) {
        int before = layoutCache != null ? layoutCache.size() : -1;
        layoutCache = null;
        if (scrollFromBottom > 0 && before >= 0) {
            scrollFromBottom += lines().size() - before;   // keep the reader's place
        }
        if (entry.speaker() == StoryLog.Speaker.NARRATOR && typeOut) {
            typing = entry;
            typingStartNanos = System.nanoTime();
        } else {
            typing = null;
        }
    }

    @Override
    public void onLoaded() {
        log = null;            // the saved history replaced the list: write into the new one
        layoutCache = null;
        typing = null;
        scrollFromBottom = 0;
        log();
    }

    @Override
    public boolean runsWhilePaused() { return true; }

    @Override
    public void Update(GameObject parent) {
        owner = parent;
        InputManager input = InputManager.getCurrent();
        if (input == null) return;
        int wheel = input.wheelRotation();
        if (wheel != 0) scrollBy(wheel * 3);
        if (input.wasKeyPressed(KeyEvent.VK_PAGE_UP)) scrollBy(-(visibleLineCount() - 1));
        if (input.wasKeyPressed(KeyEvent.VK_PAGE_DOWN)) scrollBy(visibleLineCount() - 1);
        if (input.wasMousePressed(MouseEvent.BUTTON1) && isTyping()) finishTyping();
    }

    // ==========================================
    // LAYOUT
    // ==========================================

    private FontMetrics metrics() {
        if (metrics == null || metricsSize != fontSize) {
            BufferedImage img = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setFont(font());
            metrics = g.getFontMetrics();
            g.dispose();
            metricsSize = fontSize;
            layoutCache = null;
        }
        return metrics;
    }

    private Font font() {
        return new Font("Monospaced", Font.PLAIN, fontSize);
    }

    private int textWidth() {
        return Math.max(1, width - padding * 2);
    }

    private int visibleLineCount() {
        return Math.max(1, (height - padding * 2) / lineHeight());
    }

    /** All lines, laid out once per change of the text or the width. */
    private List<LogLayout.Line> lines() {
        FontMetrics fm = metrics();
        if (layoutCache == null || layoutWidth != textWidth()) {
            layoutCache = Collections.unmodifiableList(LogLayout.wrap(log().entries(), fm, textWidth()));
            layoutWidth = textWidth();
        }
        return layoutCache;
    }

    private int shownChars() {
        double seconds = (System.nanoTime() - typingStartNanos) / 1e9;
        return (int) Math.min(Integer.MAX_VALUE, seconds * Math.max(1, typeCharsPerSecond));
    }

    /**
     * While the newest entry types out, its lines in the view show only the
     * typed part; the space it will fill stays blank so nothing moves.
     */
    private void hideUntyped(List<LogLayout.Line> view) {
        String text = typing.text();
        String shownText = text.substring(0, Math.min(text.length(), shownChars()));
        List<LogLayout.Line> full = LogLayout.wrap(List.of(typing), metrics(), textWidth());
        List<LogLayout.Line> part = LogLayout.wrap(List.of(new StoryLog.Entry(typing.speaker(), shownText)),
            metrics(), textWidth());
        int n = Math.min(full.size(), view.size());
        for (int i = 0; i < n; i++) {
            int viewIndex = view.size() - n + i;
            int fullIndex = full.size() - n + i;
            view.set(viewIndex, fullIndex < part.size()
                ? part.get(fullIndex)
                : new LogLayout.Line("", typing.speaker()));
        }
    }

    // ==========================================
    // DRAWING
    // ==========================================

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (ScreenUI.drawsInWorld(screenSpace)) draw(g2, parent);
    }

    @Override
    public void renderScreenSpace(Scene scene, Graphics2D g2, int viewX, int viewY, int viewW, int viewH) {
        if (!screenSpace) return;
        if (owner == null) owner = ScreenUI.findOwner(scene, this);
        if (owner == null) return;
        Graphics2D g = ScreenUI.open(g2, viewX, viewY, viewW, viewH);
        try {
            draw(g, owner);
        } finally {
            g.dispose();
        }
    }

    private void draw(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos() + offsetX;
        int y = parent.getGameObject_YPos() + offsetY;
        g2.setColor(ColorUtils.parseHexOrFallback(bgHexColor, Color.BLACK));
        g2.fillRoundRect(x, y, width, height, 10, 10);
        g2.setColor(ColorUtils.parseHexOrFallback(borderHexColor, Color.GRAY));
        g2.setStroke(new BasicStroke(1));
        g2.drawRoundRect(x, y, width, height, 10, 10);

        g2.setFont(font());
        FontMetrics fm = g2.getFontMetrics();
        Color narrator = ColorUtils.parseHexOrFallback(textHexColor, Color.WHITE);
        Color player = ColorUtils.parseHexOrFallback(playerHexColor, Color.YELLOW);
        int lineY = y + padding + fm.getAscent();
        for (LogLayout.Line line : visibleLines()) {
            g2.setColor(line.speaker() == StoryLog.Speaker.PLAYER ? player : narrator);
            g2.drawString(line.text(), x + padding, lineY);
            lineY += lineHeight();
        }
        if (hasMoreBelow()) {
            String more = "▼ more";
            g2.setColor(player);
            g2.drawString(more, x + width - padding - fm.stringWidth(more), y + height - padding / 2 - 2);
        }
    }
}
