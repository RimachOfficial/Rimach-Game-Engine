package testScripts;

import java.util.ArrayList;
import java.util.List;

/**
 * CLI entry point for running automated engine tests.
 * <p>
 * Usage:
 * <pre>{@code
 * // Run all tests
 * java testScripts.TestRunner
 * 
 * // Run specific test by class name
 * java testScripts.TestRunner --filter TestPathfinding
 * }</pre>
 * </p>
 *
 * <p>Exit codes:
 * <ul>
 *   <li>0 — all tests passed</li>
 *   <li>1 — one or more tests failed</li>
 * </ul>
 * </p>
 */
public class TestRunner {

    private static int totalPassed = 0;
    private static int totalFailed = 0;
    private static final List<String> allResults = new ArrayList<>();

    /**
     * Main entry point. Runs all or filtered tests and prints results.
     *
     * @param args optional {@code --filter <className>} to run a single test
     */
    public static void main(String[] args) {
        String filter = null;
        for (int i = 0; i < args.length; i++) {
            if ("--filter".equals(args[i]) && i + 1 < args.length) {
                filter = args[i + 1];
            }
        }

        System.out.println("========================================");
        System.out.println("  Rimach Engine Test Suite");
        System.out.println("========================================");
        System.out.println();

        try {
            runTest("TestCollision", TestCollision.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestCollision failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestPathfinding", TestPathfinding.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestPathfinding failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestTimers", TestTimers.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestTimers failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestEasing", TestEasing.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestEasing failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestUserScripts", TestUserScripts.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestUserScripts failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestComponents", TestComponents.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestComponents failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestEngine", TestEngine.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestEngine failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestCommands", TestCommands.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestCommands failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestMain", TestMain.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestMain failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestSerialization", TestSerialization.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestSerialization failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestSceneUtils", TestSceneUtils.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestSceneUtils failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestAudio", TestAudio.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestAudio failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestLightSystem", TestLightSystem.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestLightSystem failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestEngineDesign", TestEngineDesign.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestEngineDesign failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestEventDriven", TestEventDriven.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestEventDriven failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestPlayerSpawner", TestPlayerSpawner.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestPlayerSpawner failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestActiveObjects", TestActiveObjects.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestActiveObjects failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestSceneLoading", TestSceneLoading.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestSceneLoading failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestKeepOnLoad", TestKeepOnLoad.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestKeepOnLoad failed to run: " + e.getMessage());
            totalFailed++;
        }
        try {
            runTest("TestGameSave", TestGameSave.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestGameSave failed to run: " + e.getMessage());
            totalFailed++;
        }
        try {
            runTest("TestTextInput", TestTextInput.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestTextInput failed to run: " + e.getMessage());
            totalFailed++;
        }
        try {
            runTest("TestStoryLog", TestStoryLog.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestStoryLog failed to run: " + e.getMessage());
            totalFailed++;
        }
        try {
            runTest("TestStoryCommands", TestStoryCommands.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestStoryCommands failed to run: " + e.getMessage());
            totalFailed++;
        }
        try {
            runTest("TestWorld", TestWorld.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestWorld failed to run: " + e.getMessage());
            totalFailed++;
        }
        try {
            runTest("TestMacbethSample", TestMacbethSample.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestMacbethSample failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestInput", TestInput.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestInput failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestPauseAndScreenUI", TestPauseAndScreenUI.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestPauseAndScreenUI failed to run: " + e.getMessage());
            totalFailed++;
        }


        try {
            runTest("TestSaveLoad", TestSaveLoad.class, filter);
            runTest("TestPlaytestBugs", TestPlaytestBugs.class, filter);
            runTest("TestResolution", TestResolution.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestSaveLoad failed to run: " + e.getMessage());
            totalFailed++;
        }


        try {
            runTest("PerformanceBenchmark", PerformanceBenchmark.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: PerformanceBenchmark failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestAssetDatabase", TestAssetDatabase.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestAssetDatabase failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestSinglePlayerCore", TestSinglePlayerCore.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestSinglePlayerCore failed to run: " + e.getMessage());
            totalFailed++;
        }

        try {
            runTest("TestEngineVersion", TestEngineVersion.class, filter);
        } catch (Exception e) {
            System.err.println("ERROR: TestEngineVersion failed to run: " + e.getMessage());
            totalFailed++;
        }

        // Print all collected results
        for (String line : allResults) {
            System.out.println(line);
        }

        System.out.println();
        System.out.println("========================================");
        int grandTotal = totalPassed + totalFailed;
        System.out.println("  Total: " + grandTotal + "  |  Passed: " + totalPassed + "  |  Failed: " + totalFailed);
        System.out.println("========================================");

        // Exit with non-zero code if any test failed
        if (totalFailed > 0) {
            System.exit(1);
        }
    }

    /**
     * Runs a test class if it matches the filter, collecting its results.
     */
    private static void runTest(String name, Class<?> testClass, String filter) throws Exception {
        if (filter != null && !name.equalsIgnoreCase(filter) && !name.contains(filter)) {
            return; // skip filtered-out tests
        }

        // Reflectively call run() and getResults()
        Object instance = testClass.getDeclaredConstructor().newInstance();
        testClass.getMethod("run").invoke(instance);

        @SuppressWarnings("unchecked")
        List<String> results = (List<String>) testClass.getMethod("getResults").invoke(instance);

        // Parse results: count passed/failed lines
        for (String line : results) {
            if (line.startsWith("  PASS:")) {
                totalPassed++;
            } else if (line.startsWith("  FAIL:")) {
                totalFailed++;
            }
            allResults.add(line);
        }
    }

    /**
     * Programmatic entry point for use from build scripts.
     * Returns true if all tests passed.
     *
     * @return true if all tests passed
     */
    public static boolean runAll() {
        totalPassed = 0;
        totalFailed = 0;
        allResults.clear();
        main(new String[0]);
        return totalFailed == 0;
    }
}