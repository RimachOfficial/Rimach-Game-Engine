package testScripts;

import engine.EngineContext;
import engine.ScriptObject;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * The engine is single-player. Networking is not part of 1.0 (it is kept on
 * the {@code networking} branch), so the core and the script API carry no
 * trace of it: a script is simply the authority over the state it changes.
 */
public class TestSinglePlayerCore {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestSinglePlayerCore ===");
        testNetworkPackageIsGone();
        testScriptApiHasNoSyncMethods();
        testEngineContextHasNoNetworkManagers();
        testNoSourceMentionsTheNetworkPackage();
        testNoServerOrClientLaunchScripts();
        testNewScriptTemplateHasNoNetworking();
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

    private static boolean classExists(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static boolean hasMethod(Class<?> c, String name) {
        for (Method m : c.getMethods()) {
            if (m.getName().equals(name)) return true;
        }
        return false;
    }

    private void testNetworkPackageIsGone() {
        String[] gone = {
            "engine.net.NetworkIdentity", "engine.net.NetworkTransform",
            "engine.net.ClientNetworkManager", "engine.net.ServerNetworkManager",
            "engine.net.PacketBuffer", "engine.net.SyncSerializer",
            "engine.net.ServerReplicated", "engine.net.MovementValidator",
            "engine.net.RemotePlayerFactory", "engine.GameConfig"
        };
        for (String name : gone) {
            check(!classExists(name), name + " is not part of the engine");
        }
    }

    private void testScriptApiHasNoSyncMethods() {
        check(!hasMethod(ScriptObject.class, "writeSyncData"), "Scripts don't inherit writeSyncData");
        check(!hasMethod(ScriptObject.class, "readSyncData"), "Scripts don't inherit readSyncData");
    }

    private void testEngineContextHasNoNetworkManagers() {
        for (String m : new String[] {"getServerNetwork", "setServerNetwork",
                                      "getClientNetwork", "setClientNetwork"}) {
            check(!hasMethod(EngineContext.class, m), "EngineContext has no " + m);
        }
    }

    /** No engine, editor, component or user script source refers to engine.net. */
    private void testNoSourceMentionsTheNetworkPackage() {
        List<String> offenders = new ArrayList<>();
        for (String dir : new String[] {"src/engine", "src/components", "src/main", "src/userScripts"}) {
            Path root = Paths.get(dir);
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(p -> p.toString().endsWith(".java")).forEach(p -> {
                    try {
                        if (Files.readString(p).contains("engine.net")) offenders.add(p.toString());
                    } catch (IOException e) {
                        offenders.add(p + " (unreadable)");
                    }
                });
            } catch (IOException e) {
                offenders.add(dir + " (unreadable)");
            }
        }
        check(Files.isDirectory(Paths.get("src/engine")), "Source tree is found from the working directory");
        check(offenders.isEmpty(), "No source refers to engine.net " + offenders);
    }

    /** Scripts made with generate_script.sh start without any sync or authority code. */
    private void testNewScriptTemplateHasNoNetworking() {
        try {
            String template = Files.readString(Paths.get("generate_script.sh"));
            check(!template.contains("engine.net") && !template.contains("SyncData")
                    && !template.contains("NetworkIdentity"),
                "The new-script template has no networking code or notes");
        } catch (IOException e) {
            check(false, "generate_script.sh is readable: " + e);
        }
    }

    private void testNoServerOrClientLaunchScripts() {
        check(!Files.exists(Paths.get("run_server.sh")), "There is no run_server.sh");
        check(!Files.exists(Paths.get("run_client.sh")), "There is no run_client.sh");
        check(!Files.exists(Paths.get("src/engine/net")), "There is no src/engine/net folder");
    }
}
