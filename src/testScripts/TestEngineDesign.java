package testScripts;

import engine.EngineContext;
import engine.EngineLog;
import engine.EngineSettings;
import engine.GameLoop;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.PlayStopListener;
import engine.Scene;
import engine.ScreenSpaceRenderer;
import engine.ScriptHooks;
import engine.ScriptObject;
import engine.GameConfig;
import engine.net.MovementValidator;
import engine.net.NetworkIdentity;
import engine.net.PacketBuffer;
import engine.net.ServerNetworkManager;
import engine.net.ServerReplicated;
import engine.particles.ParticleSimulator;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

/**
 * Checks that the engine follows its intended architecture:
 * <ul>
 *   <li>engine/ and components/ build without the editor (no main.* references)</li>
 *   <li>the editor, server and engine are not hardwired to any game's scripts</li>
 *   <li>Pause freezes the game instead of ending it</li>
 *   <li>hot-reload compiles both userScripts and playerScripts</li>
 *   <li>update and render never touch the scene at the same time</li>
 *   <li>the server validates client movement and keeps sub-pixel positions</li>
 *   <li>new server-side players copy their components from the scene's player template</li>
 * </ul>
 */
public class TestEngineDesign {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestEngineDesign ===");

        testNoStrayFiles();
        testEngineHasNoEditorReferences();
        testNoGameSpecificReferences();
        testEngineLogSink();
        testEngineSettingsStandalone();
        testScriptSourcesIncludePlayerScripts();
        testPauseFreezesTicks();
        testPausedLoopKeepsFrameRate();
        testScriptHooks();
        testDebugStateDefault();
        testSceneLockBlocksTick();
        testSceneLockBlocksRender();
        testMovementValidator();
        testServerKeepsSubPixelPositions();
        testServerClampsTeleports();
        testServerPlayerUsesTemplate();
        testRenderThreadDefaults();
        testAutoThreadsIsDefault();
        testCalibrationChoosesFaster();
        testCalibrationIsShortAndBounded();
        testCalibrationKeepsSingleThreadWhenFaster();
        testNoMeasuringDuringFrames();
        testCalibratesOncePerPlay();
        testCalibratesWhenSceneLoadsDuringPlay();
        testRecalibrateIsExplicit();
        testFixedThreadCountSkipsCalibration();
        testParallelRenderKeepsLayerOrder();
        testParallelRenderCallsEachScriptOnce();
        testLargeObjectsAreNotCulled();
        testGameViewsRenderOnSeveralThreads();
        testBatcherKeepsDrawOrder();
        testInspectorAnnotations();
        testExecutionOrderWithinObject();
        testGlobalTimeIsShared();
        testClientAppliesServerTime();
        testShellScriptsWorkOnWindows();
        testExportedGamePlaysItsOwnScene();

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
    // SOURCE LAYOUT
    // ==========================================

    private void testNoStrayFiles() {
        check(!new File("src/engine/DebugOver").exists(),
            "No stray src/engine/DebugOver copy of DebugOverlay.java");
    }

    /** main.SomeClass, either imported or fully qualified. */
    private static final Pattern EDITOR_REF = Pattern.compile("\\bmain\\.[A-Z]");

    private void testEngineHasNoEditorReferences() {
        List<String> offenders = new ArrayList<>();
        scanSources(new File("src/engine"), EDITOR_REF, offenders);
        scanSources(new File("src/components"), EDITOR_REF, offenders);
        check(offenders.isEmpty(),
            "engine/ and components/ have no main.* references" + describe(offenders));
    }

    /** A class in the bundled game (userScripts.Foo) or its class names as strings. */
    private static final Pattern GAME_REF = Pattern.compile(
        "\\buserScripts\\.[A-Z]|\"(EnemyAI|HealthSystem|InventorySystem|SurvivalHUDScript)\"");

    private void testNoGameSpecificReferences() {
        List<String> offenders = new ArrayList<>();
        scanSources(new File("src/engine"), GAME_REF, offenders);
        scanSources(new File("src/components"), GAME_REF, offenders);
        scanSources(new File("src/main"), GAME_REF, offenders);
        check(offenders.isEmpty(),
            "engine/, components/ and main/ don't reference the bundled game's scripts" + describe(offenders));
    }

