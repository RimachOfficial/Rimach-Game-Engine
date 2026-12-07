package engine.story;

import java.awt.FontMetrics;
import java.util.ArrayList;
import java.util.List;

/**
 * Lays story entries out as lines that fit a width: words wrap, {@code \n}
 * and blank lines are kept, a word too long for the width is broken, the
 * player's entries get a {@code "> "} prompt, and entries are separated by a
 * blank line.
 */
public final class LogLayout {

    /** The prompt in front of the player's lines. */
    public static final String PROMPT = "> ";

    /**
     * One laid-out line.
     *
     * @param text    the text of the line
     * @param speaker whose entry it belongs to
     */
    public record Line(String text, StoryLog.Speaker speaker) {}

    private LogLayout() {}

    /**
     * @param entries the entries, oldest first
     * @param fm      the font's metrics
     * @param width   the width lines must fit, in pixels
     * @return the lines, top to bottom
     */
    public static List<Line> wrap(List<StoryLog.Entry> entries, FontMetrics fm, int width) {
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            StoryLog.Entry e = entries.get(i);
            if (i > 0) lines.add(new Line("", e.speaker()));
            String text = e.speaker() == StoryLog.Speaker.PLAYER ? PROMPT + e.text() : e.text();
            for (String paragraph : text.split("\n", -1)) {
                wrapParagraph(paragraph, fm, Math.max(1, width), e.speaker(), lines);
            }
        }
        return lines;
    }

    private static void wrapParagraph(String paragraph, FontMetrics fm, int width,
                                      StoryLog.Speaker speaker, List<Line> out) {
        if (paragraph.isEmpty()) {
            out.add(new Line("", speaker));
            return;
        }
        // keep leading spaces (indented verse), wrap on the spaces after them
        int indentEnd = 0;
        while (indentEnd < paragraph.length() && paragraph.charAt(indentEnd) == ' ') indentEnd++;
        String indent = paragraph.substring(0, indentEnd);
        StringBuilder line = new StringBuilder(indent);
        boolean lineHasWord = false;
        for (String word : paragraph.substring(indentEnd).split(" +")) {
            if (word.isEmpty()) continue;
            String candidate = lineHasWord ? line + " " + word : line + word;
            if (fm.stringWidth(candidate) <= width) {
                line.setLength(0);
                line.append(candidate);
                lineHasWord = true;
                continue;
            }
            if (lineHasWord) {
                out.add(new Line(line.toString(), speaker));
                line.setLength(0);
                lineHasWord = false;
            }
            // the word alone: break it if it is wider than the line
            String rest = word;
            while (fm.stringWidth(line + rest) > width && rest.length() > 1) {
                int fit = 1;
                while (fit < rest.length() && fm.stringWidth(line + rest.substring(0, fit + 1)) <= width) fit++;
                out.add(new Line(line + rest.substring(0, fit), speaker));
                line.setLength(0);
                rest = rest.substring(fit);
            }
            line.append(rest);
            lineHasWord = true;
        }
        if (lineHasWord || line.length() > 0) out.add(new Line(line.toString(), speaker));
    }
}
