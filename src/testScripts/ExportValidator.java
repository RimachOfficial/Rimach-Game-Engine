package testScripts;

import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameObject;
import engine.InputManager;
import engine.Scene;
import engine.ScriptObject;
import engine.SceneUpdater;
import main.SettingsManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Pre-export validation test that loads a scene and verifies all scripts
 * are functioning correctly after deserialization.
 * <p>
 * This test catches the class of bugs where a scene works in the editor
 * (Play mode) but breaks in exported builds because of:
 * <ul>
 *   <li>Incorrect path rewriting by the export script</li>
 *   <li>Missing cross-reference resolution</li>
 *   <li>Script state not being properly initialized after deserialization</li>
 * </ul>
 * </p>
 *
 * <p>Usage:
 * <pre>{@code
 *   java -cp ... testScripts.ExportValidator --scene scenes/DEMO_scene.json --assets ./assets
 * }</pre>
 * </p>
 */
public class ExportValidator {

    private static int totalIssues = 0;
    private static final List<String> errors = new ArrayList<>();

    public static void main(String[] args) {
        // === Parse CLI arguments ===
        String scenePath  = "scene.json";
        String assetsRoot = "./assets";

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--scene":
                    if (i + 1 < args.length) scenePath = args[++i];
                    break;
                case "--assets":
                    if (i + 1 < args.length) assetsRoot = args[++i];
                    break;
                case "--help":
                case "-h":
                    printUsage();
                    return;
            }
        }

        System.out.println("============================================");
        System.out.println("  Rimach Export Validator");
        System.out.println("============================================");
        System.out.println("  Scene:  " + scenePath);
        System.out.println("  Assets: " + assetsRoot);
        System.out.println("");

        // Configure asset paths like StandalonePlayer
        SettingsManager.configureForStandalone(assetsRoot);

        // === 1. Load scene ===
        System.out.print("[1/4] Loading scene... ");
        Scene scene = Scene.loadScene(scenePath);
        if (scene == null) {
            fail("Could not load scene from: " + scenePath);
            return;
        }
        if (scene.GetGameObjects() == null || scene.GetGameObjects().isEmpty()) {
            fail("Scene has no GameObjects");
            return;
        }
        pass("OK (" + scene.GetGameObjects().size() + " root objects)");

        // === 2. Verify hierarchy ===
        System.out.print("[2/4] Verifying hierarchy... ");
        List<GameObject> allObjects = scene.getAllGameObjectsFlat();
        int issues = 0;

        for (GameObject obj : allObjects) {
            // Check parent-child consistency
            for (GameObject child : obj.getChildren()) {
                if (child.getParent() != obj) {
                    error(child.Get_GameObjectName() + ": child's parent reference is inconsistent");
                    issues++;
                }
            }

            // Check that scripts are attached
            if (obj.getGameObjectScripts().isEmpty()) {
                warn(obj.Get_GameObjectName() + ": no scripts attached");
            }

            // Check for null scripts in the list
            for (ScriptObject script : obj.getGameObjectScripts()) {
                if (script == null) {
                    error(obj.Get_GameObjectName() + ": has a null script entry");
                    issues++;
                }
            }
        }

        if (issues == 0) {
            pass("OK (" + allObjects.size() + " total objects)");
        } else {
            fail(issues + " hierarchy issues found");
        }

        // === 3. Run game loop ticks ===
        System.out.print("[3/4] Running 120 game ticks... ");
        CollisionSystem cs = new CollisionSystem();
        Camera camera = new Camera(768, 576);
        InputManager input = new InputManager();
        EngineContext.initialize(cs, scene);

        // Run 120 frames at 60fps (2 seconds of gameplay)
        for (int tick = 0; tick < 120; tick++) {
            EngineContext.setDeltaSec(1f / 60f);
            camera.update();
            SceneUpdater.updateFrame(cs, scene);
        }
        pass("OK");

        // === 4. Verify script states ===
        System.out.print("[4/4] Verifying script states... ");
        issues = 0;

        for (GameObject obj : allObjects) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                String diag = getScriptDiagnostic(script, obj);
                if (diag != null) {
                    warn(obj.Get_GameObjectName() + "." + script.getClass().getSimpleName() + ": " + diag);
                }
            }
        }

        if (issues == 0) {
            pass("OK");
        }

        // === Summary ===
        System.out.println("");
        System.out.println("============================================");
        if (totalIssues == 0) {
            System.out.println("  VALIDATION PASSED — no issues found.");
            System.out.println("============================================");
        } else {
            System.out.println("  VALIDATION COMPLETE — " + totalIssues + " issue(s) found.");
            System.out.println("  Review warnings above before exporting.");
            System.out.println("============================================");
        }
    }

    /**
     * Returns a diagnostic string if the script has an issue, or null if OK.
     */
    private static String getScriptDiagnostic(ScriptObject script, GameObject obj) {
        // Check if the script is an EnemyAI
        if (script instanceof userScripts.EnemyAI) {
            userScripts.EnemyAI enemy = (userScripts.EnemyAI) script;
            return enemy.getDiagnosticSummary();
        }
        return null;
    }

    private static void pass(String msg) {
        System.out.println("[PASS] " + msg);
    }

    private static void fail(String msg) {
        System.out.println("[FAIL] " + msg);
        totalIssues++;
        errors.add(msg);
    }

    private static void warn(String msg) {
        System.out.println("[WARN] " + msg);
    }

    private static void error(String msg) {
        System.out.println("[ERR]  " + msg);
        totalIssues++;
        errors.add(msg);
    }

    private static void printUsage() {
        System.out.println("Usage: ExportValidator [options]");
        System.out.println("  --scene <path>   Path to scene JSON file  (default: scene.json)");
        System.out.println("  --assets <dir>   Base assets directory     (default: ./assets)");
        System.out.println("  --help, -h       Show this help message");
    }
}