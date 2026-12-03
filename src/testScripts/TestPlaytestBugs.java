package testScripts;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import components.LightComponent;
import engine.Camera;
import engine.GameObject;
import engine.LightSystem;
import engine.Scene;
import engine.ScriptObjectAdapter;

/**
 * Bugs from the second Last Light playtest, written as tests before any fix.
 * Each test describes the behaviour the game should have.
 */
public class TestPlaytestBugs {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestPlaytestBugs ===");
        String dir = ScriptObjectAdapter.getScriptClassDir();
        ScriptObjectAdapter.setScriptClassDir("");
        try {
            testSettingsAScriptDoesNotKnowAreKeptOnSave();
            testLightRevealsTheSceneInsteadOfPaintingOverIt();
            testHudTextIsCenteredInItsPanelAndThePanelIsOnScreen();
            testBuildScriptRebuildsTheUserScripts();
        } catch (Exception e) {
            check(false, "threw " + e);
        } finally {
            ScriptObjectAdapter.setScriptClassDir(dir);
            LightSystem.clearLights();
            LightSystem.setAmbientLevel(1f);
        }
        results.add("TestPlaytestBugs: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() { return results; }

    private void check(boolean ok, String label) {
        results.add((ok ? "  PASS: " : "  FAIL: ") + label);
        if (ok) passed++; else failed++;
    }

    /**
     * Bugs 2, 3, 4, 6, 8: the editor opened the scene with older compiled
     * scripts (bin/), which don't have some of the scene's settings. Those
     * settings were dropped, and Play ran the scene without them.
     */
    private void testSettingsAScriptDoesNotKnowAreKeptOnSave() throws Exception {
        File dir = Files.createTempDirectory("playtest_bugs").toFile();
        File f = new File(dir, "newer_scene.json");
        String json = "{\"name\":\"newer_scene\",\"gameObjects\":[{\"x\":0,\"y\":0,\"Name\":\"Player\","
            + "\"renderLayer\":0,\"active\":true,\"children\":[],\"scripts\":[{\"className\":\"userScripts.HealthSystem\","
            + "\"data\":{\"maxHealth\":100,\"settingFromANewerVersion\":42}}]}]}";
        Files.write(f.toPath(), json.getBytes());
        Scene opened = Scene.loadScene(f.getPath());
        opened.saveScene(f.getPath());
        String saved = new String(Files.readAllBytes(f.toPath()));
        check(saved.contains("settingFromANewerVersion"),
            "Opening and saving a scene keeps settings the loaded script classes don't have");
        f.delete();
        dir.delete();
    }

    /** Bug 7: at night a light should cut the darkness, showing the scene as it is by day. */
    private void testLightRevealsTheSceneInsteadOfPaintingOverIt() {
        int w = 256, h = 256;
        Color ground = new Color(60, 120, 60);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(ground);
        g.fillRect(0, 0, w, h);

        LightComponent light = new LightComponent();
        light.radius = 80f;
        light.intensity = 1f;
        light.color = new Color(255, 170, 80);
        light.flicker = false;
        light.castShadows = false;
        GameObject lamp = new GameObject(128, 128, "Lamp");
        lamp.Add_Script(light);

        LightSystem.clearLights();
        LightSystem.setAmbientLevel(0.14f);
        LightSystem.registerLight(light, lamp);
        LightSystem.render(g, w, h, new Camera(w, h));
        g.dispose();

        Color c = new Color(img.getRGB(128, 128));
        int diff = Math.abs(c.getRed() - ground.getRed()) + Math.abs(c.getGreen() - ground.getGreen())
            + Math.abs(c.getBlue() - ground.getBlue());
        check(diff <= 30, "Under a light at night the ground looks as it does by day (was " + ground
            + ", drawn as " + c + ")");
        Color edge = new Color(img.getRGB(10, 10));
        check(edge.getRed() + edge.getGreen() + edge.getBlue() < 60, "Away from lights it is dark");
    }

    /** Bug 5: the HUD text sits in the middle of its panel, and the panel is fully on screen. */
    private void testHudTextIsCenteredInItsPanelAndThePanelIsOnScreen() {
        engine.EngineSettings.configureForStandalone("assets");
        Scene scene = Scene.loadScene("scenes/DEMO_scene.json");
        int w = 768, h = 432;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        int bg = 0x2828A0;   // a blue no HUD line uses
        g.setColor(new Color(bg));
        g.fillRect(0, 0, w, h);
        // Only the HUD (the menu and story box draw on screen too)
        userScripts.SurvivalHUDScript hud = scene.findGameObject("HUD").GetComponent(userScripts.SurvivalHUDScript.class);
        hud.renderScreenSpace(scene, g, 0, 0, w, h);
        g.dispose();

        // The panel is the dark area; the text is the coloured pixels inside it
        int px0 = w, py0 = h, px1 = -1, py1 = -1, tx0 = w, ty0 = h, tx1 = -1, ty1 = -1;
        int panelGray = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int rgb = img.getRGB(x, y) & 0xFFFFFF;
            if (rgb == bg) continue;
            px0 = Math.min(px0, x); px1 = Math.max(px1, x); py0 = Math.min(py0, y); py1 = Math.max(py1, y);
        }
        if (px1 < 0) { check(false, "The HUD is drawn"); return; }
        panelGray = img.getRGB((px0 + px1) / 2, py1 - 2) & 0xFFFFFF;
        for (int y = py0; y <= py1; y++) for (int x = px0; x <= px1; x++) {
            int rgb = img.getRGB(x, y) & 0xFFFFFF;
            if (rgb == bg || Math.abs((rgb & 0xFF) - (panelGray & 0xFF)) < 12
                    && Math.abs(((rgb >> 8) & 0xFF) - ((panelGray >> 8) & 0xFF)) < 12) continue;
            tx0 = Math.min(tx0, x); tx1 = Math.max(tx1, x); ty0 = Math.min(ty0, y); ty1 = Math.max(ty1, y);
        }
        int left = tx0 - px0, right = px1 - tx1, top = ty0 - py0, bottom = py1 - ty1;
        check(Math.abs(left - right) <= 4 && Math.abs(top - bottom) <= 4,
            "The HUD text is centred in its panel (gaps left " + left + ", right " + right
            + ", top " + top + ", bottom " + bottom + ")");
        check(py0 > 0 && px1 < w - 1, "The HUD panel is fully inside the game view (top edge at y=" + py0 + ")");
    }

