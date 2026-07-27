package engine;

import components.LightComponent;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.MultipleGradientPaint.CycleMethod;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Static darkness-overlay system that renders a full-screen ambient
 * darkness layer with dynamic point-light holes punched through by
 * {@link LightComponent} instances.
 * <p>
 * The lightmap is built in screen space on a cached {@link BufferedImage}
 * that is only reallocated when the viewport dimensions change, preventing
 * GC stutter from frequent allocations.
 * </p>
 *
 * <h3>Usage</h3>
 * <pre>{@code
 * // Each frame during gameplay:
 * LightSystem.clearLights();
 * for (GameObject obj : scene.getAllGameObjectsFlat()) {
 *     LightComponent lc = obj.GetComponent(LightComponent.class);
 *     if (lc != null && obj.isActive()) {
 *         LightSystem.registerLight(lc);
 *     }
 * }
 * LightSystem.render(g2, screenWidth, screenHeight, camera);
 * }</pre>
 */
public final class LightSystem {

    // ==========================================
    // AMBIENT LEVEL
    // ==========================================

    /**
     * Global ambient light level.
     * <ul>
     *   <li>1.0 = full daylight (no darkness overlay)</li>
     *   <li>0.5 = half darkness</li>
     *   <li>0.0 = pitch black (lights reveal the world)</li>
     * </ul>
     */
    private static float ambientLevel = 1.0f;

    /** Registered light sources for the current frame. */
    private static final List<LightComponent> lights = new ArrayList<>();

    // ==========================================
    // CACHED LIGHTMAP BUFFER
    // ==========================================

    /** Reusable off-screen lightmap. Reallocated only when dimensions change. */
    private static BufferedImage lightmap = null;

    /** Previously known dimensions, used to detect resize. */
    private static int cachedWidth  = 0;
    private static int cachedHeight = 0;

    private LightSystem() {}

    // ==========================================
    // AMBIENT API
    // ==========================================

    /**
     * Sets the global ambient light level.
     *
     * @param level 1.0 = full daylight, 0.0 = pitch black
     */
    public static void setAmbientLevel(float level) {
        ambientLevel = Math.max(0.0f, Math.min(1.0f, level));
    }

    /** Returns the current ambient light level (0.0–1.0). */
    public static float getAmbientLevel() {
        return ambientLevel;
    }

    // ==========================================
    // LIGHT REGISTRATION
    // ==========================================

    /**
     * Registers a light component for this frame's render pass.
     * Call {@link #clearLights()} at the start of each frame, then
     * register every active light in the scene.
     *
     * @param light the light component to render
     */
    public static void registerLight(LightComponent light) {
        if (light != null) {
            lights.add(light);
        }
    }

    /**
     * Clears all registered lights. Call this once at the start of
     * every frame before scanning the scene and re-registering lights.
     */
    public static void clearLights() {
        lights.clear();
    }

    // ==========================================
    // RENDER
    // ==========================================

    /**
     * Renders the darkness overlay with dynamic light holes onto the
     * main graphics context.
     * <p>
     * This method should be called <b>after</b> all game entities and
     * tilemaps have been rendered, but <b>before</b> top-level screen UI.
     * The camera transform must have been restored already (i.e. this
     * operates in screen space).
     * </p>
     *
     * @param g2            the main graphics context to draw onto
     * @param screenWidth   current viewport width in pixels
     * @param screenHeight  current viewport height in pixels
     * @param camera        the active camera (for world-to-screen conversion)
     */
    public static void render(Graphics2D g2, int screenWidth, int screenHeight,
                              Camera camera) {
        // -- Early-out: no darkness at full daylight, or zero dimensions --
        if (ambientLevel >= 1.0f || screenWidth <= 0 || screenHeight <= 0) {
            return;
        }

        // -- Resize lightmap buffer only when dimensions change --
        if (lightmap == null || cachedWidth != screenWidth || cachedHeight != screenHeight) {
            lightmap = new BufferedImage(screenWidth, screenHeight, BufferedImage.TYPE_INT_ARGB);
            cachedWidth  = screenWidth;
            cachedHeight = screenHeight;
        }

        // -- Render into the lightmap --
        Graphics2D lg = lightmap.createGraphics();
        try {
            // 1. Fill with ambient darkness
            int ambientAlpha = Math.round((1.0f - ambientLevel) * 255);
            lg.setColor(new Color(0, 0, 0, ambientAlpha));
            lg.fillRect(0, 0, screenWidth, screenHeight);

            if (!lights.isEmpty()) {
                // 2. Punch light holes using DstOut: drawing bright pixels onto a
                //    dark layer *removes* opacity, revealing the scene beneath.
                lg.setComposite(AlphaComposite.DstOut);

                for (LightComponent light : lights) {
                    renderLightHole(lg, light, camera, screenWidth, screenHeight);
                }

                // 3. Apply colour tinting using SrcOver at low alpha
                lg.setComposite(AlphaComposite.SrcOver);

                for (LightComponent light : lights) {
                    renderLightTint(lg, light, camera, screenWidth, screenHeight);
                }
            }
        } finally {
            lg.dispose();
        }

        // -- Draw the lightmap onto the main graphics --
        g2.drawImage(lightmap, 0, 0, null);
    }

