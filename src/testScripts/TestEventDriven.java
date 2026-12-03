package testScripts;

import components.PlayerSpawner;
import components.ParticleEffectComponent;
import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.EngineSettings;
import engine.GameLoop;
import engine.GameObject;
import engine.Scene;
import engine.SceneListener;
import engine.commands.CommandManager;
import engine.commands.MoveObjectCommand;
import engine.net.ClientNetworkManager;
import engine.net.PacketBuffer;
import engine.particles.ParticleSimulator;
import engine.timing.FramePacer;
import engine.timing.FramePacing;
import engine.timing.ParkNanosPacer;
import engine.timing.VSyncPacer;
import java.awt.Rectangle;
import java.io.File;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks that the engine reacts to events instead of polling:
 * <ul>
 *   <li>frame pacing is a selectable strategy (parkNanos or VSync), saved with
 *       the project settings and used by exported games, with no busy-waiting</li>
 *   <li>a network client waits for the server's join answer without spinning</li>
 *   <li>the particle thread only runs while there are particles to simulate on screen</li>
 *   <li>the editor's scene view repaints only when something changes</li>
 * </ul>
 */
public class TestEventDriven {

    private static final long MS = 1_000_000L;

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestEventDriven ===");

        // 1. Frame pacing
        testParkNanosPacerParksInsteadOfSpinning();
        testParkNanosPacerHandlesEarlyWakeups();
        testParkNanosPacerDoesNotWaitWhenLate();
        testVSyncPacerFollowsDisplayRate();
        testFramePacingChoices();
        testFramePacingIsAProjectSetting();
        testStandaloneUsesProjectFramePacing();
        testExportCarriesProjectSettings();
        testGameLoopUsesConfiguredPacer();
        testGameLoopKeepsSixtyTicks();
        testNothingBusyWaits();

        // 2. Network connect
        testJoinAckCarriesSpawnPoint();
        testConnectWaitsForJoinAckWithoutSpinning();
        testConnectTimesOutCleanly();
        testConnectAcceptsOldJoinAck();

        // 3. Particles
        testParticleThreadIdleWithoutParticles();
        testParticleThreadStopsWhenParticlesDie();
        testParticleThreadStopsWhenParticlesOffScreen();
        testOffScreenEmitterDoesNotEmit();

        // 4. Editor repaint
        testSceneAnnouncesChanges();
        testEditorRepaintsOnlyOnEvents();
        testCommandsAnnounceWhenApplied();
        testEditorRepaintsAfterEditUndoAndRedo();

        // 5. Player spawner: see TestPlayerSpawner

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
    // 1. FRAME PACING
    // ==========================================

    /** A clock that only moves when the pacer parks, and records each park. */
    private static final class FakeTime {
        final AtomicLong now = new AtomicLong(1_000 * MS);
        final List<Long> parks = new ArrayList<>();
        int clockReads = 0;
        double wakeFraction = 1.0;

        long read() { clockReads++; return now.get(); }

        void park(long nanos) {
            parks.add(nanos);
            now.addAndGet(Math.max(1, (long) (nanos * wakeFraction)));
        }
    }

    private void testParkNanosPacerParksInsteadOfSpinning() {
        FakeTime t = new FakeTime();
        FramePacer pacer = new ParkNanosPacer(t::read, t::park);
        long start = t.now.get();
        t.now.addAndGet(4 * MS); // the frame took 4 ms
        pacer.awaitNextFrame(start, 16 * MS);
        check(t.parks.size() == 1 && t.parks.get(0) == 12 * MS,
            "parkNanos pacing parks once for the rest of the frame (" + t.parks + ")");
        check(t.clockReads <= 3, "parkNanos pacing reads the clock only a few times per frame (" + t.clockReads + ")");
        check(t.now.get() >= start + 16 * MS, "parkNanos pacing returns when the frame time is up");
    }

