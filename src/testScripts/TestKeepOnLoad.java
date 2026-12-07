package testScripts;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.PlayStartListener;
import engine.PlayStopListener;
import engine.Scene;
import engine.SceneLoadListener;
import engine.SceneLoader;
import engine.ScriptObject;

/**
 * Objects marked "keep on load" survive a scene load, like Unity's
 * {@code DontDestroyOnLoad}: the story's World and its UI ride along from
 * room scene to room scene.
 */
public class TestKeepOnLoad {

    private static final float DT = 1f / 60f;

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;
    private File dir;

    public void run() {
        results.add("=== TestKeepOnLoad ===");
        dir = new File(System.getProperty("java.io.tmpdir"), "keep_on_load_" + System.nanoTime());
        dir.mkdirs();
        try {
            testAKeptObjectIsCarriedIntoTheLoadedScene();
            testItsChildrenComeWithIt();
            testUnmarkedObjectsStayBehind();
            testTheLoadedCopyOfAKeptObjectIsDropped();
            testASameNamedObjectThatIsNotKeptStays();
            testKeptScriptsAreNotToldPlayStoppedOrStarted();
            testSceneLoadListenersHearTheNewScene();
            testAReloadCarriesKeptObjectsToo();
            testKeptObjectsKeepUpdatingAfterTheLoad();
            testScriptsCanMarkAnObject();
            testAChildCannotBeKeptAlone();
            testKeepOnLoadIsSavedAndOldScenesDefaultToFalse();
            testTheEditorToggleCanBeUndone();
        } finally {
            SceneLoader.reset();
            File[] files = dir.listFiles();
            if (files != null) for (File f : files) f.delete();
            dir.delete();
        }
        results.add("TestKeepOnLoad: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() { return results; }

    private void check(boolean condition, String label) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label); failed++; }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    /** Counts what it is told and how often it updates. */
    private static final class Probe implements ScriptObject, PlayStartListener, PlayStopListener, SceneLoadListener {
        int updates, started, stopped;
        final List<Scene> loadedScenes = new ArrayList<>();
        @Override public void Update(GameObject parent) { updates++; }
        @Override public void onPlayStarted(Scene scene) { started++; }
        @Override public void onPlayStopped() { stopped++; }
        @Override public void onSceneLoaded(Scene scene) { loadedScenes.add(scene); }
    }

    /** Writes a scene file holding the given top-level objects and returns its path. */
    private String sceneFile(String name, GameObject... objects) {
        Scene s = new Scene();
        for (GameObject o : objects) s.Add_GameObjects(o);
        String path = new File(dir, name + "_scene.json").getPath();
        s.saveScene(path);
        return path;
    }

    private static GameObject kept(String name) {
        GameObject o = new GameObject(0, 0, name);
        o.setKeepOnLoad(true);
        return o;
    }

    private static final class Loop {
        final Camera camera = new Camera(320, 240);
        final CollisionSystem cs = new CollisionSystem();
        Scene scene;
        Loop(Scene scene) {
            this.scene = scene;
            EngineContext.initialize(cs, scene);
        }
        void tick() { scene = GameLoopRunner.tick(DT, camera, cs, scene, null); }
    }

    private static Scene sceneWith(GameObject... objects) {
        Scene s = new Scene();
        for (GameObject o : objects) s.Add_GameObjects(o);
        return s;
    }

    private static int countNamed(Scene s, String name) {
        int n = 0;
        for (GameObject o : s.GetGameObjects()) if (name.equals(o.Get_GameObjectName())) n++;
        return n;
    }

    // ==========================================
    // TESTS
    // ==========================================

    private void testAKeptObjectIsCarriedIntoTheLoadedScene() {
        SceneLoader.reset();
        GameObject hub = kept("Hub");
        Loop loop = new Loop(sceneWith(hub));
        SceneLoader.requestLoad(sceneFile("room_a", new GameObject(5, 5, "Table")));
        loop.tick();
        check(loop.scene.findGameObject("Table") != null, "The room scene is loaded");
        check(loop.scene.GetGameObjects().contains(hub),
            "The kept object is in the loaded scene, as the same object");
        check(EngineContext.getActiveScene() == loop.scene, "The engine plays the loaded scene");
    }

    private void testItsChildrenComeWithIt() {
        SceneLoader.reset();
        GameObject hub = kept("Hub");
        Scene start = sceneWith(hub);
        GameObject log = new GameObject(0, 0, "Log");
        start.Add_GameObjects(log, hub);
        Loop loop = new Loop(start);
        SceneLoader.requestLoad(sceneFile("room_b", new GameObject(0, 0, "Table")));
        loop.tick();
        check(loop.scene.getAllGameObjectsFlat().contains(log), "A kept object's children come with it");
        check(log.getParent() == hub, "They stay its children");
    }

    private void testUnmarkedObjectsStayBehind() {
        SceneLoader.reset();
        GameObject rock = new GameObject(0, 0, "Rock");
        Loop loop = new Loop(sceneWith(kept("Hub"), rock));
        SceneLoader.requestLoad(sceneFile("room_c", new GameObject(0, 0, "Table")));
        loop.tick();
        check(!loop.scene.getAllGameObjectsFlat().contains(rock), "Objects that are not kept are left behind");
    }

    private void testTheLoadedCopyOfAKeptObjectIsDropped() {
        SceneLoader.reset();
        GameObject hub = kept("Hub");
        Loop loop = new Loop(sceneWith(hub));
        SceneLoader.requestLoad(sceneFile("room_d", kept("Hub"), new GameObject(0, 0, "Table")));
        loop.tick();
        check(countNamed(loop.scene, "Hub") == 1, "Only one Hub is left after the load");
        check(loop.scene.GetGameObjects().contains(hub), "The kept Hub wins over the copy in the room's file");
        check(loop.scene.findGameObject("Table") != null, "The rest of the room is loaded");
    }

