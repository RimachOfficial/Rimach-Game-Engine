package components;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import engine.GameObject;
import engine.InputManager;
import engine.Scene;
import engine.ScreenSpaceRenderer;
import engine.ScriptObject;
import engine.math.ColorUtils;
import engine.story.InputAssist;
import engine.story.SubmitListener;
import engine.story.Suggestion;
import engine.story.WordKind;
import engine.story.WordSpan;

/**
 * A one-line text box the player types into.
 * <p>
 * Keys: printable characters insert at the caret; Backspace, Delete, Left,
 * Right, Home and End edit; Up and Down walk through earlier lines; Tab takes
 * the top suggestion; Enter submits the line to every {@link SubmitListener}
 * and clears the box.
 * </p>
 * <p>
 * The box doesn't know what a command is. Give it an {@link InputAssist}
 * (a command processor does this itself) and it shows suggestions under the
 * text, the rest of the top suggestion greyed after the caret, and each word
 * in the colour of its kind. Without one it is a plain text field, for
 * questions like "What is your name?".
 * </p>
 */
public class UITextInputComponent implements ScriptObject, ScreenSpaceRenderer {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public String placeholder = "Type a command...";
    public int width = 600;
    public int height = 30;
    public int offsetX = 0;
    public int offsetY = 0;
    public int padding = 8;
    public int fontSize = 15;
    public String bgHexColor = "#101018";
    public String borderHexColor = "#C8C8C8";
    public String textHexColor = "#FFFFFF";
    public String verbHexColor = "#8CF29A";
    public String objectHexColor = "#7FD3FF";
    public String unknownHexColor = "#FF6B6B";
    public String hintHexColor = "#7A7A86";
    /** Whether the box takes the keyboard. Turn it off while something else needs keys. */
    public boolean focused = true;
    /** Sit on the screen (laid out in game pixels) instead of in the world. */
    public boolean screenSpace = true;
    /** Most suggestions listed. */
    public int maxSuggestions = 5;

    // ==========================================
    // INTERNAL STATE
    // ==========================================
    private transient StringBuilder text;
    private transient int caret;
    private transient List<String> history;
    private transient int historyIndex;
    private transient InputAssist assist;
    private transient List<SubmitListener> listeners;
    private transient List<Suggestion> suggestions = Collections.emptyList();
    private transient List<WordSpan> spans = Collections.emptyList();
    private transient GameObject owner;

    private StringBuilder buf() {
        if (text == null) text = new StringBuilder();
        return text;
    }

    private List<String> history() {
        if (history == null) history = new ArrayList<>();
        return history;
    }

    // ==========================================
    // API
    // ==========================================

    /** @return what is typed in the box */
    public String getText() { return buf().toString(); }

    /** Replaces the text and puts the caret at its end. */
    public void setText(String value) {
        buf().setLength(0);
        if (value != null) buf().append(value);
        caret = buf().length();
        textChanged();
    }

    /** @return the caret's position, 0 to the text's length */
    public int getCaret() { return caret; }

    /** Hears every line the player enters. */
    public void addSubmitListener(SubmitListener listener) {
        if (listener == null) return;
        if (listeners == null) listeners = new CopyOnWriteArrayList<>();
        listeners.add(listener);
    }

    public void removeSubmitListener(SubmitListener listener) {
        if (listeners != null) listeners.remove(listener);
    }

    /** Sets what suggests and colours words, or {@code null} for a plain text field. */
    public void setAssist(InputAssist assist) {
        this.assist = assist;
        textChanged();
    }

    public InputAssist getAssist() { return assist; }

    /** @return the suggestions for the current text, best first */
    public List<Suggestion> getSuggestions() { return suggestions; }

    /** @return the words of the current text and their kinds */
    public List<WordSpan> getWordSpans() { return spans; }

    /** Asks the assist again, for when what it knows changed (the player walked into another room). */
    public void refreshSuggestions() { textChanged(); }

    // ==========================================
    // INPUT
    // ==========================================

    @Override
    public boolean runsWhilePaused() { return true; }

    @Override
    public void Update(GameObject parent) {
        owner = parent;
        InputManager input = InputManager.getCurrent();
        if (!focused || input == null) return;
        boolean changed = false;
        for (InputManager.TextEvent e : input.textEvents()) {
            if (e.isChar()) {
                buf().insert(caret, e.ch());
                caret++;
                changed = true;
            } else {
                changed |= key(e.keyCode());
            }
        }
        if (changed) textChanged();
    }

    /** Handles one key press; returns whether the text or caret changed. */
    private boolean key(int code) {
        StringBuilder b = buf();
        switch (code) {
            case KeyEvent.VK_BACK_SPACE:
                if (caret == 0) return false;
                b.deleteCharAt(--caret);
                return true;
            case KeyEvent.VK_DELETE:
                if (caret >= b.length()) return false;
                b.deleteCharAt(caret);
                return true;
            case KeyEvent.VK_LEFT:
                if (caret == 0) return false;
                caret--;
                return true;
            case KeyEvent.VK_RIGHT:
                if (caret >= b.length()) return false;
                caret++;
                return true;
            case KeyEvent.VK_HOME:
                caret = 0;
                return true;
            case KeyEvent.VK_END:
                caret = b.length();
                return true;
            case KeyEvent.VK_UP:
                return walkHistory(-1);
            case KeyEvent.VK_DOWN:
                return walkHistory(+1);
            case KeyEvent.VK_TAB:
                if (suggestions.isEmpty()) return false;
                b.setLength(0);
                b.append(suggestions.get(0).text());
                caret = b.length();
                return true;
            case KeyEvent.VK_ENTER:
                submit();
                return true;
            default:
                return false;
        }
    }

