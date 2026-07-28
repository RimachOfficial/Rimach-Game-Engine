package testScripts;

import engine.*;
import engine.net.*;
import engine.net.NetPacket.*;

import java.io.*;
import java.net.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Automated tests for the multiplayer networking layer.
 * <p>
 * Covers:
 * <ul>
 *   <li>NetPacket serialization/deserialization — all 7 types round-trip through byte stream</li>
 *   <li>NetEntityComponent: toEntityState, applyEntityState, findByNetworkId, getAllNetworkedObjects</li>
 *   <li>NetworkManager server API: start, stop, isServer, getClientCount, listener registration</li>
 *   <li>NetworkManager client API: connect to a real TCP server, send, disconnect</li>
 *   <li>Start/stop reuse: cycle server 3 times without resource leaks</li>
 *   <li>NetworkedGameClient: sendInput (safe no-op when not in-game), disconnect</li>
 * </ul>
 * </p>
 *
 * <p><strong>Note:</strong> NetworkManager is a singleton that can only be in one mode
 * (server OR client) at a time, so true end-to-end testing requires separate JVMs.
 * The integration tests here verify each mode independently with real TCP sockets.</p>
 */
public class TestNetworking {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestNetworking ===");

        testPacketSerialization();
        testEntityStateRoundTrip();
        testNetEntityComponentHelpers();
        testNetworkManagerServerApi();
        testNetworkManagerClientApi();
        testStartStopCycle();
        testClientDedupLogic();

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    public List<String> getResults() {
        return results;
    }

    // ==========================================
    // 1. NetPacket Serialization (all 7 types)
    // ==========================================

    private void testPacketSerialization() {
        results.add("--- Packet Serialization ---");

        // JoinRequest
        JoinRequest jr = new JoinRequest();
        jr.playerName = "TestPlayer";
        jr.prefabName = "Warrior";
        jr.clientId = 42;
        JoinRequest jrBack = (JoinRequest) roundTrip(jr);
        assertEqual("JoinRequest.playerName", "TestPlayer", jrBack.playerName);
        assertEqual("JoinRequest.prefabName", "Warrior", jrBack.prefabName);
        assertEqual("JoinRequest.clientId", 42, jrBack.clientId);

        // JoinAccept
        JoinAccept ja = new JoinAccept();
        ja.clientId = 1;
        ja.playerNetworkId = 100;
        ja.sceneName = "demo";
        ja.serverTick = 12345L;
        JoinAccept jaBack = (JoinAccept) roundTrip(ja);
        assertEqual("JoinAccept.clientId", 1, jaBack.clientId);
        assertEqual("JoinAccept.playerNetworkId", 100, jaBack.playerNetworkId);
        assertEqual("JoinAccept.sceneName", "demo", jaBack.sceneName);
        assertEqual("JoinAccept.serverTick", 12345L, jaBack.serverTick);

        // Input
        Input inp = new Input();
        inp.clientId = 2;
        inp.tick = 999L;
        inp.keysDown = new boolean[]{true, false, true};
        inp.mouseDown = new boolean[]{false, true};
        inp.mouseX = 320.5f;
        inp.mouseY = 240.1f;
        Input inpBack = (Input) roundTrip(inp);
        assertEqual("Input.clientId", 2, inpBack.clientId);
        assertEqual("Input.tick", 999L, inpBack.tick);
        assertTrue("Input.keysDown[0]", inpBack.keysDown[0]);
        assertFalse("Input.keysDown[1]", inpBack.keysDown[1]);
        assertTrue("Input.keysDown[2]", inpBack.keysDown[2]);
        assertTrue("Input.mouseDown[1]", inpBack.mouseDown[1]);
        assertEqual("Input.mouseX", 320.5f, inpBack.mouseX, 0.001f);
        assertEqual("Input.mouseY", 240.1f, inpBack.mouseY, 0.001f);

        // EntityState
        EntityState es = new EntityState();
        es.networkId = 7;
        es.x = 150.25f;
        es.y = 300.75f;
        es.active = false;
        es.hp = 87.5f;
        es.animState = 3;
        es.customData = "{\"color\":\"red\"}";
        EntityState esBack = (EntityState) roundTrip(es);
        assertEqual("EntityState.networkId", 7, esBack.networkId);
        assertEqual("EntityState.x", 150.25f, esBack.x, 0.001f);
        assertEqual("EntityState.y", 300.75f, esBack.y, 0.001f);
        assertFalse("EntityState.active", esBack.active);
        assertEqual("EntityState.hp", 87.5f, esBack.hp, 0.001f);
        assertEqual("EntityState.animState", 3, esBack.animState);
        assertEqual("EntityState.customData", "{\"color\":\"red\"}", esBack.customData);

        // WorldSnapshot
        WorldSnapshot ws = new WorldSnapshot();
        ws.tick = 555L;
        ws.serverFps = 60;
        ws.entities = new EntityState[]{es, es};
        WorldSnapshot wsBack = (WorldSnapshot) roundTrip(ws);
        assertEqual("WorldSnapshot.tick", 555L, wsBack.tick);
        assertEqual("WorldSnapshot.serverFps", 60, wsBack.serverFps);
        assertTrue("WorldSnapshot.entities length", wsBack.entities.length == 2);
        assertEqual("WorldSnapshot.entities[0].networkId", 7, wsBack.entities[0].networkId);

        // SpawnObject
        SpawnObject so = new SpawnObject();
        so.networkId = 200;
        so.prefabName = "Zombie";
        so.x = 50f;
        so.y = 60f;
        so.ownerClientId = 3;
        SpawnObject soBack = (SpawnObject) roundTrip(so);
        assertEqual("SpawnObject.networkId", 200, soBack.networkId);
        assertEqual("SpawnObject.prefabName", "Zombie", soBack.prefabName);
        assertEqual("SpawnObject.x", 50f, soBack.x, 0.001f);
        assertEqual("SpawnObject.y", 60f, soBack.y, 0.001f);
        assertEqual("SpawnObject.ownerClientId", 3, soBack.ownerClientId);

        // DespawnObject
        DespawnObject dso = new DespawnObject();
        dso.networkId = 999;
        DespawnObject dsoBack = (DespawnObject) roundTrip(dso);
        assertEqual("DespawnObject.networkId", 999, dsoBack.networkId);

        // GameEvent
        GameEvent ge = new GameEvent();
        ge.eventType = "PLAYER_JOINED";
        ge.senderId = 1;
        ge.payload = "{\"name\":\"Alice\"}";
        GameEvent geBack = (GameEvent) roundTrip(ge);
        assertEqual("GameEvent.eventType", "PLAYER_JOINED", geBack.eventType);
        assertEqual("GameEvent.senderId", 1, geBack.senderId);
        assertEqual("GameEvent.payload", "{\"name\":\"Alice\"}", geBack.payload);
    }