    private void testParkNanosPacerHandlesEarlyWakeups() {
        FakeTime t = new FakeTime();
        t.wakeFraction = 0.5; // the OS wakes us early
        FramePacer pacer = new ParkNanosPacer(t::read, t::park);
        long start = t.now.get();
        pacer.awaitNextFrame(start, 16 * MS);
        // Worst case: the OS always wakes us after half the time asked for. The
        // pacer must still reach the deadline, park on every pass (a clock read
        // without a park would be a spin), and need only about log2(16 ms) parks.
        check(t.now.get() >= start + 16 * MS && t.parks.size() <= 30
                && t.clockReads <= t.parks.size() + 1,
            "parkNanos pacing parks again after an early wake-up, without spinning ("
                + t.parks.size() + " parks, " + t.clockReads + " clock reads)");
    }

    private void testParkNanosPacerDoesNotWaitWhenLate() {
        FakeTime t = new FakeTime();
        FramePacer pacer = new ParkNanosPacer(t::read, t::park);
        long start = t.now.get();
        t.now.addAndGet(20 * MS); // the frame overran
        pacer.awaitNextFrame(start, 16 * MS);
        check(t.parks.isEmpty(), "parkNanos pacing doesn't wait when the frame is already late");
    }

    private void testVSyncPacerFollowsDisplayRate() {
        FakeTime t = new FakeTime();
        AtomicInteger syncs = new AtomicInteger();
        FramePacer pacer = new VSyncPacer(144, t::read, t::park, syncs::incrementAndGet);
        long start = t.now.get();
        pacer.awaitNextFrame(start, 16 * MS);
        long frame = t.now.get() - start;
        check(frame >= 1_000_000_000L / 144 && frame < 8 * MS,
            "VSync pacing follows the display's refresh rate, not the tick rate (" + frame / 1000 + " us at 144 Hz)");
        check(syncs.get() == 1, "VSync pacing syncs with the display once per frame");
        check(new VSyncPacer().getRefreshRate() > 0, "VSync pacing reads a refresh rate (or falls back to 60 Hz)");
    }

    private void testFramePacingChoices() {
        check(FramePacing.PARK_NANOS.createPacer() instanceof ParkNanosPacer, "PARK_NANOS creates a parkNanos pacer");
        check(FramePacing.VSYNC.createPacer() instanceof VSyncPacer, "VSYNC creates a VSync pacer");
        check(FramePacing.parse("vsync") == FramePacing.VSYNC && FramePacing.parse("PARK_NANOS") == FramePacing.PARK_NANOS,
            "Frame pacing names parse case-insensitively");
        check(FramePacing.parse("nonsense") == FramePacing.PARK_NANOS && FramePacing.parse(null) == FramePacing.PARK_NANOS,
            "Unknown frame pacing falls back to parkNanos");
    }

    private void testFramePacingIsAProjectSetting() {
        FramePacing old = EngineSettings.framePacing;
        try {
            EngineSettings.framePacing = FramePacing.VSYNC;
            Properties props = new Properties();
            EngineSettings.writeTo(props);
            check("VSYNC".equals(props.getProperty("framePacing")), "Project settings store the frame pacing");
            EngineSettings.framePacing = FramePacing.PARK_NANOS;
            EngineSettings.readFrom(props);
            check(EngineSettings.framePacing == FramePacing.VSYNC, "Project settings load the frame pacing back");

            File file = new File("settings.properties");
            byte[] backup = file.exists() ? Files.readAllBytes(file.toPath()) : null;
            try {
                main.SettingsManager.saveSettings();
                EngineSettings.framePacing = FramePacing.PARK_NANOS;
                main.SettingsManager.loadSettings();
                check(EngineSettings.framePacing == FramePacing.VSYNC,
                    "The editor saves the frame pacing in settings.properties and loads it again");
            } finally {
                if (backup != null) Files.write(file.toPath(), backup); else file.delete();
            }
        } catch (java.io.IOException e) {
            check(false, "Frame pacing settings round trip: " + e);
        } finally {
            EngineSettings.framePacing = old;
        }
    }

