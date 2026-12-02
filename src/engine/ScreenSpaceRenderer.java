package engine;

import java.awt.Graphics2D;

/**
 * Implemented by scripts that draw a HUD in screen space, on top of the scaled
 * game view (for example a health or score panel that stays sharp at any
 * window size).
 * <p>
 * The editor's Game Preview and the standalone player call
 * {@link #renderScreenSpace} once per frame for every such script on an active
 * object, after the scene and lighting are drawn.
 * </p>
 */
public interface ScreenSpaceRenderer {

    /**
     * Draws the HUD.
     *
     * @param scene the scene being shown
     * @param g2    graphics for the whole window, in window pixels
     * @param viewX left edge of the game view in the window
     * @param viewY top edge of the game view in the window
     * @param viewW width of the game view in window pixels
     * @param viewH height of the game view in window pixels
     */
    void renderScreenSpace(Scene scene, Graphics2D g2, int viewX, int viewY, int viewW, int viewH);
}