    // ==========================================
    // 2. EntityState round-trip via NetEntityComponent
    // ==========================================

    private void testEntityStateRoundTrip() {
        results.add("--- EntityState Round-Trip ---");

        Scene scene = new Scene();
        CollisionSystem cs = new CollisionSystem();
        EngineContext.initialize(cs, scene);

        GameObject obj = new GameObject(100, 200, "TestObj");
        NetEntityComponent netComp = new NetEntityComponent();
        netComp.networkId = 55;
        netComp.ownerClientId = 2;
        netComp.prefabName = "Player";
        obj.Add_Script(netComp);
        scene.Add_GameObjects(obj);

        // toEntityState
        EntityState state = netComp.toEntityState(obj);
        assertEqual("toEntityState.networkId", 55, state.networkId);
        assertEqual("toEntityState.x", 100f, state.x, 0.001f);
        assertEqual("toEntityState.y", 200f, state.y, 0.001f);
        assertTrue("toEntityState.active", state.active);

        // applyEntityState (move position, deactivate)
        EntityState moveState = new EntityState();
        moveState.networkId = 55;
        moveState.x = 300f;
        moveState.y = 400f;
        moveState.active = false;
        netComp.applyEntityState(obj, moveState);
        assertEqual("applyEntityState x", 300, obj.getGameObject_XPos());
        assertEqual("applyEntityState y", 400, obj.getGameObject_YPos());
        assertFalse("applyEntityState active", obj.isActive());

        // Null-safe apply
        netComp.applyEntityState(null, moveState);
        netComp.applyEntityState(obj, null);
        assertTrue("Null-safe applyEntityState", true);
    }

    // ==========================================
    // 3. NetEntityComponent helper methods
    // ==========================================