    private void testStandaloneUsesProjectFramePacing() {
        FramePacing old = EngineSettings.framePacing;
        try {
            Properties props = new Properties();
            props.setProperty("framePacing", "VSYNC");
            main.StandalonePlayer.applySettings(props);
            check(EngineSettings.framePacing == FramePacing.VSYNC,
                "An exported game uses the frame pacing from its settings.properties");
        } finally {
            EngineSettings.framePacing = old;
        }
    }

    private void testExportCarriesProjectSettings() {
        String script = readFile("export_game.sh");
        int copies = 0;
        Matcher m = Pattern.compile("cp \"settings\\.properties\"").matcher(script);
        while (m.find()) copies++;
        check(copies >= 2, "Export copies the project's settings.properties into both build layouts (" + copies + ")");
    }

    private void testGameLoopUsesConfiguredPacer() {
        FramePacing old = EngineSettings.framePacing;
        try {
            EngineSettings.framePacing = FramePacing.VSYNC;
            GameLoop loop = new GameLoop(dt -> {});
            check(loop.getPacer() instanceof VSyncPacer, "The game loop paces frames with the project's choice (VSync)");
            EngineSettings.framePacing = FramePacing.PARK_NANOS;
            GameLoop loop2 = new GameLoop(dt -> {});
            check(loop2.getPacer() instanceof ParkNanosPacer, "The game loop paces frames with the project's choice (parkNanos)");
        } finally {
            EngineSettings.framePacing = old;
        }
    }

    private void testGameLoopKeepsSixtyTicks() {
        AtomicInteger ticks = new AtomicInteger();
        GameLoop loop = new GameLoop(dt -> ticks.incrementAndGet());
        loop.setPacer(new ParkNanosPacer());
        loop.start(() -> {});
        try {
            sleep(300);
            int before = ticks.get();
            sleep(1000);
            int perSecond = ticks.get() - before;
            check(perSecond >= 55 && perSecond <= 65, "With parkNanos pacing the loop still ticks 60 times a second (" + perSecond + ")");
        } finally {
            loop.stop();
        }
    }

    private void testNothingBusyWaits() {
        List<String> hits = new ArrayList<>();
        Pattern spin = Pattern.compile("onSpinWait|Thread\\.yield\\(");
        for (String dir : new String[] {"src/engine", "src/components", "src/main"}) {
            for (File f : javaFiles(new File(dir))) {
                String code = stripComments(readFile(f.getPath()));
                if (spin.matcher(code).find()) hits.add(f.getPath());
            }
        }
        check(hits.isEmpty(), "Nothing in the engine, components or editor busy-waits (" + hits + ")");

        String player = stripComments(readFile("src/main/StandalonePlayer.java"));
        check(!player.contains("Thread.sleep("), "The server loop is paced by a frame pacer, not sleep-and-check");
        String loop = stripComments(readFile("src/engine/GameLoop.java"));
        check(!loop.contains("Thread.sleep("), "The game loop is paced by a frame pacer, not sleep-and-spin");
    }

    // ==========================================
    // 2. NETWORK CONNECT
    // ==========================================

    private void testJoinAckCarriesSpawnPoint() {
        byte[] data = PacketBuffer.encodeJoinAck(7, 120.5f, 340f).toByteArray();
        PacketBuffer.JoinAckData ack = PacketBuffer.decodeJoinAck(PacketBuffer.wrap(data));
        check(ack != null && ack.netId == 7 && ack.hasSpawn && ack.spawnX == 120.5f && ack.spawnY == 340f,
            "JOIN_ACK carries the player's spawn point");
        PacketBuffer.JoinAckData old = PacketBuffer.decodeJoinAck(PacketBuffer.wrap(PacketBuffer.encodeJoinAck(3).toByteArray()));
        check(old != null && old.netId == 3 && !old.hasSpawn, "A JOIN_ACK without a spawn point still decodes");
    }

