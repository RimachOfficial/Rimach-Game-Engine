package engine;

import components.LightComponent;
import components.TilemapComponent;
import components.UIColliderComponent;
import engine.collision.ColliderEntry;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.MultipleGradientPaint.CycleMethod;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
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
 * GC stutter from frequent allocations. A second cached {@code lightScratch}
 * buffer is used for shadow-capable lights so that shadow polygons cut
 * transparent holes through the light gradient via DstOut compositing,
 * avoiding ugly overlapping-darkness artefacts.
 * </p>
 *
 * <h3>How Light Rendering Works</h3>
 * <ol>
 *   <li>Clear the lightmap to fully transparent.</li>
 *   <li>Fill with black at {@code (1.0 - ambientLevel)} alpha (SrcOver) — the darkness overlay.</li>
 *   <li>For each light that does <b>not</b> cast shadows: punch a transparent
 *       hole (DstOut white gradient) then tint (SrcOver colored gradient).</li>
 *   <li>For each light that <b>does</b> cast shadows: draw the combined
 *       hole+tint gradient into a scratch buffer, erase shadow areas with
 *       DstOut, then stamp the scratch onto the lightmap — first with DstOut
 *       to open the hole, then with SrcOver to apply the tint. Because shadows
 *       erase the scratch rather than adding black, overlapping shadows never
 *       accumulate.</li>
 * </ol>
 */
public final class LightSystem {

    // ==========================================
    // AMBIENT LEVEL
    // ==========================================

    private static float ambientLevel = 1.0f;

    // ==========================================
    // COLLISION SYSTEM (for shadow extrusion)
    // ==========================================

    private static CollisionSystem collisionSystem = null;

    public static void setCollisionSystem(CollisionSystem cs) {
        collisionSystem = cs;
    }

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
    // CACHED BUFFERS
    // ==========================================

    private static BufferedImage lightmap = null;
    private static BufferedImage lightScratch = null;
    private static int cachedWidth  = 0;
    private static int cachedHeight = 0;

    /** How far shadow corners extrude — large enough to always shoot off-screen. */
    private static final float EXTRUDE_WORLD = 10000f;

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
        if (ambientLevel >= 1.0f || screenWidth <= 0 || screenHeight <= 0) {
            lights.clear();
            return;
        }

        int ambientAlpha = Math.round((1.0f - ambientLevel) * 255);

        // Quick path: no lights
        if (lights.isEmpty()) {
            g2.setColor(new Color(0, 0, 0, ambientAlpha));
            g2.fillRect(0, 0, screenWidth, screenHeight);
            lights.clear();
            return;
        }

        // Resize buffers only when dimensions change
        if (lightmap == null || cachedWidth != screenWidth || cachedHeight != screenHeight) {
            lightmap = new BufferedImage(screenWidth, screenHeight, BufferedImage.TYPE_INT_ARGB);
            lightScratch = new BufferedImage(screenWidth, screenHeight, BufferedImage.TYPE_INT_ARGB);
            cachedWidth  = screenWidth;
            cachedHeight = screenHeight;
        }

        // -- Render into the lightmap --
        Graphics2D lg = lightmap.createGraphics();
        try {
            lg.setComposite(java.awt.AlphaComposite.Clear);
            lg.fillRect(0, 0, screenWidth, screenHeight);
            lg.setComposite(java.awt.AlphaComposite.SrcOver);

            // Draw dark overlay
            lg.setColor(new Color(0, 0, 0, ambientAlpha));
            lg.fillRect(0, 0, screenWidth, screenHeight);

            if (camera == null) {
                lights.clear();
                return;
            }

            // For each light: decide path based on shadow capability
            for (LightEntry entry : lights) {
                LightComponent light = entry.component;
                GameObject parent = entry.parent;

                float worldX = parent.getGameObject_XPos();
                float worldY = parent.getGameObject_YPos();
                float effectiveRadius = light.getEffectiveRadius() * camera.getZoom();
                if (effectiveRadius <= 0f) continue;

                if (light.castShadows && collisionSystem != null) {
                    renderLightWithShadows(lg, entry, camera, effectiveRadius,
                        ambientAlpha, screenWidth, screenHeight);
                } else {
                    renderLightHoleAndTint(lg, entry, camera, effectiveRadius);
                }
            }
        } finally {
            lg.dispose();
        }