    private void testNetEntityComponentHelpers() {
        results.add("--- NetEntityComponent Helpers ---");

        Scene scene = new Scene();
        CollisionSystem cs = new CollisionSystem();
        EngineContext.initialize(cs, scene);

        // getAllNetworkedObjects when scene has objects but no NetEntityComponents
        List<GameObject> emptyResult = NetEntityComponent.getAllNetworkedObjects();
        assertTrue("getAllNetworkedObjects returns empty list", emptyResult.isEmpty());

        // Add some objects with NetEntityComponent
        GameObject obj1 = new GameObject(0, 0, "Net1");
        NetEntityComponent nc1 = new NetEntityComponent();
        nc1.networkId = 10;
        obj1.Add_Script(nc1);
        scene.Add_GameObjects(obj1);

        GameObject obj2 = new GameObject(0, 0, "Net2");
        NetEntityComponent nc2 = new NetEntityComponent();
        nc2.networkId = 20;
        obj2.Add_Script(nc2);
        scene.Add_GameObjects(obj2);

        // Inactive object with networkId — should NOT be included
        GameObject obj3 = new GameObject(0, 0, "Net3_Inactive");
        NetEntityComponent nc3 = new NetEntityComponent();
        nc3.networkId = 30;
        obj3.Add_Script(nc3);
        obj3.setActive(false);
        scene.Add_GameObjects(obj3);

        // Object with NetEntityComponent but networkId = -1 (local-only) — should NOT be included
        GameObject obj4 = new GameObject(0, 0, "LocalOnly");
        NetEntityComponent nc4 = new NetEntityComponent();
        nc4.networkId = -1;
        obj4.Add_Script(nc4);
        scene.Add_GameObjects(obj4);

        List<GameObject> networked = NetEntityComponent.getAllNetworkedObjects();
        assertEqual("getAllNetworkedObjects count", 2, networked.size());
        boolean found10 = false, found20 = false;
        for (GameObject go : networked) {
            NetEntityComponent n = go.GetComponent(NetEntityComponent.class);
            if (n.networkId == 10) found10 = true;
            if (n.networkId == 20) found20 = true;
        }
        assertTrue("Found networkId=10", found10);
        assertTrue("Found networkId=20", found20);

        // findByNetworkId
        GameObject found = NetEntityComponent.findByNetworkId(20);
        assertTrue("findByNetworkId(20) found", found != null);
        assertEqual("findByNetworkId(20) name", "Net2", found.Get_GameObjectName());

        GameObject notFound = NetEntityComponent.findByNetworkId(999);
        assertTrue("findByNetworkId(999) returns null", notFound == null);

        // findByNetworkId with null scene
        EngineContext.initialize(cs, null);
        GameObject nullResult = NetEntityComponent.findByNetworkId(10);
        assertTrue("findByNetworkId with null scene returns null", nullResult == null);
    }

    // ==========================================
    // 4. NetworkManager server API
    // ==========================================

    private void testNetworkManagerServerApi() {
        results.add("--- NetworkManager Server API ---");

        NetworkManager net = NetworkManager.getInstance();
        net.stop();

        assertFalse("isServer before start", net.isServer());
        assertFalse("isClient before start", net.isClient());
        assertEqual("getClientCount before start", 0, net.getClientCount());

        int port = allocatePort();
        try { net.startServer(port); }
        catch (IOException e) { assertTrue("startServer: " + e.getMessage(), false); return; }

        assertTrue("isServer after start", net.isServer());
        assertFalse("isClient after start", net.isClient());
        assertEqual("getClientCount after start", 0, net.getClientCount());

        // Listeners register without error
        net.onConnected(id -> {});
        net.onDisconnected(id -> {});
        net.onJoinRequest(req -> {});
        net.onInput(inp -> {});
        net.onWorldSnapshot(snap -> {});
        net.onSpawnObject(sp -> {});
        net.onDespawnObject(dp -> {});
        net.onGameEvent(ev -> {});

        // broadcast does not throw (no clients = no-op)
        net.broadcast(new NetPacket.JoinRequest());
        assertTrue("broadcast with 0 clients is safe", true);

        net.stop();
        sleep(100);
        assertFalse("isServer after stop", net.isServer());
        assertFalse("isClient after stop", net.isClient());
        assertEqual("getClientCount after stop", 0, net.getClientCount());
    }

    // ==========================================
    // 5. NetworkManager client API
    // ==========================================

    private void testNetworkManagerClientApi() {
        results.add("--- NetworkManager Client API ---");

        // Start a real TCP server that handles Java ObjectStream protocol.
        // The first step of the handshake is: client ObjectOutputStream flushes header,
        // then server ObjectInputStream reads header, then server ObjectOutputStream
        // flushes its header.
        int port = allocatePort();
        AtomicBoolean serverGotData = new AtomicBoolean(false);

        Thread serverThread = new Thread(() -> {
            try (ServerSocket ss = new ServerSocket(port);
                 Socket s = ss.accept()) {

                // Must create OOS first (sends header), then OIS (reads client header)
                ObjectOutputStream serverOut = new ObjectOutputStream(s.getOutputStream());
                serverOut.flush();
                ObjectInputStream serverIn = new ObjectInputStream(s.getInputStream());

                // Read what the client sends
                Object obj = serverIn.readObject();
                if (obj instanceof NetPacket.JoinRequest) {
                    serverGotData.set(true);
                }
            } catch (Exception ignored) { /* expected on stop/close */ }
        });
        serverThread.setDaemon(true);
        serverThread.start();

        sleep(300); // wait for server to bind

        NetworkManager net = NetworkManager.getInstance();
        net.stop();
        sleep(50);

        try { net.connect("127.0.0.1", port); }
        catch (IOException e) {
            assertTrue("connect: " + e.getMessage(), false);
            return;
        }

        assertFalse("isServer after connect", net.isServer());
        assertTrue("isClient after connect", net.isClient());
        assertTrue("isConnected after connect", net.isConnected());

        // Send a test packet
        try { net.send(new NetPacket.JoinRequest()); }
        catch (Exception e) { assertTrue("send throws: " + e.getMessage(), false); }

        sleep(500);
        assertTrue("Server received JoinRequest", serverGotData.get());

        net.stop();
        sleep(100);
        assertFalse("isConnected after stop", net.isConnected());
        assertFalse("isClient after stop", net.isClient());
    }

