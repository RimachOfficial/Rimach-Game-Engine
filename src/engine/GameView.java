package engine;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;

/**
 * Makes a game look the same at every window size and render resolution.
 * <p>
 * A game is laid out in its <b>design resolution</b> (for example 768 x 432):
 * the camera always sees that many world pixels at zoom 1, and screen UI is
 * placed in those pixels. The <b>render resolution</b> (chosen in Preferences)
 * only sets how sharp the frame is: the frame is drawn into a buffer of that
 * size with the design pixels scaled to fill it. The buffer is then fitted
 * into the window with black bars where the shapes differ.
 * </p>
 * <p>
 * The fit is worked out when the window or render size changes
 * ({@link #setPanelSize}, {@link #setRenderSize}), never per frame.
 * </p>
 */
public final class GameView {

    private final int designWidth;
    private final int designHeight;
    private int renderWidth;
    private int renderHeight;

    private int panelWidth = -1;
    private int panelHeight = -1;
    private int viewX, viewY, viewWidth, viewHeight;
    private int layoutCount;

    private BufferedImage buffer;

    /**
     * @param designWidth  width the game is laid out in, in game pixels
     * @param designHeight height the game is laid out in, in game pixels
     */
    public GameView(int designWidth, int designHeight) {
        this.designWidth = Math.max(1, designWidth);
        this.designHeight = Math.max(1, designHeight);
        this.renderWidth = this.designWidth;
        this.renderHeight = this.designHeight;
    }

    /** @return the design width, in game pixels */
    public int getDesignWidth() { return designWidth; }

    /** @return the design height, in game pixels */
    public int getDesignHeight() { return designHeight; }

    /** @return the width of the frame buffer */
    public int getRenderWidth() { return renderWidth; }

    /** @return the height of the frame buffer */
    public int getRenderHeight() { return renderHeight; }

    /**
     * Sets how many pixels the frame is drawn with. It changes sharpness only,
     * not what the game shows.
     */
    public void setRenderSize(int width, int height) {
        width = Math.max(1, width);
        height = Math.max(1, height);
        if (width == renderWidth && height == renderHeight) return;
        renderWidth = width;
        renderHeight = height;
        buffer = null;
    }

    /**
     * The window (or panel) the game is shown in has this size. Call it when
     * the window is resized; nothing is recomputed if the size didn't change.
     */
    public void setPanelSize(int width, int height) {
        if (width == panelWidth && height == panelHeight) return;
        panelWidth = width;
        panelHeight = height;
        layoutCount++;
        if (width <= 0 || height <= 0) {
            viewX = viewY = 0;
            viewWidth = viewHeight = 0;
            return;
        }
        // Largest rect with the design's shape that fits, centred
        long byWidth = (long) width * designHeight;
        long byHeight = (long) height * designWidth;
        if (byWidth > byHeight) {
            viewHeight = height;
            viewWidth = Math.max(1, Math.round(height * designWidth / (float) designHeight));
        } else {
            viewWidth = width;
            viewHeight = Math.max(1, Math.round(width * designHeight / (float) designWidth));
        }
        viewX = (width - viewWidth) / 2;
        viewY = (height - viewHeight) / 2;
    }

    /** @return how many times the fit has been worked out (for tests) */
    public int getLayoutCount() { return layoutCount; }

    /** @return left edge of the game view in the window */
    public int getViewX() { return viewX; }

    /** @return top edge of the game view in the window */
    public int getViewY() { return viewY; }

    /** @return width of the game view in window pixels */
    public int getViewWidth() { return viewWidth; }

    /** @return height of the game view in window pixels */
    public int getViewHeight() { return viewHeight; }

    /** A window x (such as a mouse click) as a design x, clamped to the view. */
    public int toDesignX(int panelX) {
        return toDesign(panelX - viewX, viewWidth, designWidth);
    }

    /** A window y (such as a mouse click) as a design y, clamped to the view. */
    public int toDesignY(int panelY) {
        return toDesign(panelY - viewY, viewHeight, designHeight);
    }

    private static int toDesign(int inView, int viewSize, int designSize) {
        if (viewSize <= 0) return 0;
        if (inView < 0) inView = 0;
        if (inView >= viewSize) inView = viewSize - 1;
        return Math.min(designSize - 1, (int) ((long) inView * designSize / viewSize));
    }

    /**
     * Draws the scene (and its lighting while playing) into the frame buffer.
     * The camera is given the design size, so it sees the same world at every
     * render resolution.
     *
     * @return the frame buffer, {@link #getRenderWidth()} x {@link #getRenderHeight()}
     */
    public BufferedImage renderFrame(Scene scene, Camera camera, List<GameObject> flatList, boolean gameplay) {
        if (buffer == null) {
            buffer = new BufferedImage(renderWidth, renderHeight, BufferedImage.TYPE_INT_ARGB);
        }
        Graphics2D g = buffer.createGraphics();
        try {
            g.setBackground(Color.BLACK);
            g.clearRect(0, 0, renderWidth, renderHeight);
            if (scene == null || scene.GetGameObjects() == null) return buffer;
            camera.setViewportSize(designWidth, designHeight);
            g.scale(renderWidth / (double) designWidth, renderHeight / (double) designHeight);
            SceneRenderer.renderScene(g, camera, scene, flatList, gameplay, renderWidth, renderHeight);
            if (gameplay) LightSystem.render(g, designWidth, designHeight, camera);
        } finally {
            g.dispose();
        }
        return buffer;
    }

    /**
     * Fills the window black and draws the last frame into the game view.
     * Screen-space UI goes on top afterwards, in the same view rect.
     */
    public void present(Graphics2D g2) {
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, Math.max(0, panelWidth), Math.max(0, panelHeight));
        if (buffer == null || viewWidth <= 0 || viewHeight <= 0) return;
        Object oldAA = g2.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        Object oldInterp = g2.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g2.drawImage(buffer, viewX, viewY, viewWidth, viewHeight, null);
        if (oldAA != null) g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, oldAA);
        if (oldInterp != null) g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldInterp);
    }
}
