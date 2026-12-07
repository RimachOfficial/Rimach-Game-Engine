package engine;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;

/**
 * Lightweight debug HUD overlay that renders FPS, frame time, game-loop
 * and tick profiling data directly onto the canvas.
 * <p>
 * Designed for use in {@link StandalonePlayer} in debug mode and works
 * with any rendering surface (GamePanel, StandalonePlayer, etc.).
 * All drawing is done relative to screen-space (no camera transform).
 * </p>
 */
public final class DebugOverlay {

    private static final Color BG_COLOR      = new Color(0, 0, 0, 140);
    private static final Color TEXT_COLOR     = Color.GREEN;
    private static final Color WARN_COLOR     = Color.YELLOW;
    private static final Color BAD_COLOR      = Color.RED;
    private static final int   PADDING        = 8;
    private static final int   LINE_HEIGHT    = 16;

    private DebugOverlay() {}

    /**
     * Renders the debug overlay at the top-left corner of the given graphics
     * context. The overlay is drawn in screen space — call this <em>after</em>
     * the camera transform has been restored (or before it's applied).
     *
     * @param g2         the graphics context to draw on
     * @param fpsTracker the FpsTracker providing real frame-completion FPS
     * @param gameLoop   the active GameLoop providing tick profiling data (may be null)
     */
    public static void render(Graphics2D g2, FpsTracker fpsTracker, GameLoop gameLoop) {
        if (fpsTracker == null) return;

        Font originalFont = g2.getFont();
        Color originalColor = g2.getColor();

        g2.setFont(new Font("Monospaced", Font.PLAIN, 13));
        FontMetrics fm = g2.getFontMetrics();

        // Build lines
        int fps = fpsTracker.getFps();
        String fpsLine = "FPS: " + fps;

        // Frame time from FPS (inverse)
        String frameTimeLine;
        if (fps > 0) {
            double ms = 1000.0 / fps;
            frameTimeLine = String.format("Frame: %.2f ms", ms);
        } else {
            frameTimeLine = "Frame: -- ms";
        }

        // Tick profiling from GameLoop
        String minTickLine = "";
        String maxTickLine = "";
        String avgTickLine = "";
        if (gameLoop != null) {
            minTickLine = String.format("Tick min: %.3f ms", gameLoop.getMinTickMs());
            maxTickLine = String.format("Tick max: %.3f ms", gameLoop.getMaxTickMs());
            avgTickLine = String.format("Tick avg: %.3f ms", gameLoop.getAvgTickMs());
        }

        int lineCount = 2 + (gameLoop != null ? 3 : 0); // fps + frame + tick
        int boxWidth  = fm.stringWidth(fpsLine) + PADDING * 2;
        int tempW;
        if ((tempW = fm.stringWidth(frameTimeLine) + PADDING * 2) > boxWidth) boxWidth = tempW;
        if (gameLoop != null) {
            if ((tempW = fm.stringWidth(minTickLine) + PADDING * 2) > boxWidth) boxWidth = tempW;
            if ((tempW = fm.stringWidth(maxTickLine) + PADDING * 2) > boxWidth) boxWidth = tempW;
            if ((tempW = fm.stringWidth(avgTickLine) + PADDING * 2) > boxWidth) boxWidth = tempW;
        }

        int boxHeight = PADDING + lineCount * LINE_HEIGHT + PADDING;
        int x = 10;
        int y = 10;

        // Background
        g2.setColor(BG_COLOR);
        g2.fillRect(x, y, boxWidth, boxHeight);

        // Text
        int textX = x + PADDING;
        int textY = y + PADDING + fm.getAscent();

        // FPS line with color coding
        Color fpsColor = TEXT_COLOR;
        if (fps < 30) fpsColor = BAD_COLOR;
        else if (fps < 50) fpsColor = WARN_COLOR;
        g2.setColor(fpsColor);
        g2.drawString(fpsLine, textX, textY);
        textY += LINE_HEIGHT;

        // Frame time
        g2.setColor(TEXT_COLOR);
        g2.drawString(frameTimeLine, textX, textY);
        textY += LINE_HEIGHT;

        if (gameLoop != null) {
            // Tick min
            g2.setColor(TEXT_COLOR);
            g2.drawString(minTickLine, textX, textY);
            textY += LINE_HEIGHT;

            // Tick max (warn if > 16ms)
            double maxMs = gameLoop.getMaxTickMs();
            Color maxColor = TEXT_COLOR;
            if (maxMs > 16.0) maxColor = BAD_COLOR;
            else if (maxMs > 10.0) maxColor = WARN_COLOR;
            g2.setColor(maxColor);
            g2.drawString(maxTickLine, textX, textY);
            textY += LINE_HEIGHT;

            // Tick avg
            g2.setColor(TEXT_COLOR);
            g2.drawString(avgTickLine, textX, textY);
            textY += LINE_HEIGHT;
        }


        // Restore
        g2.setFont(originalFont);
        g2.setColor(originalColor);
    }
}