    // ==========================================
    // INTERNAL: Single light hole (DstOut pass)
    // ==========================================

    /**
     * Renders a single light hole into the lightmap using DstOut compositing.
     * This subtracts darkness where the light falls, revealing the scene.
     */
    private static void renderLightHole(Graphics2D lg, LightComponent light,
                                        Camera camera,
                                        int screenWidth, int screenHeight) {
        // World-to-screen conversion — use the camera passed into render()
        GameObject parent = findParent(light);
        if (parent == null) return;

        float worldX = parent.getGameObject_XPos();
        float worldY = parent.getGameObject_YPos();

        int sx = camera.worldToScreenX(worldX);
        int sy = camera.worldToScreenY(worldY);

        // Radius scales with zoom so the light feels consistent in screen space
        float effectiveRadius = light.getEffectiveRadius() * camera.getZoom();
        if (effectiveRadius <= 0f) return;

        // The DstOut "punch" is an alpha gradient: fully white at center
        // (removes all darkness) fading to transparent at the edge (leaves darkness).
        float intensity = Math.max(0f, Math.min(1f, light.intensity));
        float centerFraction = intensity; // DstOut: 0.0 = no removal, 1.0 = full removal
        // Edge always 0.0 so darkness remains outside the radius

        Point2D center = new Point2D.Float(sx, sy);
        float[] dist   = {0.0f, 1.0f};
        Color[] colors = {
            new Color(0, 0, 0, Math.round(centerFraction * 255)),
            new Color(0, 0, 0, 0)
        };

        RadialGradientPaint gradient = new RadialGradientPaint(
            center, effectiveRadius, dist, colors, CycleMethod.NO_CYCLE);

        lg.setPaint(gradient);
        lg.fillOval(sx - Math.round(effectiveRadius),
                    sy - Math.round(effectiveRadius),
                    Math.round(effectiveRadius * 2),
                    Math.round(effectiveRadius * 2));
    }

    // ==========================================
    // INTERNAL: Light colour tint (SrcOver pass)
    // ==========================================

    /**
     * Renders a soft coloured glow overlay for the light, giving the
     * lit area a tint (e.g. warm orange for fire, cool blue for moonlight).
     * <p>
     * Uses SrcOver compositing at low alpha so the scene underneath is
     * visible but tinted. The tint is purely aesthetic — the actual
     * visibility is handled by the DstOut pass.
     * </p>
     */
    private static void renderLightTint(Graphics2D lg, LightComponent light,
                                        Camera camera,
                                        int screenWidth, int screenHeight) {
        // Skip if the light colour is white (no tint) or intensity is zero
        if (light.color == Color.WHITE || light.intensity <= 0f) return;

        GameObject parent = findParent(light);
        if (parent == null) return;

        float worldX = parent.getGameObject_XPos();
        float worldY = parent.getGameObject_YPos();

        int sx = camera.worldToScreenX(worldX);
        int sy = camera.worldToScreenY(worldY);

        float effectiveRadius = light.getEffectiveRadius() * camera.getZoom();
        if (effectiveRadius <= 0f) return;

        // Subtle tint: use a fraction of the light's colour alpha
        float tintAlpha = light.intensity * 0.35f; // 35% tint strength max

        Point2D center = new Point2D.Float(sx, sy);
        float[] dist   = {0.0f, 1.0f};
        Color[] colors = {
            new Color(light.color.getRed(),   light.color.getGreen(),
                      light.color.getBlue(),   Math.round(tintAlpha * 255)),
            new Color(light.color.getRed(),   light.color.getGreen(),
                      light.color.getBlue(),   0)
        };

        RadialGradientPaint gradient = new RadialGradientPaint(
            center, effectiveRadius, dist, colors, CycleMethod.NO_CYCLE);

        lg.setPaint(gradient);
        lg.fillOval(sx - Math.round(effectiveRadius),
                    sy - Math.round(effectiveRadius),
                    Math.round(effectiveRadius * 2),
                    Math.round(effectiveRadius * 2));
    }

    // ==========================================
    // INTERNAL: Find parent GameObject from component
    // ==========================================

    /**
     * Scans the active scene to find the {@link GameObject} that owns the
     * given {@link LightComponent}.
     * <p>
     * This linear scan is called once per light per frame. In practice,
     * the number of lights is very small (tens at most), so the overhead
     * is negligible.
     * </p>
     */
    private static GameObject findParent(LightComponent light) {
        Scene scene = EngineContext.getActiveScene();
        if (scene == null) return null;

        for (GameObject obj : scene.getAllGameObjectsFlat()) {
            if (obj.GetComponent(LightComponent.class) == light) {
                return obj;
            }
        }
        return null;
    }
}