    /** A one-shot UDP server that answers the first JOIN_REQ after a delay. */
    private DatagramSocket fakeServer(long delayMs, byte[] reply) throws java.io.IOException {
        DatagramSocket server = new DatagramSocket(0, InetAddress.getLoopbackAddress());
        Thread t = new Thread(() -> {
            try {
                byte[] buf = new byte[64];
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                server.receive(p);
                if (reply == null) return;
                sleep(delayMs);
                server.send(new DatagramPacket(reply, reply.length, p.getSocketAddress()));
            } catch (java.io.IOException ignored) {
                // closed by the test
            }
        }, "FakeServer");
        t.setDaemon(true);
        t.start();
        return server;
    }

    private void testConnectWaitsForJoinAckWithoutSpinning() {
        try (DatagramSocket server = fakeServer(400, PacketBuffer.encodeJoinAck(7, 120f, 340f).toByteArray())) {
            ClientNetworkManager client = new ClientNetworkManager();
            AtomicReference<Boolean> ok = new AtomicReference<>();
            Thread connector = new Thread(() -> ok.set(client.connect("127.0.0.1", server.getLocalPort())), "Connector");
            long start = System.nanoTime();
            connector.start();
            sleep(200);
            Thread.State state = connector.getState();
            check(state == Thread.State.WAITING || state == Thread.State.TIMED_WAITING,
                "While waiting for the server, connect() blocks instead of spinning (thread is " + state + ")");
            connector.join(5000);
            long tookMs = (System.nanoTime() - start) / MS;
            check(Boolean.TRUE.equals(ok.get()) && client.getAssignedNetId() == 7,
                "connect() returns as soon as the JOIN_ACK arrives (" + tookMs + " ms)");
            check(tookMs < 1500, "connect() doesn't wait for its full timeout once answered");
            check(client.hasSpawnPosition() && client.getSpawnX() == 120f && client.getSpawnY() == 340f,
                "The client learns its spawn point from the JOIN_ACK");
            client.disconnect();
        } catch (Exception e) {
            check(false, "connect() with a fake server: " + e);
        }
    }

    private void testConnectTimesOutCleanly() {
        try (DatagramSocket server = fakeServer(0, null)) {
            ClientNetworkManager client = new ClientNetworkManager();
            client.setJoinTimeoutMs(400);
            long start = System.nanoTime();
            boolean ok = client.connect("127.0.0.1", server.getLocalPort());
            long tookMs = (System.nanoTime() - start) / MS;
            check(!ok && !client.isConnected(), "connect() fails cleanly when the server never answers");
            check(tookMs >= 350 && tookMs < 1500, "connect() gives up after its join timeout (" + tookMs + " ms)");
        } catch (Exception e) {
            check(false, "connect() timeout: " + e);
        }
    }

    private void testConnectAcceptsOldJoinAck() {
        try (DatagramSocket server = fakeServer(50, PacketBuffer.encodeJoinAck(4).toByteArray())) {
            ClientNetworkManager client = new ClientNetworkManager();
            boolean ok = client.connect("127.0.0.1", server.getLocalPort());
            check(ok && client.getAssignedNetId() == 4 && !client.hasSpawnPosition(),
                "connect() works with a server that sends no spawn point");
            client.disconnect();
        } catch (Exception e) {
            check(false, "connect() with an old server: " + e);
        }
    }

    // ==========================================
    // 3. PARTICLES
    // ==========================================

    private static void emit(float x, float y, float life) {
        ParticleSimulator.addParticle(x, y, 0f, 0f, life, 4f, 1f, 0xFFFFFFFF, 0x00FFFFFF, true, 0f, 0);
    }

