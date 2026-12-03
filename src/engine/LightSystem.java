package engine;

import components.LightComponent;
import components.TilemapComponent;
import components.UIColliderComponent;
import engine.collision.ColliderEntry;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.MultipleGradientPaint.CycleMethod;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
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
 * <h3>Prepared lights</h3>
 * <p>
 * Shading a light is the expensive part: a radial gradient for every pixel
 * it covers, clipped by shadow geometry ({@link java.awt.geom.Area}) cut
 * from the walls around it. Doing that for every light on every frame cost
 * most of the frame on the target handheld. Instead, each light is shaded
 * once into an image of its own (its "prepared" light, in world space) and
 * that image is stamped onto the lightmap every frame, which is a plain
 * image copy.
 * </p>
 * <p>
 * A prepared light is rebuilt only when something it depends on changes:
 * its radius, colour or intensity, the camera zoom, and for a light that
 * casts shadows its position and the walls inside its radius. A light that
 * casts no shadows looks the same anywhere, so it can move for free. Scrolling the camera never rebuilds it, and
 * neither does flicker, which changes a light's brightness (see
 * {@link LightComponent#getEffectiveIntensity()}) and is applied as the
 * stamp's opacity.
 * </p>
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

    /** The darkness layer, drawn over the scene once per frame. */
    private static BufferedImage lightmap = null;
    private static int cachedWidth  = 0;
    private static int cachedHeight = 0;

    /**
     * The lightmap is drawn at 1/divisor of the screen's resolution and scaled
     * up. Light is soft, so 2 looks the same as 1 and blends a quarter of
     * the pixels.
     */
    private static int divisor = 2;

    /** How far shadow corners extrude — large enough to always leave a light's radius. */
    private static final float EXTRUDE_WORLD = 10000f;

    /** Gradient stops (always {0.0, 1.0}). */
    private static final float[] DIST = {0.0f, 1.0f};

    /** How strongly a light tints what it lights, relative to how much darkness it removes. */
    private static final float TINT = 200f / 255f;

    /** Each light's prepared image, dropped with the light when its scene is unloaded. */
    private static final Map<LightComponent, PreparedLight> prepared = new WeakHashMap<>();

    private static int lightBuilds = 0;

    private LightSystem() {}

    // ==========================================
    // RESOLUTION
    // ==========================================

    /**
     * Sets how coarse the lightmap is: 1 lights every screen pixel, 2 (the
     * default) lights 2x2 blocks, which costs a quarter as much.
     *
     * @param d 1 or more
     */
    public static void setResolutionDivisor(int d) {
        divisor = Math.max(1, d);
    }

    public static int getResolutionDivisor() {
        return divisor;
    }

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

    /**
     * Drops every prepared light, so each is shaded again the next time it
     * is drawn. Nothing needs this in normal use; changes are noticed.
     */
    public static void forgetPreparedLights() {
        prepared.clear();
    }

    /** How many times a light's shape and shading have been prepared so far. */
    public static int getLightBuilds() {
        return lightBuilds;
    }

    /** How many lights have registered since the last render or clear. */
    public static int getRegisteredLightCount() {
        return lights.size();
    }

    // ==========================================
    // RENDER
    // ==========================================

    /**
     * Draws the darkness, with every registered light cut out of it, over
     * {@code g2}, then forgets the registered lights.
     */
    public static void render(Graphics2D g2, int screenWidth, int screenHeight,
                               Camera camera) {
        if (ambientLevel >= 1.0f || screenWidth <= 0 || screenHeight <= 0) {
            lights.clear();
            return;
        }

        int ambientAlpha = Math.round((1.0f - ambientLevel) * 255);

        // Quick path: no lights
        if (lights.isEmpty() || camera == null) {
            g2.setColor(new Color(0, 0, 0, ambientAlpha));
            g2.fillRect(0, 0, screenWidth, screenHeight);
            lights.clear();
            return;
        }

        // The lightmap is coarser than the screen and lines up with the world
        // (not the screen), so shadows stay put on the walls while the camera scrolls.
        int d = divisor;
        int originX = Math.floorMod(camera.worldToScreenX(0), d) - (d > 1 ? d : 0);
        int originY = Math.floorMod(camera.worldToScreenY(0), d) - (d > 1 ? d : 0);
        int mapW = (screenWidth - originX + d - 1) / d;
        int mapH = (screenHeight - originY + d - 1) / d;
        if (lightmap == null || cachedWidth != mapW || cachedHeight != mapH) {
            lightmap = new BufferedImage(mapW, mapH, BufferedImage.TYPE_INT_ARGB_PRE);
            cachedWidth  = mapW;
            cachedHeight = mapH;
        }

        Graphics2D lg = lightmap.createGraphics();
        try {
            // One pass: replace last frame's lightmap with plain darkness
            lg.setComposite(AlphaComposite.Src);
            lg.setColor(new Color(0, 0, 0, ambientAlpha));
            lg.fillRect(0, 0, mapW, mapH);

            float scale = camera.getZoom() / d;
            for (LightEntry entry : lights) {
                stamp(lg, entry.component, entry.parent, camera, scale, d, originX, originY, mapW, mapH);
            }
        } finally {
            lg.dispose();
        }

        java.awt.RenderingHints.Key interp = java.awt.RenderingHints.KEY_INTERPOLATION;
        Object oldInterp = g2.getRenderingHint(interp);
        g2.setRenderingHint(interp, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g2.drawImage(lightmap, originX, originY, mapW * d, mapH * d, null);
        if (oldInterp != null) g2.setRenderingHint(interp, oldInterp);
        lights.clear();
    }

    /**
     * Cuts one light out of the darkness and tints what it lights.
     *
     * @param scale   lightmap pixels per world pixel
     * @param d       screen pixels per lightmap pixel
     * @param originX screen position of the lightmap's left edge
     * @param originY screen position of the lightmap's top edge
     */
    private static void stamp(Graphics2D lg, LightComponent light, GameObject parent, Camera camera,
                              float scale, int d, int originX, int originY, int mapW, int mapH) {
        float radius = light.getEffectiveRadius();
        float intensity = clamp01(light.intensity);
        if (radius <= 0f || intensity <= 0f) return;

        float lx = parent.getGameObject_XPos();
        float ly = parent.getGameObject_YPos();
        int left = Math.floorDiv(camera.worldToScreenX(lx - radius) - originX, d);
        int top = Math.floorDiv(camera.worldToScreenY(ly - radius) - originY, d);
        int size = stampSize(radius, scale);

        // Skip lights completely off-screen
        if (left + size < 0 || left > mapW || top + size < 0 || top > mapH) return;

        // The game loop refills the colliders every tick on its own thread, under the
        // scene lock; shadows read them, so they are read under the same lock.
        PreparedLight p;
        java.util.concurrent.locks.ReentrantLock sceneLock = EngineContext.getSceneLock();
        sceneLock.lock();
        try {
            p = prepare(light, lx, ly, radius, intensity, scale);
        } finally {
            sceneLock.unlock();
        }

        // Flicker dims the light; it never changes its shape
        float brightness = clamp01(light.getEffectiveIntensity() / intensity);
        if (brightness <= 0f) return;

        // Pass 1: remove darkness (only the stamp's alpha counts for DstOut)
        lg.setComposite(brightness >= 1f ? AlphaComposite.DstOut
            : AlphaComposite.getInstance(AlphaComposite.DST_OUT, brightness));
        lg.drawImage(p.image, left, top, null);
        // Pass 2: tint in the light's colour
        lg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, brightness * TINT));
        lg.drawImage(p.image, left, top, null);
    }

    private static int stampSize(float radius, float zoom) {
        return Math.max(2, (int) Math.ceil(radius * zoom * 2f));
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    // ==========================================
    // PREPARED LIGHTS
    // ==========================================

    /** One light shaded into an image, with what it was shaded from. */
    private static final class PreparedLight {
        final float x, y, radius, intensity, zoom;
        final int rgb;
        final boolean shadows;
        final long occluders;
        final BufferedImage image;

        PreparedLight(float x, float y, float radius, float intensity, float zoom, int rgb,
                      boolean shadows, long occluders, BufferedImage image) {
            this.x = x;
            this.y = y;
            this.radius = radius;
            this.intensity = intensity;
            this.zoom = zoom;
            this.rgb = rgb;
            this.shadows = shadows;
            this.occluders = occluders;
            this.image = image;
        }

        boolean matches(float x, float y, float radius, float intensity, float zoom, int rgb,
                        boolean shadows, long occluders) {
            // Without shadows a light looks the same wherever it is, so moving it costs nothing
            boolean samePlace = !shadows || (this.x == x && this.y == y);
            return samePlace && this.radius == radius && this.intensity == intensity
                && this.zoom == zoom && this.rgb == rgb && this.shadows == shadows
                && this.occluders == occluders;
        }
    }

    /** Returns the light's prepared image, shading it again only if something it depends on changed. */
    private static PreparedLight prepare(LightComponent light, float lx, float ly, float radius,
                                         float intensity, float zoom) {
        boolean shadows = light.castShadows && collisionSystem != null;
        long occluders = shadows ? occluderSignature(lx, ly, radius) : 0L;
        int rgb = light.color != null ? light.color.getRGB() : 0xFFFFFFFF;

        PreparedLight p = prepared.get(light);
        if (p != null && p.matches(lx, ly, radius, intensity, zoom, rgb, shadows, occluders)) {
            return p;
        }
        p = new PreparedLight(lx, ly, radius, intensity, zoom, rgb, shadows, occluders,
            shade(lx, ly, radius, intensity, zoom, rgb, shadows));
        prepared.put(light, p);
        lightBuilds++;
        return p;
    }

    /**
     * Shades a light into a new image {@code 2 * radius * zoom} pixels square,
     * centred on the light: a radial gradient in the light's colour whose
     * alpha is how much darkness it removes, with shadows cut out.
     */
    private static BufferedImage shade(float lx, float ly, float radius, float intensity,
                                       float zoom, int rgb, boolean shadows) {
        int size = stampSize(radius, zoom);
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = img.createGraphics();
        try {
            float c = size / 2f;
            Ellipse2D.Float circle = new Ellipse2D.Float(0, 0, size, size);
            if (shadows) {
                // World -> image: the image's top-left is the world point (lx - r, ly - r)
                List<Path2D.Float> polys = buildShadowPolygons(lx, ly, radius, zoom,
                    lx - radius, ly - radius);
                if (polys.isEmpty()) {
                    g.setClip(circle);
                } else {
                    Area lit = new Area(circle);
                    for (Path2D.Float poly : polys) lit.subtract(new Area(poly));
                    g.setClip(lit);
                }
            } else {
                g.setClip(circle);
            }
            Color full = new Color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, Math.round(intensity * 255));
            Color none = new Color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, 0);
            g.setPaint(new RadialGradientPaint(new Point2D.Float(c, c), radius * zoom, DIST,
                new Color[]{full, none}, CycleMethod.NO_CYCLE));
            g.fillRect(0, 0, size, size);
        } finally {
            g.dispose();
        }
        return img;
    }

    /**
     * A number that changes whenever a wall that can shade this light
     * changes: the solid colliders inside its radius and the tilemap's
     * collision grid. The same walls in any order give the same number.
     */
    private static long occluderSignature(float lx, float ly, float radius) {
        long sum = 0L;
        int count = 0;
        for (ColliderEntry collider : collisionSystem.getEntriesInRadius(lx, ly, radius)) {
            if (!castsShadow(collider)) continue;
            long h = Float.floatToIntBits(collider.box.x);
            h = h * 31 + Float.floatToIntBits(collider.box.y);
            h = h * 31 + Float.floatToIntBits(collider.box.width);
            h = h * 31 + Float.floatToIntBits(collider.box.height);
            sum += mix(h);
            count++;
        }
        long sig = mix(sum + count);
        TilemapComponent tilemap = collisionSystem.getTilemap();
        if (tilemap != null) {
            sig = mix(sig ^ System.identityHashCode(tilemap.getCollisionGrid()));
            sig = mix(sig ^ ((long) tilemap.getTileWidth() << 32 | tilemap.getTileHeight()));
        }
        return sig;
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }

    private static boolean castsShadow(ColliderEntry collider) {
        if (collider.isTrigger) return false;
        // Colliders can opt out of shadow casting
        UIColliderComponent uic = collider.obj.GetComponent(UIColliderComponent.class);
        return uic == null || uic.shouldApplyForShadows;
    }

    // ==========================================
    // SHADOW POLYGON BUILDING
    // ==========================================

    /**
     * Builds the shadow polygons cast by entity colliders and the tilemap
     * within the light's radius, in the coordinates of an image whose
     * top-left is the world point {@code (originX, originY)}, scaled by
     * {@code zoom}.
     */
    private static List<Path2D.Float> buildShadowPolygons(float lx, float ly,
                                                           float radius, float zoom,
                                                           float originX, float originY) {
        List<Path2D.Float> polys = new ArrayList<>();
        if (collisionSystem == null) return polys;

        // -- Entity collider shadows --
        for (ColliderEntry collider : collisionSystem.getEntriesInRadius(lx, ly, radius)) {
            if (!castsShadow(collider)) continue;
            buildShadowForAABB(
                collider.box.x, collider.box.y,
                collider.box.width, collider.box.height,
                lx, ly, zoom, originX, originY, polys);
        }

        // -- Tilemap shadows (merged into maximal rectangles) --
        TilemapComponent tilemap = collisionSystem.getTilemap();
        if (tilemap == null) return polys;
        int tw = tilemap.getTileWidth();
        int th = tilemap.getTileHeight();
        int mapW = tilemap.getMapWidth();
        int mapH = tilemap.getMapHeight();
        if (tw <= 0 || th <= 0 || mapW <= 0 || mapH <= 0) return polys;
        boolean[][] collision = tilemap.getCollisionGrid();
        if (collision == null) return polys;

        int minCol = Math.max(0, (int) Math.floor((lx - radius) / tw));
        int maxCol = Math.min(mapW - 1, (int) Math.floor((lx + radius - 1) / tw));
        int minRow = Math.max(0, (int) Math.floor((ly - radius) / th));
        int maxRow = Math.min(mapH - 1, (int) Math.floor((ly + radius - 1) / th));
        if (maxCol < minCol || maxRow < minRow) return polys;

        // Tracks tiles already covered by a merged rectangle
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
                        int runEnd = col - 1;
                        buildShadowForAABB(runStart * tw, row * th,
                            (runEnd - runStart + 1) * tw, th,
                            lx, ly, zoom, originX, originY, polys);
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

                    buildShadowForAABB(runStart * tw, row * th,
                        (runEnd - runStart + 1) * tw,
                        (extBottom - row + 1) * th,
                        lx, ly, zoom, originX, originY, polys);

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
     * vertically, and diagonally aligned — without any angular-gap
     * ambiguity.
     * </p>
     */
    private static void buildShadowForAABB(float bx, float by,
                                            float bw, float bh,
                                            float lx, float ly,
                                            float zoom, float originX, float originY,
                                            List<Path2D.Float> outPolys) {
        // Skip if light is inside the AABB
        if (lx >= bx && lx <= bx + bw && ly >= by && ly <= by + bh) return;

        float lightSx = (lx - originX) * zoom;
        float lightSy = (ly - originY) * zoom;
        float extrude = EXTRUDE_WORLD * zoom;

        // Edges of the AABB: (ex1, ey1) → (ex2, ey2) with outward normal (nx, ny)
        // The 4 edges are defined in clockwise order:
        //   Top, Right, Bottom, Left
        buildShadowForEdge(bx, by, bx + bw, by, 0f, -1f,
            lx, ly, lightSx, lightSy, extrude, zoom, originX, originY, outPolys);
        buildShadowForEdge(bx + bw, by, bx + bw, by + bh, 1f, 0f,
            lx, ly, lightSx, lightSy, extrude, zoom, originX, originY, outPolys);
        buildShadowForEdge(bx + bw, by + bh, bx, by + bh, 0f, 1f,
            lx, ly, lightSx, lightSy, extrude, zoom, originX, originY, outPolys);
        buildShadowForEdge(bx, by + bh, bx, by, -1f, 0f,
            lx, ly, lightSx, lightSy, extrude, zoom, originX, originY, outPolys);
    }

    /**
     * Builds a shadow quadrilateral for a single AABB edge in world space.
     * The edge runs from {@code (ex1, ey1)} to {@code (ex2, ey2)} and has
     * outward normal {@code (nx, ny)}. If the edge is back-facing relative
     * to the light, a quad is created from the edge's image-space corners
     * extruded away from the light.
     */
    private static void buildShadowForEdge(float ex1, float ey1,
                                            float ex2, float ey2,
                                            float nx, float ny,
                                            float lx, float ly,
                                            float lightSx, float lightSy,
                                            float extrude, float zoom,
                                            float originX, float originY,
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

        // Convert edge endpoints to image space
        float sx1 = (ex1 - originX) * zoom;
        float sy1 = (ey1 - originY) * zoom;
        float sx2 = (ex2 - originX) * zoom;
        float sy2 = (ey2 - originY) * zoom;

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
