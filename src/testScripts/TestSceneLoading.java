package testScripts;

import java.awt.Graphics2D;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.PlayStopListener;
import engine.Scene;
import engine.SceneLoader;
import engine.ScriptObject;

/**
 * Loading a scene while the game plays: a script asks, and the game loop
 * swaps in the freshly loaded scene between two frames.
 * <p>
 * These run real game loop ticks ({@link GameLoopRunner#tick}).
 * </p>
 */
public class TestSceneLoading {

    private static final float DT = 1f / 60f;

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    private File dir;

    public void run() {
        results.add("=== TestSceneLoading ===");
        dir = new File(System.getProperty("java.io.tmpdir"), "scene_loading_" + System.nanoTime());
        dir.mkdirs();
        try {
            testNoRequestKeepsTheScene();
            testReloadReadsTheSceneFileAgain();
            testTheFrameThatAskedFinishesOnTheOldScene();
            testTheHostIsToldAboutTheNewScene();
            testTheOldScenesScriptsAreToldPlayStopped();
            testTheNewScenesScriptsAreToldPlayStartedBeforeItIsDrawn();
            testTheHostChoosesWhatAReloadReads();
            testLoadingAnotherScene();
            testAFailedLoadKeepsPlayingTheCurrentScene();
            testASceneWithoutAFileCannotBeReloaded();
            testStoppingPlayDropsAPendingLoad();
            testTheEditorReloadsTheCopyTakenAtPlay();
            testTheEditorShowsTheReloadedScene();
        } finally {
            SceneLoader.reset();
            File[] files = dir.listFiles();
            if (files != null) for (File f : files) f.delete();
            dir.delete();
        }
        results.add("TestSceneLoading: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() {
        return results;
    }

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

    /** Asks for a reload the first time it updates; counts its updates. */
    private static final class Reloader implements ScriptObject {
        boolean ask;
        int updates;
        @Override public void Update(GameObject parent) {
            updates++;
            if (ask) {
                ask = false;
                SceneLoader.requestReload();
            }
        }
        @Override public void Render(Graphics2D g2, GameObject parent) {}
        @Override public int getExecutionOrder() { return -10; }
    }

    /** Runs after the Reloader and notes which scene its update ran in. */
    private static final class Witness implements ScriptObject, PlayStopListener {
        int updates;
        boolean stopped;
        @Override public void Update(GameObject parent) { updates++; }
        @Override public void Render(Graphics2D g2, GameObject parent) {}
        @Override public void onPlayStopped() { stopped = true; }
        @Override public int getExecutionOrder() { return 10; }
    }

    /** Saves a scene with one object "Box" at (x, y) and loads it back as played. */
    private Scene savedScene(String name, int x, int y) {
        Scene s = new Scene();
        s.Add_GameObjects(new GameObject(x, y, "Box"));
        String path = new File(dir, name + "_scene.json").getPath();
        s.saveScene(path);
        Scene loaded = Scene.loadScene(path);
        loaded.setFilePath(path);
        return loaded;
    }

    private static final class Loop {
        final Camera camera = new Camera(320, 240);
        final CollisionSystem cs = new CollisionSystem();
        Scene scene;
        Loop(Scene scene) {
            this.scene = scene;
            EngineContext.initialize(cs, scene);
        }
        void tick() {
            scene = GameLoopRunner.tick(DT, camera, cs, scene, null);
        }
    }

    // ==========================================
    // TESTS
    // ==========================================

    private void testNoRequestKeepsTheScene() {
        SceneLoader.reset();
        Loop loop = new Loop(savedScene("still", 10, 10));
        Scene before = loop.scene;
        loop.tick();
        check(loop.scene == before, "A frame without a load request keeps playing the same scene");
    }

    private void testReloadReadsTheSceneFileAgain() {
        SceneLoader.reset();
        Loop loop = new Loop(savedScene("reload", 40, 50));
        Scene before = loop.scene;
        before.findGameObject("Box").setGameObject_XPos(300);
        check(SceneLoader.requestReload(), "A scene saved to a file can be reloaded");
        loop.tick();
        check(loop.scene != before, "After the frame, the game plays a newly loaded scene");
        GameObject box = loop.scene.findGameObject("Box");
        check(box != null && box.getGameObject_XPos() == 40 && box.getGameObject_YPos() == 50,
            "The reloaded scene is as the file has it, not as it was played");
        check(EngineContext.getActiveScene() == loop.scene, "The engine context points at the reloaded scene");
        check(before.getFilePath().equals(loop.scene.getFilePath()), "The reloaded scene keeps its file path");
        check(!SceneLoader.isLoadPending(), "The request is used up by the load");
        Scene reloaded = loop.scene;
        loop.tick();
        check(loop.scene == reloaded, "One request loads the scene once");
    }

    private void testTheFrameThatAskedFinishesOnTheOldScene() {
        SceneLoader.reset();
        Loop loop = new Loop(savedScene("midframe", 0, 0));
        Scene before = loop.scene;
        Reloader reloader = new Reloader();
        Witness witness = new Witness();
        before.findGameObject("Box").Add_Script(reloader);
        before.findGameObject("Box").Add_Script(witness);
        reloader.ask = true;
        loop.tick();
        check(loop.scene != before, "A script asking for a reload gets a new scene after its frame");
        check(witness.updates == 1, "Scripts later in the same frame still run on the old scene");
        loop.tick();
        check(reloader.updates == 1 && witness.updates == 1,
            "The old scene is not updated after the swap");
    }

    private void testTheHostIsToldAboutTheNewScene() {
        SceneLoader.reset();
        Loop loop = new Loop(savedScene("host", 0, 0));
        Scene[] told = new Scene[1];
        SceneLoader.setHost(scene -> told[0] = scene);
        SceneLoader.requestReload();
        loop.tick();
        check(told[0] != null && told[0] == loop.scene, "The host is told which scene to draw now");
        SceneLoader.reset();
    }

    private void testTheOldScenesScriptsAreToldPlayStopped() {
        SceneLoader.reset();
        Loop loop = new Loop(savedScene("stop", 0, 0));
        Witness witness = new Witness();
        loop.scene.findGameObject("Box").Add_Script(witness);
        SceneLoader.requestReload();
        loop.tick();
        check(witness.stopped, "The old scene's scripts are told play stopped, so they can clean up");
    }

    private void testTheNewScenesScriptsAreToldPlayStartedBeforeItIsDrawn() {
        SceneLoader.reset();
        Scene s = new Scene();
        GameObject box = new GameObject(0, 0, "Box");
        box.Add_Script(new PlayStartProbe());
        s.Add_GameObjects(box);
        String path = new File(dir, "start_scene.json").getPath();
        s.saveScene(path);
        Scene played = Scene.loadScene(path);
        played.setFilePath(path);
        Loop loop = new Loop(played);
        PlayStartProbe.startedScene = null;
        boolean[] toldBeforeDrawing = new boolean[1];
        SceneLoader.setHost(scene -> toldBeforeDrawing[0] = PlayStartProbe.startedScene == scene);
        SceneLoader.requestReload();
        loop.tick();
        check(PlayStartProbe.startedScene == loop.scene && loop.scene != played,
            "The new scene's scripts are told play started, with the new scene");
        check(toldBeforeDrawing[0], "They are told before the host is given the scene to draw");
        PlayStartProbe.startedScene = null;
        SceneLoader.reset();
    }

    private void testTheHostChoosesWhatAReloadReads() {
        SceneLoader.reset();
        Scene played = savedScene("played", 10, 10);
        Scene snapshot = savedScene("snapshot", 77, 88);
        Loop loop = new Loop(played);
        String playedPath = played.getFilePath();
        SceneLoader.setHost(new SceneLoader.Host() {
            @Override public void sceneLoaded(Scene scene) {}
            @Override public String reloadSource(Scene s) { return snapshot.getFilePath(); }
        });
        SceneLoader.requestReload();
        loop.tick();
        GameObject box = loop.scene.findGameObject("Box");
        check(box != null && box.getGameObject_XPos() == 77, "A reload reads the file the host names");
        check(playedPath.equals(loop.scene.getFilePath()),
            "A reload from the host's copy still belongs to the played scene's file");
        SceneLoader.reset();
    }

    private void testLoadingAnotherScene() {
        SceneLoader.reset();
        Scene next = savedScene("next", 123, 45);
        Loop loop = new Loop(savedScene("first", 0, 0));
        SceneLoader.requestLoad(next.getFilePath());
        loop.tick();
        GameObject box = loop.scene.findGameObject("Box");
        check(box != null && box.getGameObject_XPos() == 123 && next.getFilePath().equals(loop.scene.getFilePath()),
            "Loading another scene file switches the game to it");
    }

    private void testAFailedLoadKeepsPlayingTheCurrentScene() {
        SceneLoader.reset();
        Loop loop = new Loop(savedScene("keep", 0, 0));
        Scene before = loop.scene;
        SceneLoader.requestLoad(new File(dir, "missing_scene.json").getPath());
        loop.tick();
        check(loop.scene == before && EngineContext.getActiveScene() == before,
            "A scene that fails to load leaves the current one playing");
        check(!SceneLoader.isLoadPending(), "A failed load is not retried every frame");
    }

    private void testASceneWithoutAFileCannotBeReloaded() {
        SceneLoader.reset();
        Scene unsaved = new Scene();
        Loop loop = new Loop(unsaved);
        check(!SceneLoader.requestReload() && !SceneLoader.isLoadPending(),
            "A scene that was never saved can't be reloaded, and says so");
        loop.tick();
        check(loop.scene == unsaved, "The unsaved scene keeps playing");
    }

    private void testStoppingPlayDropsAPendingLoad() {
        SceneLoader.reset();
        Loop loop = new Loop(savedScene("dropped", 0, 0));
        Scene before = loop.scene;
        SceneLoader.requestReload();
        GameLoopRunner.stop(null, null);
        check(!SceneLoader.isLoadPending(), "Stopping play drops a load that had not happened yet");
        loop.tick();
        check(loop.scene == before, "Nothing is loaded after play stopped");
    }

    // ==========================================
    // THE EDITOR'S GAME TAB
    // ==========================================

    private void testTheEditorReloadsTheCopyTakenAtPlay() {
        Scene atPlay = savedScene("copy_at_play", 5, 6);
        Scene played = savedScene("edited", 99, 99);
        main.EditorPlayHost host = new main.EditorPlayHost(atPlay.getFilePath(), s -> {}, s -> {});
        check(atPlay.getFilePath().equals(host.reloadSource(played)),
            "R in the editor reloads the scene as it was when Play was pressed (unsaved edits too)");
        main.EditorPlayHost noCopy = new main.EditorPlayHost(
            new File(dir, "no_copy_scene.json").getPath(), s -> {}, s -> {});
        check(played.getFilePath().equals(noCopy.reloadSource(played)),
            "Without that copy, the editor reloads the scene's own file");
    }

    private void testTheEditorShowsTheReloadedScene() {
        Scene[] active = new Scene[1];
        Scene[] refreshed = new Scene[1];
        boolean[] onSwingThread = new boolean[1];
        main.EditorPlayHost host = new main.EditorPlayHost("unused_scene.json",
            s -> active[0] = s,
            s -> { refreshed[0] = s; onSwingThread[0] = javax.swing.SwingUtilities.isEventDispatchThread(); });
        Scene loaded = new Scene();
        host.sceneLoaded(loaded);
        check(active[0] == loaded, "The editor's game tab draws the reloaded scene from the next frame");
        try {
            javax.swing.SwingUtilities.invokeAndWait(() -> {});
        } catch (Exception e) {
            check(false, "Waiting for the Swing thread failed: " + e);
        }
        check(refreshed[0] == loaded && onSwingThread[0],
            "The hierarchy and inspector are refreshed for it on the Swing thread");
    }
}