    private void testParticleThreadIdleWithoutParticles() {
        ParticleSimulator.shutdown();
        ParticleSimulator.setViewBounds(null);
        ParticleSimulator.ensureRunning();
        try {
            sleep(150);
            long ticks = ParticleSimulator.getTickCount();
            sleep(300);
            check(!ParticleSimulator.isTicking() && ParticleSimulator.getTickCount() == ticks,
                "The particle thread sleeps while there are no particles (" + (ParticleSimulator.getTickCount() - ticks) + " ticks)");
            emit(10, 10, 0.5f);
            sleep(100);
            check(ParticleSimulator.isTicking() && ParticleSimulator.getTickCount() > ticks,
                "Emitting a particle wakes the particle thread");
        } finally {
            ParticleSimulator.shutdown();
        }
    }

    private void testParticleThreadStopsWhenParticlesDie() {
        ParticleSimulator.shutdown();
        ParticleSimulator.setViewBounds(null);
        ParticleSimulator.ensureRunning();
        try {
            emit(10, 10, 0.2f);
            sleep(600);
            long ticks = ParticleSimulator.getTickCount();
            sleep(300);
            check(ParticleSimulator.getParticleCount() == 0 && !ParticleSimulator.isTicking()
                    && ParticleSimulator.getTickCount() == ticks,
                "The particle thread goes back to sleep when the last particle dies");
        } finally {
            ParticleSimulator.shutdown();
        }
    }

    private void testParticleThreadStopsWhenParticlesOffScreen() {
        ParticleSimulator.shutdown();
        ParticleSimulator.setViewBounds(new Rectangle(0, 0, 200, 200));
        ParticleSimulator.ensureRunning();
        try {
            emit(5000, 5000, 30f);
            sleep(300);
            long ticks = ParticleSimulator.getTickCount();
            sleep(300);
            check(!ParticleSimulator.isTicking() && ParticleSimulator.getTickCount() == ticks
                    && ParticleSimulator.getParticleCount() == 1,
                "Particles that are all off screen are not simulated (they wait where they are)");
            ParticleSimulator.setViewBounds(new Rectangle(4900, 4900, 200, 200));
            sleep(150);
            check(ParticleSimulator.isTicking() && ParticleSimulator.getTickCount() > ticks,
                "Moving the view onto the particles wakes the particle thread");
        } finally {
            ParticleSimulator.shutdown();
            ParticleSimulator.setViewBounds(null);
        }
    }

    private void testOffScreenEmitterDoesNotEmit() {
        Camera old = Camera.getCurrent();
        ParticleSimulator.shutdown();
        try {
            Camera cam = new Camera(200, 200);
            Camera.setCurrent(cam);
            ParticleEffectComponent fx = new ParticleEffectComponent();
            fx.emitOnUpdate = true;
            fx.particlesPerSecond = 600f;
            GameObject far = new GameObject(5000, 5000, "FarEmitter");
            for (int i = 0; i < 30; i++) fx.Update(far);
            check(engine.ParticleEmitter.getParticleCount() == 0, "An emitter outside the camera view doesn't emit");
            GameObject near = new GameObject(50, 50, "NearEmitter");
            for (int i = 0; i < 30; i++) fx.Update(near);
            check(engine.ParticleEmitter.getParticleCount() > 0, "An emitter inside the camera view emits");
        } finally {
            ParticleSimulator.shutdown();
            Camera.setCurrent(old);
        }
    }

    // ==========================================
    // 4. EDITOR REPAINT
    // ==========================================

    private void testSceneAnnouncesChanges() {
        Scene scene = new Scene();
        AtomicInteger changes = new AtomicInteger();
        scene.addListener(new SceneListener() {
            @Override public void onHierarchyChanged() {}
            @Override public void onSceneChanged() { changes.incrementAndGet(); }
        });
        scene.markDirty();
        check(changes.get() == 1, "Scene.markDirty() tells listeners the scene changed");
        scene.setSelectedObject(new GameObject(0, 0, "Picked"));
        check(changes.get() == 2, "Changing the selection tells listeners the scene changed");
    }

