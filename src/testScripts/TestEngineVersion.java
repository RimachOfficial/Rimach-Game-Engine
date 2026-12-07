package testScripts;

import java.util.ArrayList;
import java.util.List;

import engine.EngineVersion;

/**
 * The engine knows its own release number, and the editor window shows it.
 */
public class TestEngineVersion {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestEngineVersion ===");
        testTheEngineIsVersionOnePointZero();
        testTheTitleNamesTheEngineAndVersion();
        testTheTitleAddsTheSceneName();
        results.add("TestEngineVersion: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() { return results; }

    private void check(boolean condition, String label) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label); failed++; }
    }

    private void testTheEngineIsVersionOnePointZero() {
        check("1.0.0".equals(EngineVersion.VERSION), "engine version is 1.0.0");
    }

    private void testTheTitleNamesTheEngineAndVersion() {
        check("Rimach Engine 1.0.0".equals(EngineVersion.title()), "title is 'Rimach Engine 1.0.0'");
    }

    private void testTheTitleAddsTheSceneName() {
        check("Rimach Engine 1.0.0 - room1".equals(EngineVersion.title("room1")),
                "title with a scene is 'Rimach Engine 1.0.0 - room1'");
        check("Rimach Engine 1.0.0".equals(EngineVersion.title(null)),
                "title without a scene name is just the engine and version");
    }
}