    /**
     * The cause of bugs 2, 3, 4, 6 and 8: bin/ kept scripts compiled by an older
     * version. {@code ./build.sh --user-scripts} rebuilds them from src/ and
     * removes compiled scripts whose source is gone.
     */
    private void testBuildScriptRebuildsTheUserScripts() throws Exception {
        File script = new File("build.sh");
        File classes = new File("build/classes/engine");
        if (!script.isFile() || !classes.isDirectory() || !onPath("bash") || !onPath("javac")) {
            results.add("  SKIP: ./build.sh --user-scripts (needs bash, javac and a built engine)");
            return;
        }
        File root = Files.createTempDirectory("user_scripts_build").toFile();
        try {
            Files.copy(script.toPath(), new File(root, "build.sh").toPath());
            for (String link : new String[] { "src", "lib", "build" }) {
                Files.createSymbolicLink(new File(root, link).toPath(), new File(link).getAbsoluteFile().toPath());
            }
            File bin = new File(root, "bin/userScripts");
            bin.mkdirs();
            File gone = new File(bin, "ScriptThatWasDeleted.class");
            File old = new File(bin, "HealthSystem.class");
            Files.write(gone.toPath(), new byte[] { 1 });
            Files.write(old.toPath(), new byte[] { 1 });

            for (String flag : new String[] { "--user-scripts", "--user_scripts" }) {
                Process p = new ProcessBuilder("bash", "build.sh", flag)
                    .directory(root).redirectErrorStream(true).start();
                String out = new String(p.getInputStream().readAllBytes());
                int code = p.waitFor();
                check(code == 0, "./build.sh " + flag + " succeeds" + (code == 0 ? "" : ": " + out));
            }
            check(!gone.exists(), "./build.sh --user-scripts removes compiled scripts whose source is gone");
            check(old.length() > 1, "./build.sh --user-scripts recompiles the scripts in bin/ from src/");
            File[] sources = new File("src/userScripts").listFiles((d, n) -> n.endsWith(".java"));
            int missing = 0;
            for (File src : sources) {
                if (!new File(bin, src.getName().replace(".java", ".class")).isFile()) missing++;
            }
            check(missing == 0, "./build.sh --user-scripts compiles every user script into bin/ (" + missing + " missing)");
        } finally {
            deleteTree(root);
        }
    }

    private static boolean onPath(String tool) {
        String path = System.getenv("PATH");
        if (path == null) return false;
        for (String dir : path.split(File.pathSeparator)) {
            if (new File(dir, tool).canExecute()) return true;
        }
        return false;
    }

    /** Deletes a folder without following its symbolic links. */
    private static void deleteTree(File f) {
        if (!Files.isSymbolicLink(f.toPath())) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }
}
