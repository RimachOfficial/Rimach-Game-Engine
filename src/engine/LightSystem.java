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
                buildShadowForAABB(
                    collider.box.x, collider.box.y,
                    collider.box.width, collider.box.height,
                    lx, ly, zoom, camera, polys);
            }

            // -- Tilemap shadows (merged into maximal rectangles) --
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

                        // Temporary grid to track consumed tiles
                        boolean[][] consumed = new boolean[maxCol - minCol + 1][maxRow - minRow + 1];

                        for (int row = minRow; row <= maxRow; row++) {
                            int runStart = -1;
                            for (int col = minCol; col <= maxCol + 1; col++) {
                                boolean blocked = (col <= maxCol && col < collision.length
                                    && row < collision[col].length && collision[col][row]);
                                int localCol = col - minCol;
                                int localRow = row - minRow;

                                // Skip already consumed tiles
                                if (blocked && col <= maxCol && consumed[localCol][localRow]) {
                                    if (runStart != -1) {
                                        // Close the run — same logic as hitting a non-blocked tile
                                        int runEnd = col - 1;
                                        float bx = runStart * tw;
                                        float by = row * th;
                                        float bw = (runEnd - runStart + 1) * tw;
                                        float bh = th;
                                        buildShadowForAABB(bx, by, bw, bh,
                                            lx, ly, zoom, camera, polys);
                                        runStart = -1;
                                    }
                                    continue;
                                }

                                if (blocked && runStart == -1) {
                                    runStart = col;
                                } else if (!blocked && runStart != -1) {
                                    int runEnd = col - 1;

                                    // Extend the run downward through consecutive solid rows
                                    int extBottom = row;
                                    extendDown:
                                    for (int er = row + 1; er <= maxRow; er++) {
                                        for (int ec = runStart; ec <= runEnd; ec++) {
                                            int lc = ec - minCol;
                                            int lr = er - minRow;
                                            if (ec >= collision.length || er >= collision[ec].length
                                                || !collision[ec][er] || consumed[lc][lr]) {
                                                break extendDown;
                                            }
                                        }
                                        extBottom = er;
                                    }

                                    float bx = runStart * tw;
                                    float by = row * th;
                                    float bw = (runEnd - runStart + 1) * tw;
                                    float bh = (extBottom - row + 1) * th;
                                    buildShadowForAABB(bx, by, bw, bh,
                                        lx, ly, zoom, camera, polys);

                                    // Mark all tiles in the merged rectangle as consumed
                                    for (int cr = row; cr <= extBottom; cr++) {
                                        for (int cc = runStart; cc <= runEnd; cc++) {
                                            consumed[cc - minCol][cr - minRow] = true;
                                        }
                                    }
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
    // SINGLE AABB SHADOW POLYGONS
    // ==========================================

    /**
     * Builds shadow polygons for an AABB at world position (bx, by)
     * with size (bw, bh). Adds quadrilaterals to {@code outPolys}
     * for each edge of the AABB that faces away from the light source.
     * <p>
     * Uses the edge outward normal to determine if the edge is back-facing
     * relative to the light: if the dot product of (light→edgeMidpoint)
     * with the outward normal is negative, the edge casts a shadow.
     * This correctly handles all light positions — horizontally,
     * vertically, and diagonally aligned — without the angular-gap
     * ambiguity that could select non-adjacent corners.
     * </p>
     */
    private static void buildShadowForAABB(float bx, float by,
                                            float bw, float bh,
                                            float lx, float ly,
                                            float zoom, Camera camera,
                                            List<Path2D.Float> outPolys) {
        // Skip if light is inside the AABB
        if (lx >= bx && lx <= bx + bw && ly >= by && ly <= by + bh) return;

        float lightSx = camera.worldToScreenX(lx);
        float lightSy = camera.worldToScreenY(ly);
        float extrude = EXTRUDE_WORLD * zoom;

        // Edges of the AABB: (ex1, ey1) → (ex2, ey2) with outward normal (nx, ny)
        // The 4 edges are defined in clockwise order:
        //   Top, Right, Bottom, Left
        buildShadowForEdge(bx, by, bx + bw, by, 0f, -1f,
            lx, ly, lightSx, lightSy, extrude, camera, outPolys);
        buildShadowForEdge(bx + bw, by, bx + bw, by + bh, 1f, 0f,
            lx, ly, lightSx, lightSy, extrude, camera, outPolys);
        buildShadowForEdge(bx + bw, by + bh, bx, by + bh, 0f, 1f,
            lx, ly, lightSx, lightSy, extrude, camera, outPolys);
        buildShadowForEdge(bx, by + bh, bx, by, -1f, 0f,
            lx, ly, lightSx, lightSy, extrude, camera, outPolys);
    }

    /**
     * Builds a shadow quadrilateral for a single AABB edge in world space.
     * The edge runs from {@code (ex1, ey1)} to {@code (ex2, ey2)} and has
     * outward normal {@code (nx, ny)}. If the edge is back-facing relative
     * to the light, a quad is created from the edge's screen-space corners
     * extruded away from the light.
     */
    private static void buildShadowForEdge(float ex1, float ey1,
                                            float ex2, float ey2,
                                            float nx, float ny,
                                            float lx, float ly,
                                            float lightSx, float lightSy,
                                            float extrude, Camera camera,
                                            List<Path2D.Float> outPolys) {
        // Edge midpoint in world space
        float mx = (ex1 + ex2) * 0.5f;
        float my = (ey1 + ey2) * 0.5f;

        // Direction from edge midpoint to light
        float dx = lx - mx;
        float dy = ly - my;

        // Dot product with outward normal:
        //   >= 0 → light is on the outside → front-facing, no shadow
        //    < 0 → light is on the inside   → back-facing, cast shadow
        if (dx * nx + dy * ny >= 0f) return;

        // Convert edge endpoints to screen space
        float sx1 = camera.worldToScreenX(ex1);
        float sy1 = camera.worldToScreenY(ey1);
        float sx2 = camera.worldToScreenX(ex2);
        float sy2 = camera.worldToScreenY(ey2);

        // Extrude first corner away from light
        float ex1d = sx1 - lightSx;
        float ey1d = sy1 - lightSy;
        float len1 = (float) Math.sqrt(ex1d * ex1d + ey1d * ey1d);
        if (len1 > 0.001f) { float s = (extrude + len1) / len1; ex1d *= s; ey1d *= s; }
        else { ex1d = extrude; ey1d = 0f; }

        // Extrude second corner away from light
        float ex2d = sx2 - lightSx;
        float ey2d = sy2 - lightSy;
        float len2 = (float) Math.sqrt(ex2d * ex2d + ey2d * ey2d);
        if (len2 > 0.001f) { float s = (extrude + len2) / len2; ex2d *= s; ey2d *= s; }
        else { ex2d = extrude; ey2d = 0f; }

        Path2D.Float poly = new Path2D.Float();
        poly.moveTo(sx1, sy1);
        poly.lineTo(sx2, sy2);
        poly.lineTo(lightSx + ex2d, lightSy + ey2d);
        poly.lineTo(lightSx + ex1d, lightSy + ey1d);
        poly.closePath();
        outPolys.add(poly);
    }
}