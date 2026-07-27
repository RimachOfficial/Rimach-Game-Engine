package engine;

import components.LightComponent;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.MultipleGradientPaint.CycleMethod;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Static darkness-overlay system that renders a full-screen ambient
 * darkness layer with optional dynamic point-light bright spots from
 * {@link LightComponent} instances.
 * <p>
 * The dark overlay works on its own (driven by {@link #ambientLevel}).
 * Lights only add localized bright spots on top — they are NOT required
 * to see the scene.
 * </p>
 * <ul>
 *   <li>{@code ambientLevel = 1.0} → full daylight, no overlay</li>
 *   <li>{@code ambientLevel = 0.3} → scene darkened globally, lights brighten locally</li>
 *   <li>{@code ambientLevel = 0.0} → pitch black, lights reveal the scene</li>
 * </ul>
 * <p>
 * The lightmap is built in screen space on a cached {@link BufferedImage}
 * that is only reallocated when the viewport dimensions change, preventing
 * GC stutter from frequent allocations.
 * </p>
 *
 * <h3>How Light Rendering Works</h3>
 * <ol>
 *   <li>Clear the lightmap to fully transparent.</li>
 *   <li>Fill with black at {@code (1.0 - ambientLevel)} alpha (SrcOver) — the darkness overlay.</li>
 *   <li>For each light, punch a transparent hole through the darkness using
 *       <b>DstOut</b> compositing with a white-to-transparent radial gradient.
 *       DstOut computes {@code Dest * (1 - SrcAlpha)} — at the center where
 *       white alpha is 255, the darkness is fully removed; at the edge the
 *       darkness remains.</li>
 *   <li>For each light, tint the revealed area using <b>SrcOver</b> with a
 *       colored radial gradient, so the area inside the light circle gets a
 *       warm/cool hue.</li>
 * </ol>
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

    // ==========================================
    // LIGHT REGISTRATION (thread-safe)
    // ==========================================

    private static final class LightEntry {
        final LightComponent component;
        final GameObject parent;
        LightEntry(LightComponent c, GameObject p) {
            component = c;
            parent = p;
        }
    }

    private static final List<LightEntry> lights = new CopyOnWriteArrayList<>();

    // ==========================================
    // CACHED LIGHTMAP BUFFER
    // ==========================================

    private static BufferedImage lightmap = null;
    private static int cachedWidth  = 0;
    private static int cachedHeight = 0;

    private LightSystem() {}

    // ==========================================
    // AMBIENT API
    // ==========================================

    public static void setAmbientLevel(float level) {
        ambientLevel = Math.max(0.0f, Math.min(1.0f, level));
    }

    public static float getAmbientLevel() {
        return ambientLevel;
    }

    // ==========================================
    // LIGHT REGISTRATION
    // ==========================================

    public static void registerLight(LightComponent light, GameObject parent) {
        if (light != null && parent != null) {
            lights.add(new LightEntry(light, parent));
        }
    }

    public static void clearLights() {
        lights.clear();
    }

    // ==========================================
    // RENDER
    // ==========================================

    public static void render(Graphics2D g2, int screenWidth, int screenHeight,
                               Camera camera) {
        // -- Early-out: no darkness at full daylight, or zero dimensions --
        if (ambientLevel >= 1.0f || screenWidth <= 0 || screenHeight <= 0) {
            lights.clear();
            return;
        }

        // -- Quick path: no lights, just draw the dark overlay directly on g2 --
        if (lights.isEmpty()) {
            int ambientAlpha = Math.round((1.0f - ambientLevel) * 255);
            g2.setColor(new Color(0, 0, 0, ambientAlpha));
            g2.fillRect(0, 0, screenWidth, screenHeight);
            lights.clear();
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
            // 1. Clear the lightmap to fully transparent
            lg.setComposite(java.awt.AlphaComposite.Clear);
            lg.fillRect(0, 0, screenWidth, screenHeight);
            lg.setComposite(java.awt.AlphaComposite.SrcOver);

            // 2. Draw the dark overlay
            int ambientAlpha = Math.round((1.0f - ambientLevel) * 255);
            lg.setColor(new Color(0, 0, 0, ambientAlpha));
            lg.fillRect(0, 0, screenWidth, screenHeight);

            if (camera == null) {
                lights.clear();
                return;
            }

            // 3. Punch transparent holes through the darkness with DstOut,
            //    then tint those holes with the light color.
            for (LightEntry entry : lights) {
                renderLightHoleAndTint(lg, entry, camera);
            }
        } finally {
            lg.dispose();
        }

        // -- Draw the lightmap onto the main graphics --
        g2.drawImage(lightmap, 0, 0, null);
        lights.clear();
    }

    // ==========================================
    // INTERNAL: Single light — hole punch + tint
    // ==========================================

    /**
     * Two-pass per-light rendering:
     * <ol>
     *   <li><b>DstOut</b> with a white radial gradient to remove darkness
     *       within the light radius.</li>
     *   <li><b>SrcOver</b> with a colored radial gradient to tint the
     *       revealed area.</li>
     * </ol>
     */
    private static void renderLightHoleAndTint(Graphics2D lg, LightEntry entry,
                                                Camera camera) {
        LightComponent light = entry.component;
        GameObject parent = entry.parent;

        float worldX = parent.getGameObject_XPos();
        float worldY = parent.getGameObject_YPos();

        int sx = camera.worldToScreenX(worldX);
        int sy = camera.worldToScreenY(worldY);

        float effectiveRadius = light.getEffectiveRadius() * camera.getZoom();
        if (effectiveRadius <= 0f) return;

        float intensity = Math.max(0f, Math.min(1f, light.intensity));

        // How much of the darkness to remove at the center of this light.
        // When intensity=1.0 we remove all darkness; when intensity=0.5 we
        // only remove half (so some darkness remains).
        float holeAlpha = intensity;
        int holeCenterAlpha = Math.max(0, Math.min(255, Math.round(holeAlpha * 255)));

        Point2D center = new Point2D.Float(sx, sy);
        float[] dist = {0.0f, 1.0f};

        // ------ Pass 1: Punch hole (DstOut) ------
        // DstOut: result = Dest * (1 - SrcAlpha)
        // White at center (alpha=holeCenterAlpha) removes that fraction of darkness.
        // Transparent at edge leaves darkness untouched.
        lg.setComposite(java.awt.AlphaComposite.DstOut);
        Color holeCenter = new Color(255, 255, 255, holeCenterAlpha);
        Color holeEdge   = new Color(255, 255, 255, 0);
        lg.setPaint(new RadialGradientPaint(center, effectiveRadius, dist,
                     new Color[]{holeCenter, holeEdge}, CycleMethod.NO_CYCLE));
        lg.fillOval(sx - Math.round(effectiveRadius),
                    sy - Math.round(effectiveRadius),
                    Math.round(effectiveRadius * 2),
                    Math.round(effectiveRadius * 2));

        // ------ Pass 2: Tint (SrcOver) ------
        // Draw the light's color into the hole so the scene appears tinted.
        // The tint alpha is scaled by intensity so dimmer lights have subtler tint.
        lg.setComposite(java.awt.AlphaComposite.SrcOver);
        int tintAlpha = Math.max(0, Math.min(255, Math.round(intensity * 200)));
        Color tintCenter = new Color(
            light.color.getRed(),
            light.color.getGreen(),
            light.color.getBlue(),
            tintAlpha
        );
        Color tintEdge = new Color(
            light.color.getRed(),
            light.color.getGreen(),
            light.color.getBlue(),
            0
        );
        lg.setPaint(new RadialGradientPaint(center, effectiveRadius, dist,
                     new Color[]{tintCenter, tintEdge}, CycleMethod.NO_CYCLE));
        lg.fillOval(sx - Math.round(effectiveRadius),
                    sy - Math.round(effectiveRadius),
                    Math.round(effectiveRadius * 2),
                    Math.round(effectiveRadius * 2));
    }
}