package components;

import java.awt.Graphics2D;

import engine.Camera;

/**
 * Shared by the UI components when they sit on the screen instead of in the
 * world ({@code screenSpace = true}).
 * <p>
 * A screen-space element is laid out in game pixels (the game's resolution,
 * the same pixels the mouse reports) with (0, 0) at the top-left of the view.
 * It is drawn after the world and its lighting, scaled to the window, so it
 * stays put when the camera moves and is never darkened.
 * </p>
 */
final class ScreenUI {

    private ScreenUI() {}

    /**
     * A graphics context that draws game pixels into the on-screen view rect.
     * The caller disposes it.
     */
    static Graphics2D open(Graphics2D g2, int viewX, int viewY, int viewW, int viewH) {
        Graphics2D g = (Graphics2D) g2.create();
        g.translate(viewX, viewY);
        Camera cam = Camera.getCurrent();
        if (cam != null && cam.getViewportWidth() > 0 && cam.getViewportHeight() > 0) {
            g.scale(viewW / (double) cam.getViewportWidth(), viewH / (double) cam.getViewportHeight());
        }
        g.clipRect(0, 0, cam != null ? cam.getViewportWidth() : viewW, cam != null ? cam.getViewportHeight() : viewH);
        return g;
    }

    /**
     * Whether an element draws during the world pass: always when it lives in
     * the world, and in the editor's scene view so a screen element can be
     * placed there.
     */
    static boolean drawsInWorld(boolean screenSpace) {
        return !screenSpace || engine.EditorHooks.isSceneEditorVisible();
    }

    /** The object a script is attached to, found once when it hasn't updated yet. */
    static engine.GameObject findOwner(engine.Scene scene, engine.ScriptObject script) {
        if (scene == null) return null;
        for (engine.GameObject o : scene.getAllGameObjectsFlat()) {
            if (o.getGameObjectScripts().contains(script)) return o;
        }
        return null;
    }

    /** The mouse in the element's own space: game pixels on screen, or the world under the camera. */
    static int mouseX(engine.InputManager input, boolean screenSpace) {
        Camera cam = Camera.getCurrent();
        if (screenSpace || cam == null) return input.getMouseX();
        return Math.round(cam.screenToWorldX(input.getMouseX()));
    }

    static int mouseY(engine.InputManager input, boolean screenSpace) {
        Camera cam = Camera.getCurrent();
        if (screenSpace || cam == null) return input.getMouseY();
        return Math.round(cam.screenToWorldY(input.getMouseY()));
    }
}