    private void testASameNamedObjectThatIsNotKeptStays() {
        SceneLoader.reset();
        GameObject hub = kept("Hub");
        Loop loop = new Loop(sceneWith(hub));
        SceneLoader.requestLoad(sceneFile("room_e", new GameObject(0, 0, "Hub")));
        loop.tick();
        check(countNamed(loop.scene, "Hub") == 2,
            "An object of the same name that is not marked keep-on-load is not dropped");
        check(hub.Get_GameObjectName().equals("Hub"), "The kept object keeps its name");
    }

    private void testKeptScriptsAreNotToldPlayStoppedOrStarted() {
        SceneLoader.reset();
        GameObject hub = kept("Hub");
        Probe probe = new Probe();
        hub.Add_Script(probe);
        Loop loop = new Loop(sceneWith(hub));
        SceneLoader.requestLoad(sceneFile("room_f", new GameObject(0, 0, "Table")));
        loop.tick();
        check(probe.stopped == 0, "A kept script is not told play stopped");
        check(probe.started == 0, "A kept script is not told play started again");
    }

    private void testSceneLoadListenersHearTheNewScene() {
        SceneLoader.reset();
        GameObject hub = kept("Hub");
        Probe probe = new Probe();
        hub.Add_Script(probe);
        Loop loop = new Loop(sceneWith(hub));
        SceneLoader.requestLoad(sceneFile("room_g", new GameObject(0, 0, "Table")));
        loop.tick();
        check(probe.loadedScenes.size() == 1 && probe.loadedScenes.get(0) == loop.scene,
            "A kept script hears which scene was loaded");
    }

    private void testAReloadCarriesKeptObjectsToo() {
        SceneLoader.reset();
        GameObject hub = kept("Hub");
        Scene start = Scene.loadScene(sceneFile("room_h", new GameObject(0, 0, "Table")));
        start.GetGameObjects().add(hub);
        start.invalidateFlatListCache();
        Loop loop = new Loop(start);
        SceneLoader.requestReload();
        loop.tick();
        check(loop.scene != start && loop.scene.GetGameObjects().contains(hub),
            "Reloading the room keeps the kept objects");
    }

    private void testKeptObjectsKeepUpdatingAfterTheLoad() {
        SceneLoader.reset();
        GameObject hub = kept("Hub");
        Probe probe = new Probe();
        hub.Add_Script(probe);
        Loop loop = new Loop(sceneWith(hub));
        SceneLoader.requestLoad(sceneFile("room_i", new GameObject(0, 0, "Table")));
        loop.tick();
        int before = probe.updates;
        loop.tick();
        check(probe.updates == before + 1, "A kept object keeps updating in the new scene");
    }

    private void testScriptsCanMarkAnObject() {
        SceneLoader.reset();
        GameObject music = new GameObject(0, 0, "Music");
        check(SceneLoader.keepOnLoad(music), "A script can mark a top-level object keep-on-load");
        check(music.isKeepOnLoad(), "The object is marked");
        Loop loop = new Loop(sceneWith(music));
        SceneLoader.requestLoad(sceneFile("room_j", new GameObject(0, 0, "Table")));
        loop.tick();
        check(loop.scene.GetGameObjects().contains(music), "It survives the load");
    }

    private void testAChildCannotBeKeptAlone() {
        SceneLoader.reset();
        GameObject parent = new GameObject(0, 0, "Parent");
        Scene s = sceneWith(parent);
        GameObject child = new GameObject(0, 0, "Child");
        s.Add_GameObjects(child, parent);
        check(!SceneLoader.keepOnLoad(child), "Only top-level objects can be kept");
        check(!child.isKeepOnLoad(), "The child is not marked");
    }

    private void testKeepOnLoadIsSavedAndOldScenesDefaultToFalse() {
        String path = sceneFile("saved", kept("Hub"), new GameObject(0, 0, "Table"));
        Scene loaded = Scene.loadScene(path);
        check(loaded.findGameObject("Hub").isKeepOnLoad(), "keep-on-load is saved in the scene file");
        check(!loaded.findGameObject("Table").isKeepOnLoad(), "Objects are not kept by default");
        try {
            File old = new File(dir, "old_scene.json");
            java.nio.file.Files.writeString(old.toPath(), java.nio.file.Files.readString(new File(path).toPath())
                .replaceAll("\"keepOnLoad\":\\s*(true|false),?", ""));
            check(!java.nio.file.Files.readString(old.toPath()).contains("keepOnLoad"), "The old-style file has no keepOnLoad");
            Scene oldScene = Scene.loadScene(old.getPath());
            check(oldScene != null && !oldScene.findGameObject("Hub").isKeepOnLoad(),
                "A scene file from before keep-on-load still loads, with nothing kept");
        } catch (java.io.IOException e) {
            check(false, "Could not write the old-style scene: " + e);
        }
    }

    private void testTheEditorToggleCanBeUndone() {
        GameObject hub = new GameObject(0, 0, "Hub");
        engine.commands.SetKeepOnLoadCommand cmd = new engine.commands.SetKeepOnLoadCommand(hub, true);
        cmd.execute();
        check(hub.isKeepOnLoad(), "The inspector's Keep on Load toggle marks the object");
        cmd.undo();
        check(!hub.isKeepOnLoad(), "Undo clears it again");
    }
}
