package testScripts;

import components.FollowParentTransform;
import components.PlayerSpawner;
import components.PlayerTag;
import components.UIColliderComponent;
import components.UIShapeComponent;
import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameLoop;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.PlayerSpawning;
import engine.Scene;
import engine.commands.CommandManager;
import engine.commands.MakePlayerSpawnerCommand;
import engine.scene.Prefab;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JFileChooser;
import main.PrefabFileChooser;

/**
 * The player spawner. Its player definition is the prefab named in
 * {@link PlayerSpawner#playerPrefab} when one is set, and otherwise the
 * spawner object's first child: an ordinary GameObject, edited in the
 * inspector and saved with the scene, so no prefab file is needed.
 * <p>
 * When play starts the child is taken out of the scene, and a copy of the
 * definition becomes the player when the scene has none. A player that is
 * already placed (an object with a {@link PlayerTag}) is moved to the spawner
 * instead.
 * </p>
 * <p>
 * Prefabs are saved from the editor with Edit &gt; Save as Prefab... (also
 * in the hierarchy's right-click menu), through a save dialog built like the
 * scene's, and picked on the spawner with a Browse... button.
 * </p>
 */
public class TestPlayerSpawner {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestPlayerSpawner ===");

        // Local play
        testSpawnerChildIsThePlayerDefinition();
        testDefinitionLeavesTheSceneDuringPlay();
        testSwitchedOffDefinitionStillSpawnsActivePlayer();
        testSpawnerMovesPlacedPlayer();
        testNoSpawnerLeavesSceneAlone();
        testSpawnerWithoutDefinitionSpawnsNothing();
        testPressingPlaySpawnsPlayer();
        testSavedSceneKeepsDefinition();

        // Editor
        testMakePlayerSpawnerCommand();

        // Prefabs
        testPrefabRoundTrip();
        testSpawnerUsesPrefabWithoutChild();
        testPrefabWinsOverChild();
        testMissingPrefabFallsBackToChild();

        // Prefab dialogs and menus
        testPrefabSaveDialog();
        testPrefabOpenDialog();
        testPrefabFileNames();
        testPrefabMenusAndBrowseButton();

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    public List<String> getResults() { return results; }