    /** Collects "file:line" for code lines (not comments) that match the pattern. */
    private void scanSources(File dir, Pattern pattern, List<String> offenders) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                scanSources(f, pattern, offenders);
            } else if (f.getName().endsWith(".java")) {
                try {
                    List<String> lines = Files.readAllLines(f.toPath());
                    boolean inBlockComment = false;
                    for (int i = 0; i < lines.size(); i++) {
                        String line = lines.get(i).trim();
                        if (inBlockComment) {
                            if (line.contains("*/")) inBlockComment = false;
                            continue;
                        }
                        if (line.startsWith("/*")) {
                            if (!line.contains("*/")) inBlockComment = true;
                            continue;
                        }
                        if (line.startsWith("*") || line.startsWith("//")) continue;
                        int lineComment = line.indexOf("//");
                        String code = lineComment >= 0 ? line.substring(0, lineComment) : line;
                        if (pattern.matcher(code).find()) {
                            offenders.add(f.getPath() + ":" + (i + 1));
                        }
                    }
                } catch (IOException e) {
                    offenders.add(f.getPath() + " (unreadable)");
                }
            }
        }
    }

    private static String describe(List<String> offenders) {
        if (offenders.isEmpty()) return "";
        int shown = Math.min(5, offenders.size());
        return " (found " + offenders.size() + ", e.g. " + String.join(", ", offenders.subList(0, shown)) + ")";
    }

    // ==========================================
    // ENGINE SERVICES THAT REPLACE EDITOR CLASSES
    // ==========================================

    private void testEngineLogSink() {
        List<String> captured = new ArrayList<>();
        EngineLog.setSink(captured::add);
        try {
            EngineLog.info("hello log");
            check(captured.size() == 1 && "hello log".equals(captured.get(0)),
                "EngineLog.info goes to the installed sink");
        } finally {
            EngineLog.setSink(null);
        }
    }

    private void testEngineSettingsStandalone() {
        String oldTextures = EngineSettings.texturesDir;
        String oldAudio = EngineSettings.audioDir;
        try {
            EngineSettings.configureForStandalone("/tmp/game/assets/");
            check("/tmp/game/assets/textures/".equals(EngineSettings.texturesDir),
                "EngineSettings.configureForStandalone sets the textures folder");
            check("/tmp/game/assets/audio/".equals(EngineSettings.audioDir),
                "EngineSettings.configureForStandalone sets the audio folder");
        } finally {
            EngineSettings.texturesDir = oldTextures;
            EngineSettings.audioDir = oldAudio;
        }
    }

    // ==========================================
    // HOT-RELOAD SOURCES
    // ==========================================

    private void testScriptSourcesIncludePlayerScripts() {
        try {
            File root = Files.createTempDirectory("scriptsrc").toFile();
            File user = new File(root, "src/userScripts/UserA.java");
            File player = new File(root, "src/playerScripts/PlayerB.java");
            user.getParentFile().mkdirs();
            player.getParentFile().mkdirs();
            try (FileWriter w = new FileWriter(user)) { w.write("package userScripts;"); }
            try (FileWriter w = new FileWriter(player)) { w.write("package playerScripts;"); }

            List<File> found = main.inspector.ScriptCompiler.findScriptSources(root);
            boolean hasUser = false, hasPlayer = false;
            for (File f : found) {
                if (f.getName().equals("UserA.java")) hasUser = true;
                if (f.getName().equals("PlayerB.java")) hasPlayer = true;
            }
            check(hasUser, "Hot-reload finds scripts in src/userScripts");
            check(hasPlayer, "Hot-reload finds scripts in src/playerScripts");

            user.delete(); player.delete();
            user.getParentFile().delete(); player.getParentFile().delete();
            new File(root, "src").delete(); root.delete();
        } catch (IOException e) {
            check(false, "Hot-reload source scan setup: " + e.getMessage());
        }
    }

    // ==========================================
    // PAUSE / RESUME
    // ==========================================

    /** The frame rate (and the FPS counter that counts it) stays at the tick rate while paused. */
    private void testPausedLoopKeepsFrameRate() {
        GameLoop loop = new GameLoop(dt -> {});
        loop.setProfilingEnabled(false);
        AtomicInteger renders = new AtomicInteger();
        loop.start(renders::incrementAndGet);
        try {
            sleep(300);
            int playingStart = renders.get();
            sleep(1000);
            int playing = renders.get() - playingStart;
            GameLoopRunner.setPaused(loop, true);
            sleep(300);
            int pausedStart = renders.get();
            sleep(1000);
            int paused = renders.get() - pausedStart;
            check(playing >= 50, "Loop draws about 60 frames a second while playing (" + playing + ")");
            check(paused >= 50, "Loop still draws about 60 frames a second while paused (" + paused + ")");
            check(loop.getFps() >= 50, "GameLoop.getFps() reports about 60 while paused (" + loop.getFps() + ")");
        } finally {
            loop.stop();
            ParticleSimulator.setPaused(false);
        }
    }

    private void testPauseFreezesTicks() {
        AtomicInteger ticks = new AtomicInteger();
        GameLoop loop = new GameLoop(dt -> ticks.incrementAndGet());
        loop.setProfilingEnabled(false);
        AtomicInteger renders = new AtomicInteger();
        loop.start(renders::incrementAndGet);
        try {
            sleep(150);
            check(ticks.get() > 0, "Game loop ticks before pausing");

            GameLoopRunner.setPaused(loop, true);
            check(loop.isPaused(), "GameLoop reports paused");
            check(ParticleSimulator.isPaused(), "Particles pause with the game");
            sleep(50);
            int frozen = ticks.get();
            int rendersAtPause = renders.get();
            sleep(200);
            check(ticks.get() == frozen, "No ticks run while paused (was " + frozen + ", now " + ticks.get() + ")");
            check(loop.isRunning(), "Game loop thread stays alive while paused");
            check(renders.get() > rendersAtPause, "Frames keep rendering while paused");

            GameLoopRunner.setPaused(loop, false);
            check(!loop.isPaused() && !ParticleSimulator.isPaused(), "Resume clears the paused state");
            sleep(150);
            check(ticks.get() > frozen, "Ticks continue after resuming");
            check(ticks.get() - frozen < 30,
                "Resuming doesn't replay the paused time (" + (ticks.get() - frozen) + " ticks in 150 ms)");
        } finally {
            loop.stop();
            ParticleSimulator.setPaused(false);
        }
    }

    // ==========================================
    // GAME HOOKS (replace hardwired survival-game calls)
    // ==========================================

    private static class HudProbe implements ScriptObject, ScreenSpaceRenderer, PlayStopListener {
        int hudCalls = 0;
        int stopCalls = 0;
        int lastW = 0;
        @Override public void Update(GameObject parent) {}
        @Override public void renderScreenSpace(Scene scene, Graphics2D g2, int x, int y, int w, int h) {
            hudCalls++;
            lastW = w;
        }
        @Override public void onPlayStopped() { stopCalls++; }
    }

    private void testScriptHooks() {
        Scene scene = new Scene();
        GameObject parent = new GameObject(0, 0, "Root");
        GameObject child = new GameObject(0, 0, "Child");
        HudProbe probe = new HudProbe();
        child.Add_Script(probe);
        scene.Add_GameObjects(parent);
        scene.Add_GameObjects(child, parent);

        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        ScriptHooks.renderScreenSpace(scene, g2, 0, 0, 320, 180);
        check(probe.hudCalls == 1 && probe.lastW == 320,
            "ScriptHooks draws screen-space HUDs on nested objects");

        child.setActive(false);
        ScriptHooks.renderScreenSpace(scene, g2, 0, 0, 320, 180);
        check(probe.hudCalls == 1, "Inactive objects don't draw their HUD");
        g2.dispose();

        ScriptHooks.notifyPlayStopped(scene);
        check(probe.stopCalls == 1, "ScriptHooks tells scripts when play stops (even on inactive objects)");
    }

    private void testDebugStateDefault() {
        ScriptObject plain = new HudProbe();
        check(plain.debugState() == null, "ScriptObject.debugState() is null by default");
    }

    // ==========================================
    // UPDATE / RENDER LOCK
    // ==========================================

    private void testSceneLockBlocksTick() {
        ReentrantLock lock = EngineContext.getSceneLock();
        Scene scene = new Scene();
        engine.Camera camera = new engine.Camera(320, 180);
        CountDownLatch done = new CountDownLatch(1);
        lock.lock();
        try {
            Thread t = new Thread(() -> {
                GameLoopRunner.tick(1f / 60f, camera, new engine.CollisionSystem(), scene, null);
                done.countDown();
            });
            t.setDaemon(true);
            t.start();
            check(!await(done, 150), "A tick waits while the scene is locked for rendering");
        } finally {
            lock.unlock();
        }
        check(await(done, 1000), "The tick runs once the scene is unlocked");
    }

    private void testSceneLockBlocksRender() {
        ReentrantLock lock = EngineContext.getSceneLock();
        Scene scene = new Scene();
        scene.Add_GameObjects(new GameObject(0, 0, "Thing"));
        engine.Camera camera = new engine.Camera(320, 180);
        BufferedImage img = new BufferedImage(320, 180, BufferedImage.TYPE_INT_ARGB);
        CountDownLatch done = new CountDownLatch(1);
        lock.lock();
        try {
            Thread t = new Thread(() -> {
                Graphics2D g2 = img.createGraphics();
                engine.SceneRenderer.renderScene(g2, camera, scene, new ArrayList<>(), true);
                g2.dispose();
                done.countDown();
            });
            t.setDaemon(true);
            t.start();
            check(!await(done, 150), "Rendering waits while the scene is locked for an update");
        } finally {
            lock.unlock();
        }
        check(await(done, 1000), "Rendering runs once the scene is unlocked");
    }

    // ==========================================
    // SERVER MOVEMENT VALIDATION
    // ==========================================

    private void testMovementValidator() {
        float[] ok = MovementValidator.clampStep(10f, 10f, 13.5f, 14f, 10f);
        check(ok[0] == 13.5f && ok[1] == 14f, "A move within the limit is kept exactly, with fractions");

        float[] far = MovementValidator.clampStep(0f, 0f, 300f, 400f, 50f);
        check(Math.abs(far[0] - 30f) < 0.001f && Math.abs(far[1] - 40f) < 0.001f,
            "A move past the limit is shortened along its direction");

        float[] bad = MovementValidator.clampStep(5f, 6f, Float.NaN, Float.POSITIVE_INFINITY, 50f);
        check(bad[0] == 5f && bad[1] == 6f, "Invalid coordinates are ignored");
    }

    private Scene sceneWithNetworkedPlayer(int netId, int x, int y) {
        Scene scene = new Scene();
        GameObject p = new GameObject(x, y, "ClientPlayer_" + netId);
        NetworkIdentity id = new NetworkIdentity();
        id.netId = netId;
        p.Add_Script(id);
        scene.Add_GameObjects(p);
        return scene;
    }

    private void testServerKeepsSubPixelPositions() {
        ServerNetworkManager server = new ServerNetworkManager();
        Scene scene = sceneWithNetworkedPlayer(7, 100, 100);
        List<PacketBuffer.ClientInputData> inputs = new ArrayList<>();
        inputs.add(new PacketBuffer.ClientInputData(7, 100.4f, 101.6f, 0, 0, 0, 0));
        server.applyInputs(scene, inputs, 1f / 20f);

        float[] pos = server.getAuthoritativePosition(7);
        check(pos != null && pos[0] == 100.4f && pos[1] == 101.6f,
            "Server keeps the exact sub-pixel position a client sent");
        GameObject go = scene.GetGameObjects().get(0);
        check(go.getGameObject_XPos() == 100 && go.getGameObject_YPos() == 102,
            "The player's pixel position follows the exact position");
    }

    private void testServerClampsTeleports() {
        ServerNetworkManager server = new ServerNetworkManager();
        Scene scene = sceneWithNetworkedPlayer(8, 0, 0);
        float dt = 1f / 20f;
        float maxStep = GameConfig.maxPlayerStep(dt);
        List<PacketBuffer.ClientInputData> inputs = new ArrayList<>();
        inputs.add(new PacketBuffer.ClientInputData(8, 5000f, 0f, 0, 0, 0, 0));
        server.applyInputs(scene, inputs, dt);

        float[] pos = server.getAuthoritativePosition(8);
        check(pos != null && Math.abs(pos[0] - maxStep) < 0.01f && pos[1] == 0f,
            "Server limits a teleport to the max speed for one tick (moved "
                + (pos == null ? "null" : pos[0]) + ", limit " + maxStep + ")");
    }

    // ==========================================
    // SERVER-SIDE PLAYERS FROM THE SCENE TEMPLATE
    // ==========================================

    /** A component the server should copy onto new players. */
    public static class ReplicatedProbe implements ScriptObject, ServerReplicated {
        public int value = 1;
        @Override public void Update(GameObject parent) {}
    }

    /** A component that stays client-only. */
    public static class ClientOnlyProbe implements ScriptObject {
        @Override public void Update(GameObject parent) {}
    }

    private void testServerPlayerUsesTemplate() {
        GameObject template = new GameObject(0, 0, "Player");
        NetworkIdentity tid = new NetworkIdentity();
        tid.isLocalPlayer = true;
        template.Add_Script(tid);
        ReplicatedProbe rp = new ReplicatedProbe();
        rp.value = 42;
        template.Add_Script(rp);
        template.Add_Script(new ClientOnlyProbe());
        components.UIColliderComponent col = new components.UIColliderComponent();
        col.width = 37;
        template.Add_Script(col);

        ServerNetworkManager server = new ServerNetworkManager();
        server.setPlayerTemplate(template);
        Scene scene = new Scene();
        GameObject spawned = server.spawnPlayer(scene, 99);

        ReplicatedProbe copy = spawned.GetComponent(ReplicatedProbe.class);
        check(copy != null && copy.value == 42 && copy != rp,
            "New server player gets a copy of the template's replicated components");
        check(spawned.GetComponent(ClientOnlyProbe.class) == null,
            "New server player skips the template's client-only components");
        components.UIColliderComponent spawnedCol = spawned.GetComponent(components.UIColliderComponent.class);
        check(spawnedCol != null && spawnedCol.width == 37,
            "New server player copies the template's collider");
        NetworkIdentity sid = spawned.GetComponent(NetworkIdentity.class);
        check(sid != null && sid.netId == 99 && !sid.isLocalPlayer,
            "New server player has its own network identity");
    }

    // ==========================================
    // THREADED RENDERING DURING PLAY
    // ==========================================

    private void testAutoThreadsIsDefault() {
        boolean wasAuto = engine.ParallelRenderer.isAutoThreads();
        int oldThreads = engine.ParallelRenderer.getThreadCount();
        try {
            check(wasAuto, "Render threads are chosen automatically by default");
            engine.ParallelRenderer.setThreadCount(2);
            check(!engine.ParallelRenderer.isAutoThreads() && engine.ParallelRenderer.getThreadCount() == 2,
                "setThreadCount fixes the thread count and turns automatic choice off");
            engine.ParallelRenderer.setAutoThreads(true);
            check(engine.ParallelRenderer.isAutoThreads(), "setAutoThreads(true) turns automatic choice back on");
        } finally {
            engine.ParallelRenderer.setThreadCount(oldThreads);
            engine.ParallelRenderer.setAutoThreads(wasAuto);
        }
    }

    private static final long MS = 1_000_000L;

    private static long[] times(long... ms) {
        long[] out = new long[ms.length];
        for (int i = 0; i < ms.length; i++) out[i] = ms[i] * MS;
        return out;
    }

    private void testCalibrationChoosesFaster() {
        check(engine.ParallelRenderer.chooseThreads(times(8, 8, 9, 30), times(4, 4, 5, 4), 4) == 4,
            "Calibration picks 4 threads when their median frame time is clearly lower");
        check(engine.ParallelRenderer.chooseThreads(times(3, 3, 3, 3), times(5, 5, 4, 5), 4) == 1,
            "Calibration picks one thread when that is faster");
        check(engine.ParallelRenderer.chooseThreads(times(10, 10, 10, 10), times(9, 10, 10, 9), 4) == 1,
            "Calibration stays on one thread unless threads win by more than "
                + Math.round(engine.ParallelRenderer.CALIBRATION_MARGIN * 100) + "%");
    }

    private void testCalibrationIsShortAndBounded() {
        boolean wasAuto = engine.ParallelRenderer.isAutoThreads();
        int oldThreads = engine.ParallelRenderer.getThreadCount();
        engine.ParallelRenderer.setThreadCount(4);
        engine.ParallelRenderer.setAutoThreads(true);
        try {
            java.util.Map<Integer, Integer> calls = new java.util.HashMap<>();
            int chosen = engine.ParallelRenderer.calibrate(threads -> {
                calls.merge(threads, 1, Integer::sum);
                sleep(threads == 1 ? 3 : 1);
            });
            int perSide = engine.ParallelRenderer.CALIBRATION_WARMUP_FRAMES + engine.ParallelRenderer.CALIBRATION_FRAMES;
            check(calls.getOrDefault(1, 0) == perSide && calls.getOrDefault(4, 0) == perSide && calls.size() == 2,
                "Calibration draws a fixed " + perSide + " frames with one thread and with 4 (" + calls + ")");
            check(chosen == 4 && engine.ParallelRenderer.getAutoThreadCount() == 4,
                "Calibration keeps 4 threads when they are faster");

            long start = System.nanoTime();
            engine.ParallelRenderer.calibrate(threads -> sleep(100));
            long tookMs = (System.nanoTime() - start) / 1_000_000;
            check(tookMs <= engine.ParallelRenderer.CALIBRATION_TIME_LIMIT_MS + 250,
                "Calibration stops at its time limit even when frames are very slow (" + tookMs + " ms)");
        } finally {
            engine.ParallelRenderer.setThreadCount(oldThreads);
            engine.ParallelRenderer.setAutoThreads(wasAuto);
        }
    }

    private void testCalibrationKeepsSingleThreadWhenFaster() {
        boolean wasAuto = engine.ParallelRenderer.isAutoThreads();
        int oldThreads = engine.ParallelRenderer.getThreadCount();
        engine.ParallelRenderer.setThreadCount(4);
        engine.ParallelRenderer.setAutoThreads(true);
        try {
            int chosen = engine.ParallelRenderer.calibrate(threads -> sleep(threads == 1 ? 1 : 3));
            check(chosen == 1 && engine.ParallelRenderer.getAutoThreadCount() == 1,
                "Calibration keeps one thread when that is faster");
        } finally {
            engine.ParallelRenderer.setThreadCount(oldThreads);
            engine.ParallelRenderer.setAutoThreads(wasAuto);
        }
    }

    private void testNoMeasuringDuringFrames() {
        boolean wasAuto = engine.ParallelRenderer.isAutoThreads();
        int oldThreads = engine.ParallelRenderer.getThreadCount();
        engine.ParallelRenderer.setThreadCount(4);
        engine.ParallelRenderer.setAutoThreads(true);
        try {
            Scene scene = layeredScene(new ArrayList<>(), 0, 1);
            engine.ParallelRenderer.calibrate(threads -> sleep(threads == 1 ? 3 : 1));
            int calibrations = engine.ParallelRenderer.getCalibrationCount();
            boolean steady = true;
            for (int i = 0; i < 300; i++) {
                renderAuto(scene);
                if (engine.ParallelRenderer.getLastThreadsUsed() != 4) steady = false;
            }
            Scene other = layeredScene(new ArrayList<>(), 0, 1);
            for (int i = 0; i < 50; i++) renderAuto(other);
            check(engine.ParallelRenderer.getCalibrationCount() == calibrations,
                "Drawing frames never calibrates, even when a different scene is drawn");
            check(steady, "Every frame uses the calibrated thread count");
        } finally {
            engine.ParallelRenderer.setThreadCount(oldThreads);
            engine.ParallelRenderer.setAutoThreads(wasAuto);
        }
    }

    private void testCalibratesOncePerPlay() {
        Scene scene = layeredScene(new ArrayList<>(), 0, 1);
        engine.Camera camera = new engine.Camera(200, 200);
        engine.CollisionSystem cs = new engine.CollisionSystem();
        EngineContext.initialize(cs, scene);
        int before = engine.ParallelRenderer.getCalibrationCount();
        GameLoop loop = GameLoopRunner.start(camera, cs, scene, null, () -> {}, null, null);
        try {
            check(engine.ParallelRenderer.getCalibrationCount() == before + 1, "Starting play calibrates once");
            EngineContext.initialize(cs, scene);
            sleep(300);
            check(engine.ParallelRenderer.getCalibrationCount() == before + 1,
                "Playing (and re-announcing the same scene) doesn't calibrate again");
        } finally {
            GameLoopRunner.stop(loop, null);
        }
        Scene later = layeredScene(new ArrayList<>(), 0, 1);
        EngineContext.initialize(cs, later);
        check(engine.ParallelRenderer.getCalibrationCount() == before + 1,
            "Loading a scene while not playing (editing) doesn't calibrate");
    }

    private void testCalibratesWhenSceneLoadsDuringPlay() {
        Scene scene = layeredScene(new ArrayList<>(), 0, 1);
        engine.Camera camera = new engine.Camera(200, 200);
        engine.CollisionSystem cs = new engine.CollisionSystem();
        EngineContext.initialize(cs, scene);
        GameLoop loop = GameLoopRunner.start(camera, cs, scene, null, () -> {}, null, null);
        try {
            int before = engine.ParallelRenderer.getCalibrationCount();
            EngineContext.initialize(cs, layeredScene(new ArrayList<>(), 0, 1));
            check(engine.ParallelRenderer.getCalibrationCount() == before + 1,
                "Loading another scene during play (e.g. a scene switch) calibrates once");
        } finally {
            GameLoopRunner.stop(loop, null);
        }
    }

    private void testRecalibrateIsExplicit() {
        Scene scene = layeredScene(new ArrayList<>(), 0, 1);
        engine.Camera camera = new engine.Camera(200, 200);
        engine.CollisionSystem cs = new engine.CollisionSystem();
        EngineContext.initialize(cs, scene);
        GameLoop loop = GameLoopRunner.start(camera, cs, scene, null, () -> {}, null, null);
        try {
            int before = engine.ParallelRenderer.getCalibrationCount();
            engine.ParallelRenderer.recalibrate();
            check(engine.ParallelRenderer.getCalibrationCount() == before + 1,
                "ParallelRenderer.recalibrate() lets a game calibrate again when it chooses");
        } finally {
            GameLoopRunner.stop(loop, null);
        }
    }

    private void testFixedThreadCountSkipsCalibration() {
        boolean wasAuto = engine.ParallelRenderer.isAutoThreads();
        int oldThreads = engine.ParallelRenderer.getThreadCount();
        engine.ParallelRenderer.setThreadCount(2);
        try {
            AtomicInteger calls = new AtomicInteger();
            int chosen = engine.ParallelRenderer.calibrate(threads -> calls.incrementAndGet());
            check(calls.get() == 0 && chosen == 2, "With a fixed thread count, calibration draws nothing and keeps it");
        } finally {
            engine.ParallelRenderer.setThreadCount(oldThreads);
            engine.ParallelRenderer.setAutoThreads(wasAuto);
        }
    }

    private void renderAuto(Scene scene) {
        BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        engine.SceneRenderer.renderScene(g2, new engine.Camera(200, 200), scene, new ArrayList<>(), false, 200, 200);
        g2.dispose();
    }

    private void testRenderThreadDefaults() {
        int expected = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors(), 4));
        check(engine.ParallelRenderer.getDefaultThreadCount() == expected,
            "Render threads default to the CPU count, capped at 4 (expected " + expected
                + ", got " + engine.ParallelRenderer.getDefaultThreadCount() + ")");
        check(engine.ParallelRenderer.isParallelEnabled() == (expected > 1),
            "Threaded rendering is on by default on multi-core CPUs");
    }

    /** Fills a square with a color, through drawQuad (batched) or directly. */
    private static class Square implements ScriptObject {
        final java.awt.Color color; final int size; final boolean viaQuad;
        final AtomicInteger renders = new AtomicInteger();
        Square(java.awt.Color c, int size, boolean viaQuad) { this.color = c; this.size = size; this.viaQuad = viaQuad; }
        @Override public void Update(GameObject parent) {}
        @Override public void Render(Graphics2D g2, GameObject parent) {
            renders.incrementAndGet();
            if (viaQuad) {
                BufferedImage tex = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
                tex.setRGB(0, 0, color.getRGB());
                ScriptObject.drawQuad(g2, tex, parent.getGameObject_XPos(), parent.getGameObject_YPos(),
                    size, size, 0, 0, 1, 1);
            } else {
                g2.setColor(color);
                g2.fillRect(parent.getGameObject_XPos(), parent.getGameObject_YPos(), size, size);
            }
        }
    }

    /** Renders a scene through SceneRenderer with threading forced on, returns the image. */
    private BufferedImage renderThreaded(Scene scene, int threads) {
        int oldThreads = engine.ParallelRenderer.getThreadCount();
        boolean wasAuto = engine.ParallelRenderer.isAutoThreads();
        engine.ParallelRenderer.setThreadCount(threads);
        try {
            engine.Camera camera = new engine.Camera(200, 200);
            BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();
            engine.SceneRenderer.renderScene(g2, camera, scene, new ArrayList<>(), false, 200, 200);
            g2.dispose();
            return img;
        } finally {
            engine.ParallelRenderer.setThreadCount(oldThreads);
            engine.ParallelRenderer.setAutoThreads(wasAuto);
        }
    }

    /** Many small sprites on layer 0, then a big direct-drawn square on layer 1 over the middle. */
    private Scene layeredScene(List<Square> collect, int bottomLayer, int topLayer) {
        Scene scene = new Scene();
        for (int i = 0; i < 300; i++) {
            GameObject o = new GameObject((i * 7) % 190, (i * 13) % 190, "Sprite" + i);
            Square sq = new Square(java.awt.Color.RED, 10, true);
            collect.add(sq);
            o.Add_Script(sq);
            o.setRenderLayer(bottomLayer);
            scene.Add_GameObjects(o);
        }
        GameObject top = new GameObject(50, 50, "Cover");
        Square cover = new Square(java.awt.Color.BLUE, 100, false);
        collect.add(cover);
        top.Add_Script(cover);
        top.setRenderLayer(topLayer);
        scene.Add_GameObjects(top);
        return scene;
    }

    private void testParallelRenderKeepsLayerOrder() {
        List<Square> squares = new ArrayList<>();
        BufferedImage img = renderThreaded(layeredScene(squares, 0, 1), 4);
        check(engine.ParallelRenderer.getLastThreadsUsed() == 4,
            "A large frame drawn into an image really uses 4 threads (used "
                + engine.ParallelRenderer.getLastThreadsUsed() + ")");
        check((img.getRGB(100, 100) & 0xFFFFFF) == 0x0000FF,
            "Threaded rendering draws higher layers on top (got #"
                + Integer.toHexString(img.getRGB(100, 100) & 0xFFFFFF) + ")");
        boolean anyRed = false;
        for (int x = 0; x < 40 && !anyRed; x++) {
            for (int y = 0; y < 40; y++) {
                if ((img.getRGB(x, y) & 0xFFFFFF) == 0xFF0000) { anyRed = true; break; }
            }
        }
        check(anyRed, "Threaded rendering draws the batched sprites");

        BufferedImage single = renderThreaded(layeredScene(new ArrayList<>(), 0, 1), 1);
        boolean same = true;
        for (int x = 0; x < 200 && same; x += 3) {
            for (int y = 0; y < 200; y += 3) {
                if (single.getRGB(x, y) != img.getRGB(x, y)) { same = false; break; }
            }
        }
        check(same, "Threaded and single-threaded rendering produce the same image");
    }

    private void testParallelRenderCallsEachScriptOnce() {
        List<Square> squares = new ArrayList<>();
        renderThreaded(layeredScene(squares, 0, 1), 4);
        boolean allOnce = true;
        for (Square sq : squares) {
            if (sq.renders.get() != 1) { allOnce = false; break; }
        }
        check(allOnce, "Threaded rendering calls each script's Render exactly once per frame");
    }

    /**
     * The editor's Game Preview and the standalone player draw through
     * GameView, which draws into an image buffer of known size.
     */
    private void testGameViewsRenderOnSeveralThreads() {
        for (String path : new String[] {"src/main/GamePanel.java", "src/main/StandalonePlayer.java"}) {
            try {
                String src = new String(Files.readAllBytes(new File(path).toPath()));
                check(src.contains("gameView.renderFrame(") && !src.contains("SceneRenderer.renderScene("),
                    path + " draws its frames through GameView");
            } catch (java.io.IOException e) {
                check(false, "Could not read " + path);
            }
        }
        java.util.regex.Pattern call = java.util.regex.Pattern.compile("SceneRenderer\\.renderScene\\(([^;]*)\\);");
        for (String path : new String[] {"src/engine/GameView.java"}) {
            String src;
            try {
                src = new String(Files.readAllBytes(new File(path).toPath()));
            } catch (java.io.IOException e) {
                check(false, "Could not read " + path);
                continue;
            }
            java.util.regex.Matcher m = call.matcher(src);
            boolean found = false, allSized = true;
            while (m.find()) {
                found = true;
                if (m.group(1).split(",").length != 7) allSized = false;
            }
            check(found && allSized,
                path + " passes its buffer size to SceneRenderer so big frames can use several threads");
        }
    }

    private void testLargeObjectsAreNotCulled() {
        Scene scene = new Scene();
        GameObject big = new GameObject(-500, -500, "BigBackground");
        big.Add_Script(new Square(java.awt.Color.GREEN, 2000, false));
        scene.Add_GameObjects(big);
        BufferedImage img = renderThreaded(scene, 4);
        check((img.getRGB(100, 100) & 0xFFFFFF) == 0x00FF00,
            "Objects whose origin is off screen still draw (e.g. a large tilemap)");
    }

    private void testBatcherKeepsDrawOrder() {
        engine.SpriteBatcher batcher = engine.SpriteBatcher.getInstance();
        BufferedImage red = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        red.setRGB(0, 0, 0xFFFF0000);
        BufferedImage blue = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        blue.setRGB(0, 0, 0xFF0000FF);
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        batcher.begin();
        batcher.draw(blue, 0, 0, 10, 10, 0, 0, 1, 1);
        batcher.draw(red, 0, 0, 10, 10, 0, 0, 1, 1);
        batcher.draw(blue, 0, 0, 10, 10, 0, 0, 1, 1);
        batcher.flush(g2);
        g2.dispose();
        check((img.getRGB(5, 5) & 0xFFFFFF) == 0x0000FF,
            "SpriteBatcher draws quads in the order they were queued");

        java.util.concurrent.atomic.AtomicReference<engine.SpriteBatcher> other = new java.util.concurrent.atomic.AtomicReference<>();
        Thread t = new Thread(() -> other.set(engine.SpriteBatcher.getInstance()));
        t.start();
        try { t.join(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        check(other.get() != null && other.get() != batcher, "Each render thread has its own SpriteBatcher");
    }

    // ==========================================
    // INSPECTOR WIDGETS FROM ANNOTATIONS (not script names)
    // ==========================================

    /** A script with inspector annotations, as a game would write it. */
    public static class AnnotatedScript implements ScriptObject {
        @engine.InspectorOptions({"TOP_LEFT", "TOP_RIGHT"})
        public String anchor = "TOP_RIGHT";
        @engine.InspectorRange(min = 0f, max = 3f, step = 0.01f)
        public float hudScale = 1f;
        @Override public void Update(GameObject parent) { }
    }

    private void testInspectorAnnotations() {
        try {
            java.lang.reflect.Field anchor = AnnotatedScript.class.getField("anchor");
            engine.InspectorOptions opts = anchor.getAnnotation(engine.InspectorOptions.class);
            check(opts != null && java.util.Arrays.asList(opts.value()).contains("TOP_RIGHT"),
                "A String field with @InspectorOptions gets a dropdown");

            java.lang.reflect.Field scale = AnnotatedScript.class.getField("hudScale");
            engine.InspectorRange range = scale.getAnnotation(engine.InspectorRange.class);
            check(range != null && range.min() == 0f && range.max() == 3f && range.step() == 0.01f,
                "A float field with @InspectorRange gets a slider (0 to 3)");

            check(anchor.getAnnotation(engine.InspectorOptions.class).annotationType()
                    .getAnnotation(java.lang.annotation.Retention.class).value()
                    == java.lang.annotation.RetentionPolicy.RUNTIME,
                "Inspector annotations are visible at runtime");
        } catch (NoSuchFieldException e) {
            check(false, "Annotated inspector fields exist: " + e.getMessage());
        }
    }

    // ==========================================
    // EXECUTION ORDER
    // ==========================================

    private static class OrderedScript implements ScriptObject {
        final String name;
        final int order;
        final List<String> log;
        OrderedScript(String name, int order, List<String> log) { this.name = name; this.order = order; this.log = log; }
        @Override public void EarlyUpdate(GameObject parent) { log.add("early " + name); }
        @Override public void FixedUpdate(GameObject parent) { log.add("fixed " + name); }
        @Override public void Update(GameObject parent) { log.add("update " + name); }
        @Override public void LateUpdate(GameObject parent) { log.add("late " + name); }
        @Override public int getExecutionOrder() { return order; }
    }

    private void testExecutionOrderWithinObject() {
        List<String> log = new ArrayList<>();
        GameObject obj = new GameObject(0, 0, "Ordered");
        obj.Add_Script(new OrderedScript("c", 10, log));
        obj.Add_Script(new OrderedScript("b1", 0, log));
        obj.Add_Script(new OrderedScript("b2", 0, log));
        obj.runPhaseEarlyUpdate();
        obj.runCombinedPhases();
        List<String> expected = new ArrayList<>();
        for (String phase : new String[] {"early", "fixed", "update", "late"}) {
            for (String n : new String[] {"b1", "b2", "c"}) expected.add(phase + " " + n);
        }
        check(log.equals(expected), "Scripts on an object run by getExecutionOrder, ties in the order they were added " + log);

        log.clear();
        OrderedScript first = new OrderedScript("a", -5, log);
        obj.Add_Script(first);
        obj.runPhaseUpdate();
        check(log.equals(List.of("update a", "update b1", "update b2", "update c")),
            "A script added later still runs in its place " + log);

        log.clear();
        obj.Remove_Script(first);
        obj.runPhaseUpdate();
        check(log.equals(List.of("update b1", "update b2", "update c")), "A removed script stops running " + log);
        check(((OrderedScript) obj.getGameObjectScripts().get(0)).name.equals("c"),
            "Sorting for play leaves the saved script order alone");
    }

    // ==========================================
    // GLOBAL TIME SYNC
    // ==========================================

    /** A game clock, as a game's day/night or story-time script would provide. */
    public static class ClockScript implements ScriptObject, engine.ITimeProvider {
        public float time;
        @Override public float getTime() { return time; }
        @Override public void setTime(float t) { time = t; }
        @Override public void Update(GameObject parent) { }
    }

    private static Scene sceneWithNestedClock(ClockScript clock) {
        Scene scene = new Scene();
        GameObject root = new GameObject(0, 0, "Managers");
        GameObject child = new GameObject(0, 0, "Clock");
        child.Add_Script(clock);
        root.addChild(child);
        scene.Add_GameObjects(root);
        return scene;
    }

    private void testGlobalTimeIsShared() {
        ClockScript server = new ClockScript();
        ClockScript client = new ClockScript();
        Scene serverScene = sceneWithNestedClock(server);
        Scene clientScene = sceneWithNestedClock(client);
        boolean same = true;
        for (float t : new float[] {0f, 1f, 123.5f, 2299f}) {
            server.time = t;
            Float time = ScriptHooks.getGlobalTime(serverScene);
            if (time == null) { same = false; continue; }
            ScriptHooks.setGlobalTime(clientScene, time);
            same &= Math.abs(client.time - t) < 0.05f;
        }
        check(same, "The server's game time, found on a nested object, sets the client's clock to the same time");
        check(ScriptHooks.getGlobalTime(new Scene()) == null, "A scene without a clock has no global time");
    }

    private void testClientAppliesServerTime() {
        ClockScript clock = new ClockScript();
        Scene scene = sceneWithNestedClock(clock);
        final float time = 1234.5f;

        try (java.net.DatagramSocket socket = new java.net.DatagramSocket(0, java.net.InetAddress.getLoopbackAddress())) {
            Thread t = new Thread(() -> {
                try {
                    java.net.DatagramPacket p = new java.net.DatagramPacket(new byte[64], 64);
                    socket.receive(p);
                    for (byte[] reply : new byte[][] {
                            PacketBuffer.encodeJoinAck(7).toByteArray(), PacketBuffer.encodeGlobalState(time).toByteArray()}) {
                        socket.send(new java.net.DatagramPacket(reply, reply.length, p.getSocketAddress()));
                    }
                } catch (IOException ignored) {
                    // closed by the test
                }
            }, "FakeTimeServer");
            t.setDaemon(true);
            t.start();
            engine.net.ClientNetworkManager client = new engine.net.ClientNetworkManager();
            boolean joined = client.connect("127.0.0.1", socket.getLocalPort());
            for (int i = 0; i < 100 && !client.hasServerDayNightTime(); i++) sleep(10);
            client.applyServerTimeToScene(scene);
            check(joined && Math.abs(clock.time - time) < 0.05f,
                "A client follows the server's game time (" + clock.time + ")");
            clock.time = 50f;
            client.applyServerTimeToScene(scene);
            check(clock.time == 50f, "Each time update is applied once");
            client.disconnect();
        } catch (IOException e) {
            check(false, "Client game time: " + e);
        }
    }

    // ==========================================
    // SHELL SCRIPTS
    // ==========================================

    private void testShellScriptsWorkOnWindows() {
        List<String> hits = new ArrayList<>();
        Pattern fixedSeparator = Pattern.compile("(build/classes|CLASSES_DIR\\}?):");
        for (String name : new String[] {"build.sh", "run.sh", "run_server.sh", "run_client.sh", "export_game.sh"}) {
            try {
                if (fixedSeparator.matcher(Files.readString(new File(name).toPath())).find()) hits.add(name);
            } catch (IOException e) {
                hits.add(name + " (" + e + ")");
            }
        }
        check(hits.isEmpty(), "The shell scripts don't hardwire ':' as the classpath separator " + hits);
        try {
            String build = Files.readString(new File("build.sh").toPath());
            check(Pattern.compile("--test-only\\)[^\\n]*SKIP_TESTS=false").matcher(build).find(),
                "build.sh --test-only runs the tests");
        } catch (IOException e) {
            check(false, "build.sh: " + e);
        }
    }

    // ==========================================
    // EXPORTED GAMES
    // ==========================================

    /** An exported game started without --scene plays the scene that was bundled with it. */
    private void testExportedGamePlaysItsOwnScene() {
        try {
            File app = Files.createTempDirectory("bundle_app").toFile();
            File scenes = new File(app, "scenes");
            scenes.mkdirs();
            check(main.StandalonePlayer.defaultBundleScene(app).equals(new File(scenes, "scene.json").getPath()),
                "A bundle without scenes falls back to scenes/scene.json");
            new File(scenes, "village_scene.json").createNewFile();
            new File(scenes, "intro_scene.json").createNewFile();
            new File(scenes, "notes.txt").createNewFile();
            check(main.StandalonePlayer.defaultBundleScene(app).equals(new File(scenes, "intro_scene.json").getPath()),
                "A bundle plays its first *_scene.json (got " + main.StandalonePlayer.defaultBundleScene(app) + ")");
            for (File f : scenes.listFiles()) f.delete();
            scenes.delete();
            app.delete();
        } catch (IOException e) {
            check(false, "Bundle scene: " + e);
        }
        try {
            String export = Files.readString(new File("export_game.sh").toPath());
            String dialog = Files.readString(new File("src/main/ExportDialog.java").toPath());
            String player = Files.readString(new File("src/main/StandalonePlayer.java").toPath());
            check(!export.contains("DEMO_scene") && !dialog.contains("DEMO_scene") && !player.contains("DEMO_scene"),
                "Exporting doesn't expect a scene with a particular name");
        } catch (IOException e) {
            check(false, "Export sources: " + e);
        }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static boolean await(CountDownLatch latch, long ms) {
        try { return latch.await(ms, TimeUnit.MILLISECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
    }
}
