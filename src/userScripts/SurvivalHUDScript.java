package userScripts;

import engine.GameObject;
import engine.InspectorOptions;
import engine.InspectorRange;
import engine.Scene;
import engine.ScriptObject;
import engine.ScreenSpaceRenderer;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Client-local survival HUD (drawn in screen space — always visible).
 * <p>
 * Attach to a dedicated HUD GameObject ({@code syncOverrides:
 * "userScripts.SurvivalHUDScript": false} so it is stripped from the server).
 * Reads the synced fields of {@link NightManager}, {@link StoryManager},
 * {@link ExtractionManager}, {@link RespawnManager}, and {@link NukeManager}
 * (when present) to render the game's live state: phase + countdown, night
 * number, base fuel/ammo, current objective, spirit count / altar cost,
 * extraction progress, and launch-code progress / final-wave timer.
 * </p>
 *
 * <p>
 * The HUD uses the exact same rendering system as {@link engine.DebugOverlay}:
 * {@link #renderScreenSpace} is invoked by the render loop <em>after</em> the
 * letterboxed game buffer has been blitted, directly on the final panel
 * {@link java.awt.Graphics2D} in panel-pixel space. This keeps the text crisp
 * at every window resolution — the buffer's nearest-neighbor upscale never
 * touches it. The HUD positions itself against the letterboxed camera-view
 * rect passed in and is always clamped fully inside those view bounds.
 * </p>
 *
 * <p>
 * Sizes are in design pixels ({@code EngineSettings.designHeight}) and scale
 * with the game view, so the HUD keeps the same size next to the rest of the
 * game at every window size; {@link #hudScale} (1.0 = default) multiplies
 * that. The text stays sharp because it is drawn after the upscale. The anchor is
 * configurable in the inspector ({@link #anchor}: TOP_LEFT / TOP_RIGHT /
 * BOTTOM_LEFT / BOTTOM_RIGHT / CENTER), with margins {@link #hudX} /
 * {@link #hudY} from the anchored edges.
 * </p>
 *
 * <p>
 * <b>Classloader note:</b> Every script lookup and every field read in this
 * class is done <em>by name / by reflection</em> — never
 * {@code GetComponent(X.class)} and never a cast to a compiled-in script type.
 * When a scene is deserialized, {@link engine.ScriptObjectAdapter} loads
 * {@code userScripts.*} classes with its own child-first
 * {@code ScriptClassLoader} from {@code bin/} (hot-reload output), which
 * creates a <em>second class identity</em> for {@code SurvivalHUDScript},
 * {@code NightManager}, etc. than the one the app classpath uses when this
 * static render entry point is invoked from {@code GamePanel} /
 * {@code StandalonePlayer}. In that scenario {@code GetComponent(X.class)}
 * silently returns {@code null} (isInstance fails across class loaders) and a
 * cast like {@code (SurvivalHUDScript) script} throws
 * {@code ClassCastException} — so the HUD would never draw in the editor,
 * in networked clients, or in any process where {@code bin/} exists next to
 * the scene. Matching by {@code getName()} and reading fields with
 * {@link java.lang.reflect.Field} is immune to this, so the HUD is reliably
 * visible in every mode.
 * </p>
 */
public class SurvivalHUDScript implements ScriptObject, ScreenSpaceRenderer {

    // ==========================================
    // INSPECTOR FIELDS
    // ==========================================

    /** Panel margin from the anchored horizontal edge. */
    public int hudX = 12;

    /** Panel margin from the anchored vertical edge. */
    public int hudY = 12;

    /**
     * Anchor point for the HUD panel: TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT,
     * BOTTOM_RIGHT, or CENTER. {@link #hudX} / {@link #hudY} are the margins
     * from the anchored edges (ignored for CENTER).
     */
    @InspectorOptions({"TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT", "CENTER"})
    public String anchor = "TOP_RIGHT";

    /** Base font size. */
    public int fontSize = 14;

    /** Highlight color for warnings (night, sunset, low fuel). */
    public String warnHex = "#FF8800";

    /** Danger color (night, breach, nuke). */
    public String dangerHex = "#FF3030";

    /** Good color (day, extraction ready). */
    public String goodHex = "#50FF78";

    /**
     * Manual HUD size multiplier (1.0 = default). Raise to make the HUD
     * larger, lower to shrink it. Applied on top of the scaling that keeps
     * the HUD the same size relative to the game view.
     */
    @InspectorRange(min = 0f, max = 3f, step = 0.01f)
    public float hudScale = 1.0f;

    // ==========================================
    // SCRIPT LIFECYCLE
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        // No per-frame logic — HUD is purely render-driven.
    }

    /**
     * No-op. The HUD no longer draws inside the fixed-resolution game buffer;
     * it is drawn in panel space by {@link #renderScreenSpace}, mirroring
     * {@link engine.DebugOverlay}, so it is never scaled or blurred by the
     * buffer's nearest-neighbor upscale.
     */
    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Rendered via renderScreenSpace on the final panel Graphics2D.
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // HUD is purely visual — no physics.
    }

    @Override
    public int getExecutionOrder() { return 200; }   // Read latest synced state

    @Override
    public int getRenderOrder() { return 9999; }     // Render on very top, after all world objects

    // ==========================================
    // SCREEN-SPACE RENDER (DebugOverlay-style)
    // ==========================================

    /**
     * Draws this survival HUD in panel-pixel space on the final panel Graphics2D,
     * after the letterboxed buffer blit, using the same system as
     * {@link engine.DebugOverlay}. Works at every window resolution because the
     * buffer's pixel scale never touches the HUD. Called once per frame by the
     * render loop through {@link engine.ScreenSpaceRenderer}.
     *
     * @param scene        the scene being rendered
     * @param g2           the final panel Graphics2D
     * @param viewX/viewY  top-left of the letterboxed camera-view rect (panel px)
     * @param viewW/viewH  size of the letterboxed camera-view rect (panel px)
     */
    @Override
    public void renderScreenSpace(Scene scene, Graphics2D g2, int viewX, int viewY, int viewW, int viewH) {
        if (scene == null || g2 == null || viewW <= 0 || viewH <= 0) return;
        draw(this, scene, g2, viewX, viewY, viewW, viewH);
    }

    private static void draw(ScriptObject hud, Scene scene, Graphics2D g2,
            int viewX, int viewY, int viewW, int viewH) {
        // ---- Read inspector config reflectively (classloader-agnostic) ----
        int hudX = getInt(hud, "hudX", 12);
        int hudY = getInt(hud, "hudY", 12);
        String anchor = getString(hud, "anchor", "TOP_RIGHT");
        int fontSize = getInt(hud, "fontSize", 14);
        String warnHex = getString(hud, "warnHex", "#FF8800");
        String dangerHex = getString(hud, "dangerHex", "#FF3030");
        String goodHex = getString(hud, "goodHex", "#50FF78");
        float hudScale = getFloat(hud, "hudScale", 1.0f);

        // The title and pause menus cover the middle of the view: wait until they close
        if (menuOpen(scene)) return;

        List<HudLine> lines = buildLines(scene);
        if (lines.isEmpty()) return;

        // Sizes are in design pixels, scaled with the game view so the HUD
        // keeps its size next to the rest of the game at every window size,
        // times the manual hudScale. ONLY NaN is coerced to 1.0: a user-set
        // small or even zero value is legitimate (shrink the HUD down rather
        // than silently magnifying it back up to full size).
        float s = (Float.isNaN(hudScale) ? 1f : hudScale)
            * viewH / (float) Math.max(1, engine.EngineSettings.designHeight);

        int fs = Math.max(1, Math.round(fontSize * s));
        g2.setFont(new Font("Monospaced", Font.BOLD, fs));

        int pad = Math.max(2, Math.round(10 * s));
        int arc = Math.max(4, Math.round(12 * s));
        int lineHeight = fs + Math.max(1, Math.round(6 * s));
        int marginX = Math.round(hudX * s);
        int marginY = Math.round(hudY * s);

        // ---- Measure the text to size the panel: the same padding on every side ----
        java.awt.FontMetrics fm = g2.getFontMetrics();
        int textW = 0;
        for (HudLine l : lines) {
            textW = Math.max(textW, fm.stringWidth(l.text));
        }
        int textH = (lines.size() - 1) * lineHeight + fm.getAscent() + fm.getDescent();
        int panelW = textW + 2 * pad;
        int panelH = textH + 2 * pad;

        // ---- Anchor + clamp the whole panel inside the camera-view bounds ----
        int[] pos = anchorPosition(anchor, marginX, marginY,
                viewX, viewY, viewW, viewH, panelW, panelH);
        int panelX = pos[0];
        int panelY = pos[1];

        Font originalFont = g2.getFont();
        Color originalColor = g2.getColor();

        // ---- Background panel ----
        g2.setColor(new Color(0, 0, 0, 150));
        g2.fillRoundRect(panelX, panelY, panelW, panelH, arc, arc);

        // ---- Draw the lines (baselines) ----
        int textX = panelX + pad;
        int firstBaseline = panelY + pad + fm.getAscent();
        for (int i = 0; i < lines.size(); i++) {
            g2.setColor(lines.get(i).color);
            g2.drawString(lines.get(i).text, textX, firstBaseline + i * lineHeight);
        }

        g2.setFont(originalFont);
        g2.setColor(originalColor);

        String banner = banner(scene);
        if (banner != null) drawBanner(banner, g2, viewX, viewY, viewW, viewH, s);
    }

    // ==========================================
    // CONTENT
    // ==========================================

    /** The big centred message (such as "You died"), or null when there is none. */
    public String bannerText(Scene scene) {
        return banner(scene);
    }

    private static String banner(Scene scene) {
        if (scene == null) return null;
        GameObject player = scene.findGameObject("Player");
        ScriptObject hs = player != null ? scriptOn(player, "userScripts.HealthSystem") : null;
        if (hs == null || !getBoolean(hs, "isDead")) return null;
        ScriptObject rm = findScript(scene, "userScripts.RespawnManager");
        float left = rm != null ? getFloat(rm, "respawnTimeLeft") : 0f;
        if (left > 0f) {
            return "YOU DIED   Your bag is lost. Back at camp in " + (int) Math.ceil(left) + "...";
        }
        return "YOU DIED";
    }

    /** Draws the big message in the middle of the view. */
    private static void drawBanner(String text, Graphics2D g2, int viewX, int viewY, int viewW, int viewH, float s) {
        Font originalFont = g2.getFont();
        Color originalColor = g2.getColor();
        g2.setFont(new Font("Monospaced", Font.BOLD, Math.max(1, Math.round(18 * s))));
        java.awt.FontMetrics fm = g2.getFontMetrics();
        int pad = Math.max(2, Math.round(14 * s));
        int w = fm.stringWidth(text) + 2 * pad;
        int h = fm.getAscent() + fm.getDescent() + 2 * pad;
        int x = viewX + (viewW - w) / 2;
        int y = viewY + (viewH - h) / 2;
        g2.setColor(new Color(40, 0, 0, 200));
        g2.fillRoundRect(x, y, w, h, 12, 12);
        g2.setColor(new Color(255, 90, 80));
        g2.drawString(text, x + pad, y + pad + fm.getAscent());
        g2.setFont(originalFont);
        g2.setColor(originalColor);
    }

    /** The text of each line the HUD shows for this scene, top to bottom. */
    public List<String> lineTexts(Scene scene) {
        List<String> out = new ArrayList<>();
        for (HudLine line : buildLines(scene)) out.add(line.text);
        return out;
    }

    private static List<HudLine> buildLines(Scene scene) {
        List<HudLine> lines = new ArrayList<>();

        String warnHex = "#FF8800";
        String dangerHex = "#FF3030";
        String goodHex = "#50FF78";
        ScriptObject hud = findConfigured(scene);
        if (hud != null) {
            warnHex = getString(hud, "warnHex", warnHex);
            dangerHex = getString(hud, "dangerHex", dangerHex);
            goodHex = getString(hud, "goodHex", goodHex);
        }

        ScriptObject nm = findScript(scene, "userScripts.NightManager");
        ScriptObject story = findScript(scene, "userScripts.StoryManager");
        ScriptObject em = findScript(scene, "userScripts.ExtractionManager");
        ScriptObject rm = findScript(scene, "userScripts.RespawnManager");
        ScriptObject nuke = findScript(scene, "userScripts.NukeManager");

        // ---- Phase + night counter ----
        if (nm != null) {
            int phase = getInt(nm, "phase");
            int night = getInt(nm, "currentNight");
            if (night < 1) night = 1;
            float timeLeft = getFloat(nm, "timeLeft");
            String phaseStr;
            Color phaseColor;
            switch (phase) {
                case 1: // NightManager.PHASE_WARNING
                    phaseStr = "SUNSET   " + formatTime(timeLeft) + " to nightfall: get back to camp!";
                    phaseColor = color(warnHex);
                    break;
                case 2: // NightManager.PHASE_NIGHT
                    phaseStr = "NIGHT " + night + "   " + formatTime(timeLeft) + " to dawn";
                    phaseColor = color(dangerHex);
                    break;
                case 3: // NightManager.PHASE_RECOVERY
                    phaseStr = "DAWN   " + formatTime(timeLeft);
                    phaseColor = color(goodHex);
                    break;
                default: // NightManager.PHASE_DAY
                    phaseStr = "DAY " + night + "   " + formatTime(timeLeft) + " to nightfall";
                    phaseColor = color(goodHex);
                    break;
            }
            lines.add(new HudLine(phaseStr, phaseColor));
            lines.add(new HudLine("Camp supplies: fuel " + getInt(nm, "fuelLeft")
                    + ", ammo " + getInt(nm, "ammoLeft"), Color.WHITE));
        }

        // ---- The player: health and what they carry ----
        GameObject player = scene.findGameObject("Player");
        if (player != null) {
            ScriptObject hs = scriptOn(player, "userScripts.HealthSystem");
            if (hs != null) {
                int hp = getInt(hs, "currentHealth");
                int max = Math.max(1, getInt(hs, "maxHealth"));
                Color c = hp * 3 < max ? color(dangerHex) : hp * 3 < max * 2 ? color(warnHex) : color(goodHex);
                lines.add(new HudLine("Health " + hp + "/" + max, c));
            }
            ScriptObject inv = scriptOn(player, "userScripts.InventorySystem");
            Field itemsField = inv != null ? field(inv, "items") : null;
            Field qtyField = inv != null ? field(inv, "quantities") : null;
            if (itemsField != null && qtyField != null) {
                try {
                    String[] items = (String[]) itemsField.get(inv);
                    int[] qty = (int[]) qtyField.get(inv);
                    StringBuilder bag = new StringBuilder();
                    for (int i = 0; i < items.length && i < qty.length; i++) {
                        if (items[i] == null || qty[i] <= 0) continue;
                        if (bag.length() > 0) bag.append("   ");
                        bag.append(items[i]).append(' ').append(qty[i]);
                    }
                    lines.add(new HudLine("Bag: " + (bag.length() == 0 ? "empty" : bag), Color.WHITE));
                } catch (ReflectiveOperationException | ClassCastException ignored) {
                    // not an inventory we can read
                }
            }
        }

        // ---- Objective ----
        if (story != null) {
            lines.add(new HudLine("Objective: " + getString(story, "activeObjective"), Color.YELLOW));
        }

        // ---- Respawn / spirit status (timed respawns use the big message instead) ----
        if (rm != null && getFloat(rm, "respawnDelay") <= 0f) {
            if (getBoolean(rm, "permanentDeath")) {
                lines.add(new HudLine("DEATHS PERMANENT", color(dangerHex)));
            } else {
                int spirits = getInt(rm, "spiritCount");
                Color c = spirits > 0 ? color(warnHex) : Color.WHITE;
                lines.add(new HudLine("Spirits " + spirits
                        + "   Altar: " + getInt(rm, "sacrificeCostMedicine") + "M+"
                        + getInt(rm, "sacrificeCostFood") + "F", c));
            }
        }

        // ---- Extraction status ----
        if (em != null && getBoolean(em, "extractionActive")) {
            int total = Math.max(1, getInt(em, "totalPlayers"));
            float threshold = getFloat(em, "extractionThreshold");
            if (threshold < 0.01f) threshold = 0.5f;
            int required = (int) Math.ceil(total * threshold);
            lines.add(new HudLine("EXTRACTION " + getInt(em, "boardedCount") + "/" + required + " escaped", color(goodHex)));
            String boarding = getString(em, "boardingName");
            if (!boarding.isEmpty()) {
                lines.add(new HudLine(boarding + " boarding " + String.format("%.1f", getFloat(em, "boardTimeLeft")) + "s",
                        color(warnHex)));
            }
        }

        // ---- Nuke / final wave ----
        if (nuke != null) {
            int ending = getInt(nuke, "ending");
            if (ending == 1) { // NukeManager.ENDING_FULL_VICTORY
                lines.add(new HudLine("FULL VICTORY", color(goodHex)));
            } else if (ending == 2) { // NukeManager.ENDING_PYRRHIC
                lines.add(new HudLine("PYRRHIC — NUKED", color(dangerHex)));
            } else if (ending == 3) { // NukeManager.ENDING_TOTAL_DEFEAT
                lines.add(new HudLine("TOTAL DEFEAT", Color.GRAY));
            } else if (getBoolean(nuke, "finalWaveActive")) {
                lines.add(new HudLine("FINAL WAVE " + formatTime(getFloat(nuke, "finalWaveTimeLeft")), color(dangerHex)));
            } else if (getBoolean(nuke, "codesFound")) {
                lines.add(new HudLine("FAILSAFE ARMED — find the detonator", color(dangerHex)));
            } else {
                lines.add(new HudLine("Launch codes " + getInt(nuke, "launchCodeStage") + "/3", color(warnHex)));
            }
        }

        // ---- M9 — flare-surge horde countdown ----
        if (nm != null && getBoolean(nm, "flareActive")) {
            lines.add(new HudLine("FLARE HORDE " + formatTime(getFloat(nm, "flareTimeLeft"))
                    + " — HOLD THE LZ!", color(dangerHex)));
        }

        // ---- Night countdown emphasis ----
        if (nm != null && getInt(nm, "phase") == 1) { // NightManager.PHASE_WARNING
            lines.add(new HudLine("!!! GET BACK TO BASE !!!", color(dangerHex)));
        }

        return lines;
    }

    // ==========================================
    // LAYOUT HELPERS
    // ==========================================

    /**
     * Resolves the panel's top-left pixel for the configured anchor and
     * clamps it so the whole panel always stays inside the camera-view rect.
     */
    private static int[] anchorPosition(String anchor, int marginX, int marginY,
            int viewX, int viewY, int viewW, int viewH, int panelW, int panelH) {
        String a = anchor == null ? "TOP_RIGHT" : anchor.trim().toUpperCase();
        int right = viewX + viewW;
        int bottom = viewY + viewH;
        int rawX;
        int rawY;
        switch (a) {
            case "TOP_LEFT":
                rawX = viewX + marginX;
                rawY = viewY + marginY;
                break;
            case "BOTTOM_LEFT":
                rawX = viewX + marginX;
                rawY = bottom - marginY - panelH;
                break;
            case "BOTTOM_RIGHT":
                rawX = right - marginX - panelW;
                rawY = bottom - marginY - panelH;
                break;
            case "CENTER":
                rawX = viewX + (viewW - panelW) / 2;
                rawY = viewY + (viewH - panelH) / 2;
                break;
            case "TOP_RIGHT":
            default:
                rawX = right - marginX - panelW;
                rawY = viewY + marginY;
                break;
        }
        int maxX = Math.max(viewX, right - panelW);
        int maxY = Math.max(viewY, bottom - panelH);
        return new int[] {
                Math.max(viewX, Math.min(maxX, rawX)),
                Math.max(viewY, Math.min(maxY, rawY))
        };
    }

    // ==========================================
    // CLASSLOADER-AGNOSTIC SCRIPT LOOKUP
    // ==========================================

    /**
     * Finds the HUD instance in the scene by <em>class name</em>, ignoring
     * which class loader loaded it. {@code GetComponent(SurvivalHUDScript.class)}
     * cannot be used here: when scenes are loaded via
     * {@link engine.ScriptObjectAdapter}, userScripts classes are loaded
     * child-first from {@code bin/} by a private ScriptClassLoader, so
     * {@code isInstance} against the app classpath {@code SurvivalHUDScript.class}
     * returns {@code false} and the HUD would never be found.
     */
    private static ScriptObject findConfigured(Scene scene) {
        for (GameObject go : scene.getAllGameObjectsFlat()) {
            for (ScriptObject script : go.getGameObjectScripts()) {
                if (script != null && "userScripts.SurvivalHUDScript".equals(script.getClass().getName())) {
                    return script;
                }
            }
        }
        return null;
    }

    /**
     * Finds a script instance in the scene by fully-qualified class name.
     * Returns it as the shared {@link ScriptObject} interface (defined in the
     * engine package, which is always loaded by the app class loader), so the
     * caller can read fields reflectively regardless of the script's own loader.
     */
    private static ScriptObject scriptOn(GameObject go, String className) {
        for (ScriptObject script : go.getGameObjectScripts()) {
            if (script != null && className.equals(script.getClass().getName())) return script;
        }
        return null;
    }

    private static ScriptObject findScript(Scene scene, String className) {
        for (GameObject go : scene.getAllGameObjectsFlat()) {
            for (ScriptObject script : go.getGameObjectScripts()) {
                if (script != null && className.equals(script.getClass().getName())) {
                    return script;
                }
            }
        }
        return null;
    }

    // ==========================================
    // REFLECTIVE FIELD ACCESS
    // ==========================================

    private static Field field(Object target, String name) {
        Field f = null;
        Class<?> c = target.getClass();
        while (c != null && f == null) {
            try {
                f = c.getDeclaredField(name);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        if (f == null) return null;
        try {
            f.setAccessible(true);
        } catch (RuntimeException ignored) {
            // Java 17 module restrictions — best effort
        }
        return f;
    }

    private static int getInt(Object target, String name) {
        return getInt(target, name, 0);
    }

    private static int getInt(Object target, String name, int def) {
        Field f = field(target, name);
        if (f == null) return def;
        try {
            return f.getInt(target);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            return def;
        }
    }

    private static float getFloat(Object target, String name) {
        return getFloat(target, name, 0f);
    }

    private static float getFloat(Object target, String name, float def) {
        Field f = field(target, name);
        if (f == null) return def;
        try {
            return f.getFloat(target);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            return def;
        }
    }

    /** Whether the scene's menu (a MenuController) is showing. */
    private static boolean menuOpen(Scene scene) {
        ScriptObject menu = findScript(scene, "userScripts.MenuController");
        if (menu == null) return false;
        try {
            return Boolean.TRUE.equals(menu.getClass().getMethod("isMenuOpen").invoke(menu));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private static boolean getBoolean(Object target, String name) {
        return getBoolean(target, name, false);
    }

    private static boolean getBoolean(Object target, String name, boolean def) {
        Field f = field(target, name);
        if (f == null) return def;
        try {
            return f.getBoolean(target);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            return def;
        }
    }

    private static String getString(Object target, String name) {
        return getString(target, name, "");
    }

    private static String getString(Object target, String name, String def) {
        Field f = field(target, name);
        if (f == null) return def;
        try {
            Object v = f.get(target);
            return v == null ? def : String.valueOf(v);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            return def;
        }
    }

    private static String formatTime(float seconds) {
        if (seconds < 0) seconds = 0;
        int m = (int) (seconds / 60);
        int s = (int) (seconds % 60);
        return String.format("%d:%02d", m, s);
    }

    private static Color color(String hex) {
        try {
            return Color.decode(hex);
        } catch (NumberFormatException e) {
            return Color.WHITE;
        }
    }

    /** A single HUD text line with its color. */
    private static class HudLine {
        final String text;
        final Color color;

        HudLine(String text, Color color) {
            this.text = text;
            this.color = color;
        }
    }
}