    private void check(boolean condition, String label) {
        if (condition) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label);
            failed++;
        }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    /** A player definition: a shape, a 32x32 collider, a player tag and a child label. */
    private static GameObject heroDefinition(int x, int y) {
        GameObject hero = new GameObject(x, y, "Hero");
        UIShapeComponent body = new UIShapeComponent();
        body.hexColor = "#3366FF";
        hero.Add_Script(body);
        hero.Add_Script(new PlayerTag());
        UIColliderComponent col = new UIColliderComponent();
        col.width = 32;
        col.height = 32;
        hero.Add_Script(col);
        return hero;
    }

    /** A scene with one spawner at (x, y) whose child is the hero definition. */
    private static Scene sceneWithSpawner(int x, int y) {
        Scene scene = new Scene();
        GameObject spawnObj = new GameObject(x, y, "Spawn");
        spawnObj.Add_Script(new PlayerSpawner());
        scene.Add_GameObjects(spawnObj);
        scene.Add_GameObjects(heroDefinition(x, y), spawnObj);
        GameObject hero = spawnObj.getChildren().get(0);
        scene.Add_GameObjects(new GameObject(x, y - 20, "HeroLabel"), hero);
        return scene;
    }

    private static GameObject spawnerOf(Scene scene) {
        return scene.GetGameObjects().get(0);
    }

    private static int countNamed(Scene scene, String name) {
        int n = 0;
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            if (o.Get_GameObjectName().equals(name)) n++;
        }
        return n;
    }


    // ==========================================
    // LOCAL PLAY
    // ==========================================

    private void testSpawnerChildIsThePlayerDefinition() {
        Scene scene = sceneWithSpawner(300, 220);
        GameObject spawnObj = spawnerOf(scene);
        GameObject definition = spawnObj.getChildren().isEmpty() ? null : spawnObj.getChildren().get(0);
        check(definition != null && PlayerSpawning.findPlayerDefinition(spawnObj) == definition,
            "A spawner's first child is its player definition");

        GameObject player = PlayerSpawning.prepareLocalPlay(scene);
        check(player != null && player != definition,
            "With no player placed, play creates a new player from the definition");
        check(player != null && player.getGameObject_XPos() == 300 && player.getGameObject_YPos() == 220,
            "The new player appears at the spawner");
        check(player != null && "Hero".equals(player.Get_GameObjectName()),
            "The new player keeps the definition's name, so scripts can find it by name");
        UIColliderComponent col = player != null ? player.GetComponent(UIColliderComponent.class) : null;
        check(col != null && col.width == 32 && player.GetComponent(UIShapeComponent.class) != null,
            "The new player has the definition's scripts and field values");
        check(player != null && player.getChildren().size() == 1
                && player.getChildren().get(0).getParent() == player
                && player.getChildren().get(0).getGameObject_YPos() == 200,
            "The new player keeps the definition's children, linked and in place");
        check(player != null && player.getParent() == null
                && player.GetComponent(FollowParentTransform.class) == null
                && scene.GetGameObjects().contains(player),
            "The new player is a root object that doesn't follow the spawner");
        check(PlayerSpawning.findLocalPlayer(scene) == player, "The new player is the scene's local player");
    }

    private void testDefinitionLeavesTheSceneDuringPlay() {
        Scene scene = sceneWithSpawner(120, 80);
        GameObject spawnObj = spawnerOf(scene);
        PlayerSpawning.prepareLocalPlay(scene);
        check(spawnObj.getChildren().isEmpty() && countNamed(scene, "Hero") == 1,
            "During play the definition is out of the scene, so there is one Hero, not a ghost copy");
        PlayerSpawning.prepareLocalPlay(scene);
        check(countNamed(scene, "Hero") == 1, "Preparing play again doesn't spawn a second player");
        GameObject another = PlayerSpawning.createPlayer(spawnObj);
        check(another != null && another.getGameObject_XPos() == 120 && countNamed(scene, "Hero") == 1,
            "The spawner can still make a fresh copy later (for a respawn), without adding it to the scene");
    }

    private void testSwitchedOffDefinitionStillSpawnsActivePlayer() {
        Scene scene = sceneWithSpawner(40, 40);
        spawnerOf(scene).getChildren().get(0).setActive(false);
        GameObject player = PlayerSpawning.prepareLocalPlay(scene);
        check(player != null && player.isActive(),
            "A definition switched off in the editor still spawns an active player");
    }

    private void testSpawnerMovesPlacedPlayer() {
        Scene scene = sceneWithSpawner(640, 90);
        GameObject placed = heroDefinition(10, 10);
        placed.Set_GameObjectName("PlacedHero");
        scene.Add_GameObjects(placed);
        GameObject player = PlayerSpawning.prepareLocalPlay(scene);
        check(player == placed && placed.getGameObject_XPos() == 640 && placed.getGameObject_YPos() == 90,
            "A spawner moves a player already placed in the scene to the spawn point");
        check(countNamed(scene, "Hero") == 0,
            "When a player is placed, the definition isn't spawned as a second player");

        Scene keep = sceneWithSpawner(640, 90);
        spawnerOf(keep).GetComponent(PlayerSpawner.class).movePlacedPlayer = false;
        GameObject placed2 = heroDefinition(10, 10);
        placed2.Set_GameObjectName("PlacedHero");
        keep.Add_GameObjects(placed2);
        PlayerSpawning.prepareLocalPlay(keep);
        check(placed2.getGameObject_XPos() == 10, "With movePlacedPlayer off, a placed player stays where it is");
    }

    private void testNoSpawnerLeavesSceneAlone() {
        Scene scene = new Scene();
        GameObject p = new GameObject(77, 88, "Player");
        scene.Add_GameObjects(p);
        PlayerSpawning.prepareLocalPlay(scene);
        check(scene.GetGameObjects().size() == 1 && p.getGameObject_XPos() == 77,
            "Without a spawner, play starts with the scene as it was placed");
        check(PlayerSpawning.findLocalPlayer(scene) == null,
            "An object without a PlayerTag isn't taken for the player");
        p.Add_Script(new PlayerTag());
        check(PlayerSpawning.findLocalPlayer(scene) == p,
            "The object with a PlayerTag is the scene's player");
    }

    private void testSpawnerWithoutDefinitionSpawnsNothing() {
        Scene scene = new Scene();
        GameObject spawnObj = new GameObject(5, 5, "Spawn");
        spawnObj.Add_Script(new PlayerSpawner());
        scene.Add_GameObjects(spawnObj);
        GameObject player = PlayerSpawning.prepareLocalPlay(scene);
        check(player == null && scene.getAllGameObjectsFlat().size() == 1,
            "A spawner with no child and no placed player spawns nothing (and doesn't crash)");
    }

    private void testPressingPlaySpawnsPlayer() {
        Scene scene = sceneWithSpawner(150, 160);
        CollisionSystem cs = new CollisionSystem();
        EngineContext.initialize(cs, scene);
        GameLoop loop = GameLoopRunner.start(new Camera(200, 200), cs, scene, null, () -> {}, null, null);
        try {
            GameObject player = PlayerSpawning.findLocalPlayer(scene);
            check(player != null && countNamed(scene, "Hero") == 1 && player.getGameObject_XPos() == 150,
                "Pressing Play spawns the player at the spawner");
        } finally {
            GameLoopRunner.stop(loop, null);
        }
    }

    private void testSavedSceneKeepsDefinition() {
        try {
            File file = File.createTempFile("spawner", "_scene.json");
            file.deleteOnExit();
            sceneWithSpawner(410, 230).saveScene(file.getPath());
            String json = new String(Files.readAllBytes(file.toPath()));
            check(json.contains("\"Hero\""), "The definition is written into the scene file");
            Scene loaded = Scene.loadScene(file.getPath());
            GameObject player = loaded != null ? PlayerSpawning.prepareLocalPlay(loaded) : null;
            check(player != null && player.getGameObject_XPos() == 410
                    && player.GetComponent(UIColliderComponent.class) != null,
                "The definition is saved inside the scene file, so a loaded scene spawns its player");
        } catch (Exception e) {
            check(false, "Saved scene keeps the definition: " + e);
        }
    }

    // ==========================================
    // EDITOR
    // ==========================================

    private void testMakePlayerSpawnerCommand() {
        Scene scene = new Scene();
        GameObject hero = heroDefinition(40, 50);
        scene.Add_GameObjects(hero);
        EngineContext.initialize(new CollisionSystem(), scene);
        CommandManager commands = CommandManager.getInstance();
        commands.clear();
        try {
            MakePlayerSpawnerCommand cmd = new MakePlayerSpawnerCommand(scene, hero);
            commands.executeCommand(cmd);
            GameObject spawnObj = cmd.getSpawner();
            check(spawnObj != null && spawnObj.GetComponent(PlayerSpawner.class) != null
                    && spawnObj.getGameObject_XPos() == 40 && spawnObj.getGameObject_YPos() == 50
                    && scene.GetGameObjects().contains(spawnObj),
                "\"Make Player Spawner\" adds a spawner where the selected player stands");
            check(spawnObj != null && PlayerSpawning.findPlayerDefinition(spawnObj) == hero
                    && !scene.GetGameObjects().contains(hero) && hero.getParent() == spawnObj,
                "The selected object becomes the spawner's player definition");
            check(scene.getSelectedObject() == spawnObj, "The new spawner is selected");

            commands.undo();
            check(scene.GetGameObjects().contains(hero) && hero.getParent() == null
                    && hero.GetComponent(FollowParentTransform.class) == null
                    && countNamed(scene, "PlayerSpawner") == 0,
                "Undo puts the player back and removes the spawner");

            commands.redo();
            GameObject again = scene.findGameObject("PlayerSpawner");
            check(again != null && PlayerSpawning.findPlayerDefinition(again) == hero,
                "Redo makes the spawner again");
        } finally {
            commands.clear();
        }
    }

    // ==========================================
    // PREFABS
    // ==========================================

    private File writePlayerPrefab(String name, int width) throws java.io.IOException {
        GameObject hero = heroDefinition(0, 0);
        hero.Set_GameObjectName(name);
        hero.GetComponent(UIColliderComponent.class).width = width;
        hero.addChild(new GameObject(0, -20, name + "Label"));
        File file = File.createTempFile(name, Prefab.EXTENSION);
        file.deleteOnExit();
        Prefab.save(hero, file);
        return file;
    }

    private static Scene sceneWithPrefabSpawner(String prefabPath, boolean withChild, int x, int y) {
        Scene scene = withChild ? sceneWithSpawner(x, y) : new Scene();
        if (!withChild) {
            GameObject spawnObj = new GameObject(x, y, "Spawn");
            spawnObj.Add_Script(new PlayerSpawner());
            scene.Add_GameObjects(spawnObj);
        }
        spawnerOf(scene).GetComponent(PlayerSpawner.class).playerPrefab = prefabPath;
        return scene;
    }

    private void testPrefabRoundTrip() {
        try {
            File file = writePlayerPrefab("Knight", 40);
            GameObject a = Prefab.instantiate(file.getPath());
            GameObject b = Prefab.instantiate(file.getPath());
            check(a != null && b != null && a != b, "A prefab makes a new object each time");
            check(a != null && "Knight".equals(a.Get_GameObjectName())
                    && a.GetComponent(UIColliderComponent.class).width == 40 && a.getChildren().size() == 1,
                "A prefab keeps the object's scripts, field values and children");
        } catch (Exception e) {
            check(false, "Prefab round trip: " + e);
        }
    }

    private void testSpawnerUsesPrefabWithoutChild() {
        try {
            File prefab = writePlayerPrefab("Knight", 40);
            Scene scene = sceneWithPrefabSpawner(prefab.getPath(), false, 300, 220);
            GameObject player = PlayerSpawning.prepareLocalPlay(scene);
            check(player != null && "Knight".equals(player.Get_GameObjectName())
                    && player.getGameObject_XPos() == 300 && player.getGameObject_YPos() == 220,
                "A spawner with a prefab creates the player from it at the spawner");
            PlayerSpawning.prepareLocalPlay(scene);
            check(countNamed(scene, "Knight") == 1, "Preparing play again doesn't spawn a second prefab player");
        } catch (Exception e) {
            check(false, "Spawner uses prefab: " + e);
        }
    }

    private void testPrefabWinsOverChild() {
        try {
            File prefab = writePlayerPrefab("Knight", 40);
            Scene scene = sceneWithPrefabSpawner(prefab.getPath(), true, 90, 90);
            GameObject player = PlayerSpawning.prepareLocalPlay(scene);
            check(player != null && "Knight".equals(player.Get_GameObjectName()),
                "When a spawner has both, its prefab is the player definition");
            check(countNamed(scene, "Hero") == 0, "The unused child still leaves the scene during play");
        } catch (Exception e) {
            check(false, "Prefab wins over child: " + e);
        }
    }

    private void testMissingPrefabFallsBackToChild() {
        Scene scene = sceneWithPrefabSpawner("does/not/exist.prefab.json", true, 70, 60);
        GameObject player = PlayerSpawning.prepareLocalPlay(scene);
        check(player != null && "Hero".equals(player.Get_GameObjectName()) && player.getGameObject_XPos() == 70,
            "A prefab that can't be loaded falls back to the spawner's child");
    }

    // ==========================================
    // PREFAB DIALOGS AND MENUS
    // ==========================================

    private void testPrefabSaveDialog() {
        JFileChooser chooser = PrefabFileChooser.createSaveChooser("Hero");
        File dir = new File(engine.EngineSettings.prefabsDir).getAbsoluteFile();
        check(chooser.getDialogType() == JFileChooser.SAVE_DIALOG && "Save Prefab".equals(chooser.getDialogTitle()),
            "Save as Prefab opens a save dialog titled \"Save Prefab\"");
        check(chooser.getCurrentDirectory() != null && chooser.getCurrentDirectory().getAbsoluteFile().equals(dir),
            "The save dialog starts in the prefabs folder");
        check(chooser.getSelectedFile() != null && chooser.getSelectedFile().getName().equals("Hero" + Prefab.EXTENSION),
            "The save dialog suggests the object's name as the file name");
        checkPrefabFilter(chooser, "save");
    }

    private void testPrefabOpenDialog() {
        JFileChooser chooser = PrefabFileChooser.createOpenChooser();
        File dir = new File(engine.EngineSettings.prefabsDir).getAbsoluteFile();
        check(chooser.getDialogType() == JFileChooser.OPEN_DIALOG && "Select Prefab".equals(chooser.getDialogTitle()),
            "The spawner's Browse... opens a dialog titled \"Select Prefab\"");
        check(chooser.getCurrentDirectory() != null && chooser.getCurrentDirectory().getAbsoluteFile().equals(dir),
            "The open dialog starts in the prefabs folder");
        checkPrefabFilter(chooser, "open");
    }

    private void checkPrefabFilter(JFileChooser chooser, String which) {
        javax.swing.filechooser.FileFilter filter = chooser.getFileFilter();
        File tmp = new File(System.getProperty("java.io.tmpdir"));
        check(filter != null && "Prefab Files (*.prefab.json)".equals(filter.getDescription())
                && filter.accept(new File("Hero.prefab.json")) && filter.accept(tmp)
                && !filter.accept(new File("Level_scene.json")) && !filter.accept(new File("hero.png")),
            "The " + which + " dialog lists only prefab files (*.prefab.json) and folders");
    }

    private void testPrefabFileNames() {
        check(PrefabFileChooser.withPrefabExtension(new File("a/Hero")).getPath()
                .equals(new File("a/Hero.prefab.json").getPath())
            && PrefabFileChooser.withPrefabExtension(new File("a/Hero.json")).getPath()
                .equals(new File("a/Hero.prefab.json").getPath())
            && PrefabFileChooser.withPrefabExtension(new File("a/Hero.prefab.json")).getPath()
                .equals(new File("a/Hero.prefab.json").getPath()),
            "A typed name gets the .prefab.json extension, like scenes get _scene.json");
        File inDir = new File(engine.EngineSettings.prefabsDir, "Hero.prefab.json").getAbsoluteFile();
        File outside = new File(System.getProperty("java.io.tmpdir"), "Elsewhere.prefab.json").getAbsoluteFile();
        check("Hero.prefab.json".equals(PrefabFileChooser.toStoredPath(inDir)),
            "A prefab picked from the prefabs folder is stored by file name, so exported games find it");
        check(outside.getPath().equals(PrefabFileChooser.toStoredPath(outside)),
            "A prefab picked elsewhere is stored by its full path");
    }

    private void testPrefabMenusAndBrowseButton() {
        String main = read("src/main/Main.java");
        String editMenu = main.contains("JMenu editMenu") ? main.substring(main.indexOf("JMenu editMenu")) : "";
        check(editMenu.contains("\"Save as Prefab...\"") && main.contains("PrefabFileChooser.savePrefab("),
            "The Edit menu has \"Save as Prefab...\" for the selected object, using the prefab save dialog");
        String panel = read("src/main/ObjectPanel.java");
        check(panel.contains("\"Save as Prefab...\"") && panel.contains("Main.savePrefabAction()"),
            "The hierarchy's right-click menu keeps \"Save as Prefab...\" and uses the same action");
        check(panel.contains("\"Make Player Spawner\""), "The hierarchy menu also offers \"Make Player Spawner\"");
        String inspector = read("src/main/inspector/DynamicFieldPanel.java");
        check(inspector.contains("\"playerPrefab\"") && inspector.contains("PrefabFileChooser.choosePrefab("),
            "The spawner's prefab field has a Browse... button that opens the prefab dialog");
    }

    private static String read(String path) {
        try {
            return new String(Files.readAllBytes(new File(path).toPath()));
        } catch (java.io.IOException e) {
            return "";
        }
    }
}