        g2.drawImage(lightmap, 0, 0, null);
        lights.clear();
    }

    // ==========================================
    // LIGHT WITHOUT SHADOWS (current two-pass)
    // ==========================================

    /**
     * Two-pass per-light rendering for lights that do not cast shadows:
     * <ol>
     *   <li><b>DstOut</b> with a white-to-transparent gradient to remove darkness.</li>
     *   <li><b>SrcOver</b> with a colored gradient to tint the revealed area.</li>
     * </ol>
     */
    private static void renderLightHoleAndTint(Graphics2D lg, LightEntry entry,
                                                Camera camera, float effectiveRadius) {
        LightComponent light = entry.component;
        GameObject parent = entry.parent;

        float worldX = parent.getGameObject_XPos();
        float worldY = parent.getGameObject_YPos();

        int sx = camera.worldToScreenX(worldX);
        int sy = camera.worldToScreenY(worldY);

        float intensity = Math.max(0f, Math.min(1f, light.intensity));

        Point2D center = new Point2D.Float(sx, sy);
        float[] dist = {0.0f, 1.0f};

        // Pass 1: Punch hole (DstOut)
        int holeCenterAlpha = Math.max(0, Math.min(255, Math.round(intensity * 255)));
        lg.setComposite(java.awt.AlphaComposite.DstOut);
        lg.setPaint(new RadialGradientPaint(center, effectiveRadius, dist,
            new Color[]{new Color(255, 255, 255, holeCenterAlpha), new Color(255, 255, 255, 0)},
            CycleMethod.NO_CYCLE));
        lg.fillOval(sx - Math.round(effectiveRadius),
                    sy - Math.round(effectiveRadius),
                    Math.round(effectiveRadius * 2),
                    Math.round(effectiveRadius * 2));

        // Pass 2: Tint (SrcOver)
        int tintAlpha = Math.max(0, Math.min(255, Math.round(intensity * 200)));
        lg.setComposite(java.awt.AlphaComposite.SrcOver);
        lg.setPaint(new RadialGradientPaint(center, effectiveRadius, dist,
            new Color[]{new Color(light.color.getRed(), light.color.getGreen(), light.color.getBlue(), tintAlpha),
                        new Color(light.color.getRed(), light.color.getGreen(), light.color.getBlue(), 0)},
            CycleMethod.NO_CYCLE));
        lg.fillOval(sx - Math.round(effectiveRadius),
                    sy - Math.round(effectiveRadius),
                    Math.round(effectiveRadius * 2),
                    Math.round(effectiveRadius * 2));
    }

    // ==========================================
    // LIGHT WITH SHADOWS (scratch-buffer approach)
    // ==========================================

    /**
     * Renders a light with dynamic shadows using the scratch buffer.
     * <p>
     * Steps per light:
     * <ol>
     *   <li>Build shadow polygon list (entity colliders + tilemap).</li>
     *   <li>Clear scratch → draw white hole gradient → draw shadows (DstOut) → DstOut-stamp to lightmap.</li>
     *   <li>Clear scratch → draw colored tint gradient → draw shadows (DstOut) → SrcOver-stamp to lightmap.</li>
     * </ol>
     * Because shadows erase the scratch (DstOut) rather than adding black to the
     * lightmap, overlapping shadows never accumulate alpha.
     * </p>
     */
    private static void renderLightWithShadows(Graphics2D lg, LightEntry entry,
                                                Camera camera, float effectiveRadius,
                                                int ambientAlpha,
                                                int screenWidth, int screenHeight) {
        LightComponent light = entry.component;
        GameObject lightParent = entry.parent;

        float lx = lightParent.getGameObject_XPos();
        float ly = lightParent.getGameObject_YPos();
        float radius = light.getEffectiveRadius();
        float zoom = camera.getZoom();

        int sx = camera.worldToScreenX(lx);
        int sy = camera.worldToScreenY(ly);
        float intensity = Math.max(0f, Math.min(1f, light.intensity));
        Point2D center = new Point2D.Float(sx, sy);
        float[] dist = {0.0f, 1.0f};

        // ---- Pre-compute shadow polygons ----
        List<Path2D.Float> shadowPolys = buildShadowPolygons(
            lx, ly, radius, zoom, camera);
        boolean hasShadows = !shadowPolys.isEmpty();

        // ---- Pass A: Hole punch on lightmap via scratch ----
        Graphics2D sg = lightScratch.createGraphics();
        try {
            sg.setComposite(java.awt.AlphaComposite.Clear);
            sg.fillRect(0, 0, screenWidth, screenHeight);
            sg.setComposite(java.awt.AlphaComposite.SrcOver);

            // Draw white hole gradient
            int holeCenterAlpha = Math.max(0, Math.min(255, Math.round(intensity * 255)));
            sg.setPaint(new RadialGradientPaint(center, effectiveRadius, dist,
                new Color[]{new Color(255, 255, 255, holeCenterAlpha), new Color(255, 255, 255, 0)},
                CycleMethod.NO_CYCLE));
            sg.fillOval(sx - Math.round(effectiveRadius),
                        sy - Math.round(effectiveRadius),
                        Math.round(effectiveRadius * 2),
                        Math.round(effectiveRadius * 2));

            // Erase shadow areas from scratch with DstOut — uses opaque black filler
            if (hasShadows) {
                sg.setComposite(java.awt.AlphaComposite.DstOut);
                sg.setColor(Color.BLACK);
                for (Path2D.Float poly : shadowPolys) {
                    sg.fill(poly);
                }
            }
        } finally {
            sg.dispose();
        }

        // Stamp scratch onto lightmap with DstOut — punches hole where scratch has alpha
        lg.setComposite(java.awt.AlphaComposite.DstOut);
        lg.drawImage(lightScratch, 0, 0, null);

        // ---- Pass B: Tint on lightmap via scratch ----
        sg = lightScratch.createGraphics();
        try {
            sg.setComposite(java.awt.AlphaComposite.Clear);
            sg.fillRect(0, 0, screenWidth, screenHeight);
            sg.setComposite(java.awt.AlphaComposite.SrcOver);

            // Draw colored tint gradient
            int tintAlpha = Math.max(0, Math.min(255, Math.round(intensity * 200)));
            sg.setPaint(new RadialGradientPaint(center, effectiveRadius, dist,
                new Color[]{new Color(light.color.getRed(), light.color.getGreen(), light.color.getBlue(), tintAlpha),
                            new Color(light.color.getRed(), light.color.getGreen(), light.color.getBlue(), 0)},
                CycleMethod.NO_CYCLE));
            sg.fillOval(sx - Math.round(effectiveRadius),
                        sy - Math.round(effectiveRadius),
                        Math.round(effectiveRadius * 2),
                        Math.round(effectiveRadius * 2));

            // Erase shadow areas from scratch with DstOut
            if (hasShadows) {
                sg.setComposite(java.awt.AlphaComposite.DstOut);
                sg.setColor(Color.BLACK);
                for (Path2D.Float poly : shadowPolys) {
                    sg.fill(poly);
                }
            }
        } finally {
            sg.dispose();
        }

        // Stamp scratch onto lightmap with SrcOver — applies tint only where scratch has alpha
        lg.setComposite(java.awt.AlphaComposite.SrcOver);
        lg.drawImage(lightScratch, 0, 0, null);
    }

    // ==========================================
    // SHADOW POLYGON BUILDING
    // ==========================================

    /**
     * Builds a list of shadow polygons from entity colliders and tilemap
     * within the light's radius. Each polygon is in screen-space coordinates
     * and ready to be used as a DstOut mask.
     */
    private static List<Path2D.Float> buildShadowPolygons(float lx, float ly,
                                                           float radius, float zoom,
                                                           Camera camera) {
        List<Path2D.Float> polys = new ArrayList<>();

        // -- Entity collider shadows --
        if (collisionSystem != null) {
            List<ColliderEntry> colliders = collisionSystem.getEntriesInRadius(lx, ly, radius);
            for (ColliderEntry collider : colliders) {
                if (collider.isTrigger) continue;
                // Skip colliders that opt out of shadow casting
                UIColliderComponent uic = collider.obj.GetComponent(UIColliderComponent.class);
                if (uic != null && !uic.shouldApplyForShadows) continue;
                Path2D.Float p = buildShadowForAABB(
                    collider.box.x, collider.box.y,
                    collider.box.width, collider.box.height,
                    lx, ly, zoom, camera);
                if (p != null) polys.add(p);
            }

            // -- Tilemap shadows --
            TilemapComponent tilemap = collisionSystem.getTilemap();
            if (tilemap != null) {
                int tw = tilemap.getTileWidth();
                int th = tilemap.getTileHeight();
                int mapW = tilemap.getMapWidth();
                int mapH = tilemap.getMapHeight();
                if (tw > 0 && th > 0 && mapW > 0 && mapH > 0) {
                    boolean[][] collision = tilemap.getCollisionGrid();
                    if (collision != null) {
                        int minCol = Math.max(0, (int) Math.floor((lx - radius) / tw));
                        int maxCol = Math.min(mapW - 1, (int) Math.floor((lx + radius - 1) / tw));
                        int minRow = Math.max(0, (int) Math.floor((ly - radius) / th));
                        int maxRow = Math.min(mapH - 1, (int) Math.floor((ly + radius - 1) / th));
                        for (int row = minRow; row <= maxRow; row++) {
                            int runStart = -1;
                            for (int col = minCol; col <= maxCol + 1; col++) {
                                boolean blocked = (col <= maxCol && col < collision.length
                                    && row < collision[col].length && collision[col][row]);
                                if (blocked && runStart == -1) {
                                    runStart = col;
                                } else if (!blocked && runStart != -1) {
                                    int runEnd = col - 1;
                                    float bx = runStart * tw;
                                    float by = row * th;
                                    float bw = (runEnd - runStart + 1) * tw;
                                    float bh = th;
                                    Path2D.Float p = buildShadowForAABB(bx, by, bw, bh,
                                        lx, ly, zoom, camera);
                                    if (p != null) polys.add(p);
                                    runStart = -1;
                                }
                            }
                        }
                    }
                }
            }
        }

        return polys;
    }

    // ==========================================
    // SINGLE AABB SHADOW POLYGON
    // ==========================================

    /**
     * Builds a single shadow polygon for an AABB at world position (bx, by)
     * with size (bw, bh). Returns null if the light center is inside the AABB.
     */
    private static Path2D.Float buildShadowForAABB(float bx, float by,
                                                     float bw, float bh,
                                                     float lx, float ly,
                                                     float zoom, Camera camera) {
        // Skip if light is inside the AABB
        if (lx >= bx && lx <= bx + bw && ly >= by && ly <= by + bh) return null;

        float lightSx = camera.worldToScreenX(lx);
        float lightSy = camera.worldToScreenY(ly);

        // Four corners in world → screen space, with angle sorted
        float[][] corners = new float[4][3];
        float[][] worldCorners = {
            {bx, by}, {bx + bw, by}, {bx + bw, by + bh}, {bx, by + bh}
        };
        for (int i = 0; i < 4; i++) {
            corners[i][0] = camera.worldToScreenX(worldCorners[i][0]);
            corners[i][1] = camera.worldToScreenY(worldCorners[i][1]);
            corners[i][2] = (float) Math.atan2(corners[i][1] - lightSy, corners[i][0] - lightSx);
        }

        Arrays.sort(corners, Comparator.comparingDouble(c -> c[2]));

        // Find largest angular gap → silhouette edge
        int silIdx = 0;
        float maxGap = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) % 4;
            float gap = corners[next][2] - corners[i][2];
            if (next == 0) gap += 2.0 * Math.PI;
            if (gap > maxGap) { maxGap = gap; silIdx = i; }
        }

        int sil1 = silIdx;
        int sil2 = (silIdx + 1) % 4;

        float sx1 = corners[sil1][0], sy1 = corners[sil1][1];
        float sx2 = corners[sil2][0], sy2 = corners[sil2][1];

        float extrude = EXTRUDE_WORLD * zoom;

        // Extrude sil1 away from light
        float dx1 = sx1 - lightSx, dy1 = sy1 - lightSy;
        float len1 = (float) Math.sqrt(dx1 * dx1 + dy1 * dy1);
        if (len1 > 0.001f) { float s = (extrude + len1) / len1; dx1 *= s; dy1 *= s; }
        else { dx1 = extrude; dy1 = 0; }

        // Extrude sil2 away from light
        float dx2 = sx2 - lightSx, dy2 = sy2 - lightSy;
        float len2 = (float) Math.sqrt(dx2 * dx2 + dy2 * dy2);
        if (len2 > 0.001f) { float s = (extrude + len2) / len2; dx2 *= s; dy2 *= s; }
        else { dx2 = extrude; dy2 = 0; }

        Path2D.Float poly = new Path2D.Float();
        poly.moveTo(sx1, sy1);
        poly.lineTo(sx2, sy2);
        poly.lineTo(lightSx + dx2, lightSy + dy2);
        poly.lineTo(lightSx + dx1, lightSy + dy1);
        poly.closePath();
        return poly;
    }
}