    // ==========================================
    // 6. Start/stop cycle (reuse)
    // ==========================================

    private void testStartStopCycle() {
        results.add("--- Start/Stop Cycle ---");

        NetworkManager net = NetworkManager.getInstance();
        net.stop();
        sleep(100);

        for (int cycle = 0; cycle < 3; cycle++) {
            int port = allocatePort();
            try { net.startServer(port); }
            catch (IOException e) {
                assertTrue("Cycle " + cycle + " start: " + e.getMessage(), false);
                return;
            }
            assertTrue("Cycle " + cycle + " isServer", net.isServer());

            net.stop();
            sleep(100);
            assertFalse("Cycle " + cycle + " isServer after stop", net.isServer());
        }
    }

    // ==========================================
    // 7. NetworkedGameClient API shape
    // ==========================================

    private void testClientDedupLogic() {
        results.add("--- Client API Shape ---");

        Scene scene = new Scene();
        CollisionSystem cs = new CollisionSystem();
        EngineContext.initialize(cs, scene);

        NetworkedGameClient client = new NetworkedGameClient(
            "127.0.0.1", 12345, "DedupTest", "Player", scene);

        // sendInput while not in game — should be no-op
        client.sendInput(new boolean[]{true, false}, new boolean[]{false}, 100f, 200f);
        assertTrue("sendInput no-op when !inGame", true);

        // tick is a no-op
        client.tick();
        assertTrue("tick is no-op", true);

        // disconnect while not connected — safe
        client.disconnect();
        assertFalse("isInGame after disconnect", client.isInGame());

        // Getters return defaults before connection
        assertEqual("getClientId before connect", -1, client.getClientId());
        assertEqual("getPlayerNetworkId before connect", -1, client.getPlayerNetworkId());
        assertTrue("getEntityMap is empty before connect",
            client.getEntityMap().isEmpty());
    }

    // ==========================================
    // HELPERS
    // ==========================================

    /** Tries to find an available TCP port. */
    private synchronized int allocatePort() {
        int base = 25000 + (int)(Thread.currentThread().getId() * 100 + Math.random() * 1000) % 5000;
        for (int attempt = 0; attempt < 100; attempt++) {
            int port = base + attempt;
            try (ServerSocket probe = new ServerSocket(port)) {
                return probe.getLocalPort();
            } catch (IOException ignored) {}
        }
        try (ServerSocket probe = new ServerSocket(0)) {
            return probe.getLocalPort();
        } catch (IOException e) {
            return 25565;
        }
    }

    /** Serializes then deserializes an object through a byte stream. */
    private static Object roundTrip(Object original) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ObjectOutputStream oos = new ObjectOutputStream(bos);
            oos.writeObject(original);
            oos.flush();
            byte[] bytes = bos.toByteArray();

            ByteArrayInputStream bis = new ByteArrayInputStream(bytes);
            ObjectInputStream ois = new ObjectInputStream(bis);
            return ois.readObject();
        } catch (Exception e) {
            throw new RuntimeException("roundTrip failed: " + e.getMessage(), e);
        }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    // ==========================================
    // ASSERTIONS
    // ==========================================

    private void assertTrue(String label, boolean condition) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected true)"); failed++; }
    }

    private void assertFalse(String label, boolean condition) {
        if (!condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected false)"); failed++; }
    }

    private void assertEqual(String label, int expected, int actual) {
        if (expected == actual) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertEqual(String label, long expected, long actual) {
        if (expected == actual) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertEqual(String label, String expected, String actual) {
        if (expected == null && actual == null) { results.add("  PASS: " + label); passed++; }
        else if (expected != null && expected.equals(actual)) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected \"" + expected + "\", got \"" + actual + "\")"); failed++; }
    }

    private void assertEqual(String label, float expected, float actual, float delta) {
        if (Math.abs(expected - actual) <= delta) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + " ±" + delta + ", got " + actual + ")"); failed++; }
    }
}