    private void testEditorRepaintsOnlyOnEvents() {
        AtomicInteger repaints = new AtomicInteger();
        main.EditorPanel panel = new main.EditorPanel() {
            private static final long serialVersionUID = 1L;
            @Override public void repaint() { repaints.incrementAndGet(); }
        };
        repaints.set(0);
        sleep(1200);
        check(repaints.get() == 0, "The scene view doesn't repaint on a timer while nothing happens (" + repaints.get() + ")");
        panel.markDirty();
        check(repaints.get() > 0, "Marking the scene view dirty repaints it");
        boolean timerRunning = false;
        for (java.lang.reflect.Field f : main.EditorPanel.class.getDeclaredFields()) {
            if (javax.swing.Timer.class.isAssignableFrom(f.getType())) {
                try {
                    f.setAccessible(true);
                    javax.swing.Timer t = (javax.swing.Timer) f.get(panel);
                    if (t != null && t.isRunning() && t.isRepeats()) timerRunning = true;
                } catch (IllegalAccessException ignored) {
                    // not readable, not ours
                }
            }
        }
        check(!timerRunning, "The scene view has no repeating timer");
    }

    private void testCommandsAnnounceWhenApplied() {
        CommandManager commands = CommandManager.getInstance();
        commands.clear();
        AtomicInteger applied = new AtomicInteger();
        CommandManager.CommandListener listener = (cmd, change) -> applied.incrementAndGet();
        commands.addListener(listener);
        try {
            GameObject obj = new GameObject(0, 0, "Moved");
            commands.executeCommand(new MoveObjectCommand(obj, 0, 0, 40, 0));
            check(applied.get() == 1, "Running a command tells listeners");
            commands.undo();
            check(applied.get() == 2, "Undo tells listeners");
            commands.redo();
            check(applied.get() == 3, "Redo tells listeners");
            commands.removeListener(listener);
            commands.undo();
            check(applied.get() == 3, "A removed listener hears nothing more");
        } finally {
            commands.removeListener(listener);
            commands.clear();
        }
    }

    private void testEditorRepaintsAfterEditUndoAndRedo() {
        AtomicInteger repaints = new AtomicInteger();
        main.EditorPanel panel = new main.EditorPanel() {
            private static final long serialVersionUID = 1L;
            @Override public void repaint() { repaints.incrementAndGet(); }
        };
        Scene scene = new Scene();
        GameObject obj = new GameObject(0, 0, "Box");
        scene.Add_GameObjects(obj);
        scene.addListener(new main.EditorSceneListener(null, panel));
        AtomicInteger inspectorRefreshes = new AtomicInteger();
        main.EditorCommandListener refresher =
            new main.EditorCommandListener(() -> scene, inspectorRefreshes::incrementAndGet);
        CommandManager commands = CommandManager.getInstance();
        commands.clear();
        commands.addListener(refresher);
        try {
            repaints.set(0);
            commands.executeCommand(new MoveObjectCommand(obj, 0, 0, 64, 32));
            check(repaints.get() > 0, "The scene view repaints after an edit");
            repaints.set(0);
            inspectorRefreshes.set(0);
            commands.undo();
            check(obj.getGameObject_XPos() == 0 && repaints.get() > 0,
                "The scene view repaints right after Ctrl+Z, without clicking anything");
            check(inspectorRefreshes.get() > 0, "The inspector shows the undone values");
            repaints.set(0);
            commands.redo();
            check(obj.getGameObject_XPos() == 64 && repaints.get() > 0,
                "The scene view repaints right after Ctrl+Y");
        } finally {
            commands.removeListener(refresher);
            commands.clear();
        }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private static List<File> javaFiles(File dir) {
        List<File> out = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (File f : files) {
            if (f.isDirectory()) out.addAll(javaFiles(f));
            else if (f.getName().endsWith(".java")) out.add(f);
        }
        return out;
    }

    private static String readFile(String path) {
        try {
            return new String(Files.readAllBytes(new File(path).toPath()));
        } catch (java.io.IOException e) {
            return "";
        }
    }

    private static String stripComments(String code) {
        return code.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