    private boolean walkHistory(int step) {
        List<String> h = history();
        if (h.isEmpty()) return false;
        int next = Math.max(0, Math.min(h.size(), historyIndex + step));
        if (next == historyIndex) return false;
        historyIndex = next;
        buf().setLength(0);
        if (historyIndex < h.size()) buf().append(h.get(historyIndex));
        caret = buf().length();
        return true;
    }

    private void submit() {
        String line = buf().toString().trim();
        buf().setLength(0);
        caret = 0;
        if (line.isEmpty()) return;
        history().add(line);
        historyIndex = history().size();
        if (listeners != null) {
            for (SubmitListener l : listeners) l.submitted(line);
        }
    }

    private void textChanged() {
        String t = buf().toString();
        if (assist == null || t.isBlank()) {
            suggestions = Collections.emptyList();
            spans = assist == null ? Collections.emptyList() : assist.classify(t);
            return;
        }
        List<Suggestion> s = assist.suggest(t);
        suggestions = s.size() > maxSuggestions ? List.copyOf(s.subList(0, maxSuggestions)) : List.copyOf(s);
        spans = List.copyOf(assist.classify(t));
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
        String t = getText();
        List<Suggestion> sugg = suggestions;
        List<WordSpan> words = spans;

        g2.setColor(ColorUtils.parseHexOrFallback(bgHexColor, Color.BLACK));
        g2.fillRoundRect(x, y, width, height, 8, 8);
        g2.setColor(ColorUtils.parseHexOrFallback(borderHexColor, Color.LIGHT_GRAY));
        g2.setStroke(new BasicStroke(focused ? 2 : 1));
        g2.drawRoundRect(x, y, width, height, 8, 8);

        g2.setFont(new Font("Monospaced", Font.PLAIN, fontSize));
        FontMetrics fm = g2.getFontMetrics();
        int baseY = y + (height - fm.getHeight()) / 2 + fm.getAscent();
        int textX = x + padding;
        Color hint = ColorUtils.parseHexOrFallback(hintHexColor, Color.GRAY);

        if (t.isEmpty()) {
            g2.setColor(hint);
            g2.drawString(placeholder != null ? placeholder : "", textX, baseY);
        } else {
            drawColoured(g2, t, words, textX, baseY);
            // the rest of the top suggestion, greyed, after the text
            if (!sugg.isEmpty() && caret == t.length()) {
                String top = sugg.get(0).text();
                if (top.toLowerCase().startsWith(t.toLowerCase()) && top.length() > t.length()) {
                    g2.setColor(hint);
                    g2.drawString(top.substring(t.length()), textX + fm.stringWidth(t), baseY);
                }
            }
        }

        // caret, blinking with the frames that are drawn anyway
        if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cx = textX + fm.stringWidth(t.substring(0, Math.min(caret, t.length())));
            g2.setColor(ColorUtils.parseHexOrFallback(textHexColor, Color.WHITE));
            g2.fillRect(cx, baseY - fm.getAscent() + 2, 2, fm.getAscent());
        }

        // suggestion list under the box
        int rowY = y + height + 2;
        for (Suggestion s : sugg) {
            g2.setColor(new Color(0, 0, 0, 170));
            g2.fillRect(x, rowY, width, fm.getHeight() + 4);
            g2.setColor(hint);
            g2.drawString(s.text(), textX, rowY + 2 + fm.getAscent());
            rowY += fm.getHeight() + 4;
        }
    }

    private void drawColoured(Graphics2D g2, String t, List<WordSpan> words, int x, int baseY) {
        FontMetrics fm = g2.getFontMetrics();
        Color plain = ColorUtils.parseHexOrFallback(textHexColor, Color.WHITE);
        int pos = 0;
        for (WordSpan w : words) {
            int start = Math.max(pos, Math.min(w.start(), t.length()));
            int end = Math.max(start, Math.min(w.end(), t.length()));
            if (start > pos) {
                g2.setColor(plain);
                g2.drawString(t.substring(pos, start), x + fm.stringWidth(t.substring(0, pos)), baseY);
            }
            g2.setColor(colourOf(w.kind(), plain));
            g2.drawString(t.substring(start, end), x + fm.stringWidth(t.substring(0, start)), baseY);
            pos = end;
        }
        if (pos < t.length()) {
            g2.setColor(plain);
            g2.drawString(t.substring(pos), x + fm.stringWidth(t.substring(0, pos)), baseY);
        }
    }

    private Color colourOf(WordKind kind, Color plain) {
        switch (kind) {
            case VERB: return ColorUtils.parseHexOrFallback(verbHexColor, plain);
            case OBJECT: return ColorUtils.parseHexOrFallback(objectHexColor, plain);
            case UNKNOWN: return ColorUtils.parseHexOrFallback(unknownHexColor, plain);
            default: return plain;
        }
    }
}
