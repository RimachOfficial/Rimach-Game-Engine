package testScripts;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import components.UIShapeComponent;
import engine.Camera;
import engine.EngineSettings;
import engine.GameObject;
import engine.GameView;
import engine.Scene;
import engine.ScriptHooks;

/**
 * The game looks the same at every window size and every render resolution:
 * the camera always sees the same part of the world, and screen UI keeps its
 * place and size relative to the game view.
 */
public class TestResolution {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    private static final int[][] PANELS = { {640, 360}, {1280, 720}, {1000, 1000}, {2000, 600}, {333, 187} };
    private static final int[][] RENDERS = { {640, 360}, {768, 432}, {1920, 1080} };

    public void run() {
        results.add("=== TestResolution ===");
        Camera previous = Camera.getCurrent();
        // Scripts from the classpath, not an older bin/ the editor compiled
        String scriptDir = engine.ScriptObjectAdapter.getScriptClassDir();
        engine.ScriptObjectAdapter.setScriptClassDir("");
        try {
            testTheViewKeepsTheDesignShapeAndIsCentred();
            testTheMouseIsInDesignPixelsAtEverySize();
            testTheCameraSeesTheSameWorldAtEveryRenderResolution();
            testScreenUiKeepsItsPlaceAndSizeInTheView();
            testTheHudGrowsAndShrinksWithTheView();
            testResizingOnlyRecomputesWhenTheSizeChanges();
        } catch (Exception e) {
            check(false, "threw " + e);
        } finally {
            engine.ScriptObjectAdapter.setScriptClassDir(scriptDir);
            Camera.setCurrent(previous);
        }
        results.add("TestResolution: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() { return results; }

    private void check(boolean ok, String label) {
        results.add((ok ? "  PASS: " : "  FAIL: ") + label);
        if (ok) passed++; else failed++;
    }

    private static GameView view(int[] render, int[] panel) {
        GameView v = new GameView(EngineSettings.designWidth, EngineSettings.designHeight);
        v.setRenderSize(render[0], render[1]);
        v.setPanelSize(panel[0], panel[1]);
        return v;
    }

    private void testTheViewKeepsTheDesignShapeAndIsCentred() {
        boolean ok = true;
        String bad = "";
        for (int[] p : PANELS) {
            GameView v = view(RENDERS[1], p);
            float aspect = v.getViewWidth() / (float) v.getViewHeight();
            float want = EngineSettings.designWidth / (float) EngineSettings.designHeight;
            boolean fits = v.getViewX() >= 0 && v.getViewY() >= 0
                && v.getViewX() + v.getViewWidth() <= p[0] && v.getViewY() + v.getViewHeight() <= p[1];
            boolean fills = v.getViewWidth() >= p[0] - 1 || v.getViewHeight() >= p[1] - 1;
            boolean centred = Math.abs(v.getViewX() * 2 + v.getViewWidth() - p[0]) <= 1
                && Math.abs(v.getViewY() * 2 + v.getViewHeight() - p[1]) <= 1;
            if (Math.abs(aspect - want) > 0.02f || !fits || !fills || !centred) {
                ok = false;
                bad += " " + p[0] + "x" + p[1] + "->" + v.getViewX() + "," + v.getViewY() + " "
                    + v.getViewWidth() + "x" + v.getViewHeight();
            }
        }
        check(ok, "The game view keeps the design shape, fills the window one way and is centred" + bad);
    }

    private void testTheMouseIsInDesignPixelsAtEverySize() {
        boolean ok = true;
        String bad = "";
        for (int[] r : RENDERS) for (int[] p : PANELS) {
            GameView v = view(r, p);
            int cx = v.toDesignX(p[0] / 2), cy = v.toDesignY(p[1] / 2);
            int lx = v.toDesignX(v.getViewX()), ty = v.toDesignY(v.getViewY());
            int rx = v.toDesignX(v.getViewX() + v.getViewWidth() - 1);
            int by = v.toDesignY(v.getViewY() + v.getViewHeight() - 1);
            int dw = EngineSettings.designWidth, dh = EngineSettings.designHeight;
            if (Math.abs(cx - dw / 2) > 2 || Math.abs(cy - dh / 2) > 2 || lx != 0 || ty != 0
                    || Math.abs(rx - (dw - 1)) > 2 || Math.abs(by - (dh - 1)) > 2) {
                ok = false;
                bad += " [render " + r[0] + "x" + r[1] + ", window " + p[0] + "x" + p[1] + ": centre "
                    + cx + "," + cy + " corners " + lx + "," + ty + " " + rx + "," + by + "]";
            }
        }
        check(ok, "A click lands on the same game pixel at every window size and render resolution" + bad);
    }

    private static Scene sceneWith(GameObject... objs) {
        Scene scene = new Scene();
        for (GameObject o : objs) scene.Add_GameObjects(o);
        return scene;
    }

    private static GameObject shape(String name, int x, int y, int w, int h, String hex, boolean screen) {
        GameObject o = new GameObject(x, y, name);
        UIShapeComponent s = new UIShapeComponent();
        s.width = w;
        s.height = h;
        s.hexColor = hex;
        s.screenSpace = screen;
        o.Add_Script(s);
        s.Update(o);
        return o;
    }

    /** Bounding box {x0, y0, x1, y1} of the pixels with the given colour, or null. */
    private static int[] box(BufferedImage img, int rgb) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = -1, y1 = -1;
        for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) {
            if ((img.getRGB(x, y) & 0xFFFFFF) != rgb) continue;
            x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x); y1 = Math.max(y1, y);
        }
        return x1 < 0 ? null : new int[] { x0, y0, x1, y1 };
    }

    private void testTheCameraSeesTheSameWorldAtEveryRenderResolution() {
        Scene scene = sceneWith(shape("Marker", 300, 200, 100, 50, "#FF0000", false));
        boolean ok = true;
        String bad = "";
        for (int[] r : RENDERS) {
            GameView v = view(r, new int[] { 1280, 720 });
            Camera cam = new Camera(r[0], r[1]);
            Camera.setCurrent(cam);
            BufferedImage frame = v.renderFrame(scene, cam, new ArrayList<>(), true);
            int[] b = box(frame, 0xFF0000);
            float sx = r[0] / (float) EngineSettings.designWidth, sy = r[1] / (float) EngineSettings.designHeight;
            boolean same = b != null
                && Math.abs(b[0] / sx - 300) <= 2 && Math.abs(b[1] / sy - 200) <= 2
                && Math.abs((b[2] + 1) / sx - 400) <= 2 && Math.abs((b[3] + 1) / sy - 250) <= 2;
            if (!same || cam.getViewportWidth() != EngineSettings.designWidth
                    || cam.getViewportHeight() != EngineSettings.designHeight) {
                ok = false;
                bad += " [render " + r[0] + "x" + r[1] + ": box "
                    + (b == null ? "none" : b[0] + "," + b[1] + "-" + b[2] + "," + b[3])
                    + ", camera " + cam.getViewportWidth() + "x" + cam.getViewportHeight() + "]";
            }
        }
        check(ok, "The camera sees the same part of the world at every render resolution" + bad);
    }

    private void testScreenUiKeepsItsPlaceAndSizeInTheView() {
        int dw = EngineSettings.designWidth, dh = EngineSettings.designHeight;
        // A 100x100 square in the middle of the design screen
        Scene scene = sceneWith(shape("Panel", dw / 2 - 50, dh / 2 - 50, 100, 100, "#00FF00", true));
        boolean ok = true;
        String bad = "";
        for (int[] r : RENDERS) for (int[] p : PANELS) {
            GameView v = view(r, p);
            Camera cam = new Camera(r[0], r[1]);
            Camera.setCurrent(cam);
            v.renderFrame(scene, cam, new ArrayList<>(), true);
            BufferedImage panel = new BufferedImage(p[0], p[1], BufferedImage.TYPE_INT_RGB);
            Graphics2D g = panel.createGraphics();
            v.present(g);
            ScriptHooks.renderScreenSpace(scene, g, v.getViewX(), v.getViewY(), v.getViewWidth(), v.getViewHeight());
            g.dispose();
            int[] b = box(panel, 0x00FF00);
            float scale = v.getViewWidth() / (float) dw;
            boolean same = b != null
                && Math.abs((b[0] + b[2] + 1) / 2f - p[0] / 2f) <= 2
                && Math.abs((b[1] + b[3] + 1) / 2f - p[1] / 2f) <= 2
                && Math.abs((b[2] - b[0] + 1) - 100 * scale) <= 2;
            if (!same) {
                ok = false;
                bad += " [render " + r[0] + "x" + r[1] + ", window " + p[0] + "x" + p[1] + ": "
                    + (b == null ? "none" : b[0] + "," + b[1] + "-" + b[2] + "," + b[3]) + "]";
            }
        }
        check(ok, "Screen UI stays centred and keeps its size relative to the game view" + bad);
    }

    private void testTheHudGrowsAndShrinksWithTheView() {
        EngineSettings.configureForStandalone("assets");
        Scene scene = Scene.loadScene("scenes/DEMO_scene.json");
        userScripts.SurvivalHUDScript hud =
            scene.findGameObject("HUD").GetComponent(userScripts.SurvivalHUDScript.class);
        int dw = EngineSettings.designWidth, dh = EngineSettings.designHeight;
        int[] base = hudBox(hud, scene, dw, dh);
        int[] twice = hudBox(hud, scene, dw * 2, dh * 2);
        int[] half = hudBox(hud, scene, dw / 2, dh / 2);
        float big = base == null || twice == null ? 0 : (twice[2] - twice[0]) / (float) (base[2] - base[0]);
        float small = base == null || half == null ? 0 : (half[2] - half[0]) / (float) (base[2] - base[0]);
        check(Math.abs(big - 2f) < 0.15f && Math.abs(small - 0.5f) < 0.1f,
            "The HUD is the same size relative to the game view (x" + big + " at double size, x" + small + " at half)");
        float right = twice == null ? 0 : (dw * 2 - 1 - twice[2]) / 2f;
        float baseRight = base == null ? -99 : dw - 1 - base[2];
        check(Math.abs(right - baseRight) <= 2, "The HUD keeps its margin from the edge relative to the view ("
            + baseRight + " vs " + right + ")");
    }

    private static int[] hudBox(userScripts.SurvivalHUDScript hud, Scene scene, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x2828A0));
        g.fillRect(0, 0, w, h);
        hud.renderScreenSpace(scene, g, 0, 0, w, h);
        g.dispose();
        int x0 = w, y0 = h, x1 = -1, y1 = -1;
        // only the top half, so the centred death banner can't count
        for (int y = 0; y < h / 2; y++) for (int x = 0; x < w; x++) {
            if ((img.getRGB(x, y) & 0xFFFFFF) == 0x2828A0) continue;
            x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x); y1 = Math.max(y1, y);
        }
        return x1 < 0 ? null : new int[] { x0, y0, x1, y1 };
    }

    private void testResizingOnlyRecomputesWhenTheSizeChanges() {
        GameView v = view(RENDERS[1], PANELS[1]);
        int before = v.getLayoutCount();
        v.setPanelSize(PANELS[1][0], PANELS[1][1]);
        v.setPanelSize(PANELS[1][0], PANELS[1][1]);
        boolean same = v.getLayoutCount() == before;
        v.setPanelSize(PANELS[0][0], PANELS[0][1]);
        check(same && v.getLayoutCount() == before + 1,
            "The view is laid out again only when the window size changes");
    }
}
