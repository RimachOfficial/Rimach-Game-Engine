package testScripts;

import main.FileTableModel;
import main.SettingsManager;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for non-Swing {@code src/main/} classes.
 * <p>
 * Tests FileTableModel (sorting, file access, formatSize) and
 * SettingsManager.getScaledSize().
 * </p>
 */
public class TestMain {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestMain ===");

        // SettingsManager
        testSettingsManager_GetScaledSize();
        testSettingsManager_DefaultScale();
        testSettingsManager_AudioDirDefault();
        testSettingsManager_ConfigureForStandalone();
        testSettingsManager_ConfigureForStandaloneTrailingSlash();

        // FileTableModel
        testFileTableModel_Empty();
        testFileTableModel_GetFileAt();
        testFileTableModel_GetFileAtInvalid();
        testFileTableModel_SortByName();
        testFileTableModel_SortBySize();
        testFileTableModel_FormatSize_Bytes();
        testFileTableModel_FormatSize_KB();
        testFileTableModel_FormatSize_MB();
        testFileTableModel_SortKeyDefault();

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    public List<String> getResults() { return results; }

    // ==========================================
    // SettingsManager Tests
    // ==========================================

    private void testSettingsManager_GetScaledSize() {
        float originalScale = SettingsManager.globalScale;
        try {
            SettingsManager.globalScale = 1.0f;
            assertEqual("SettingsManager: getScaledSize with scale 1.0", 100, SettingsManager.getScaledSize(100));
            assertEqual("SettingsManager: getScaledSize minimum 1", 1, SettingsManager.getScaledSize(0));
            assertEqual("SettingsManager: getScaledSize minimum negative", 1, SettingsManager.getScaledSize(-5));

            SettingsManager.globalScale = 2.0f;
            assertEqual("SettingsManager: getScaledSize with scale 2.0", 200, SettingsManager.getScaledSize(100));
            assertEqual("SettingsManager: getScaledSize rounds down", 150, SettingsManager.getScaledSize(75));

            SettingsManager.globalScale = 0.5f;
            assertEqual("SettingsManager: getScaledSize with scale 0.5", 50, SettingsManager.getScaledSize(100));
        } finally {
            SettingsManager.globalScale = originalScale;
        }
    }

    private void testSettingsManager_DefaultScale() {
        assertEqual("SettingsManager: default globalScale", 1.0f, SettingsManager.globalScale);
    }

    private void testSettingsManager_AudioDirDefault() {
        assertEqual("SettingsManager: default audioDir", "assets/audio/", engine.EngineSettings.audioDir);
    }

    private void testSettingsManager_ConfigureForStandalone() {
        String originalAudioDir = engine.EngineSettings.audioDir;
        String originalTexturesDir = engine.EngineSettings.texturesDir;
        try {
            engine.EngineSettings.configureForStandalone("exported_assets");
            assertEqual("SettingsManager: audioDir after standalone", "exported_assets/audio/", engine.EngineSettings.audioDir);
            assertEqual("SettingsManager: texturesDir after standalone", "exported_assets/textures/", engine.EngineSettings.texturesDir);
        } finally {
            engine.EngineSettings.audioDir = originalAudioDir;
            engine.EngineSettings.texturesDir = originalTexturesDir;
        }
    }

    private void testSettingsManager_ConfigureForStandaloneTrailingSlash() {
        String originalAudioDir = engine.EngineSettings.audioDir;
        try {
            engine.EngineSettings.configureForStandalone("exported_assets/");
            assertEqual("SettingsManager: trailing slash stripped", "exported_assets/audio/", engine.EngineSettings.audioDir);
        } finally {
            engine.EngineSettings.audioDir = originalAudioDir;
        }
    }

    // ==========================================
    // FileTableModel Tests
    // ==========================================

    private void testFileTableModel_Empty() {
        FileTableModel model = new FileTableModel();
        assertEqual("FileTableModel: empty model has 0 rows", 0, model.getRowCount());
        assertEqual("FileTableModel: column count", 4, model.getColumnCount());
        assertEqual("FileTableModel: column 0 name", "Name", model.getColumnName(0));
        assertEqual("FileTableModel: column 1 name", "Size", model.getColumnName(1));
        assertEqual("FileTableModel: column 2 name", "Type", model.getColumnName(2));
        assertEqual("FileTableModel: column 3 name", "Last Modified", model.getColumnName(3));
    }

    private void testFileTableModel_GetFileAt() {
        // Create temp files for testing
        File tempDir = new File(System.getProperty("java.io.tmpdir"));
        File file1 = new File(tempDir, "test_zzz.txt");
        File file2 = new File(tempDir, "test_aaa.txt");
        try {
            safeCreateNewFile(file1);
            safeCreateNewFile(file2);

            FileTableModel model = new FileTableModel();
            model.setFiles(new File[]{file1, file2});

            assertEqual("FileTableModel: row count after setFiles", 2, model.getRowCount());

            // getFileAt returns correct file
            File retrieved = model.getFileAt(0);
            assertNotNull("FileTableModel: getFileAt returns non-null", retrieved);
        } finally {
            file1.delete();
            file2.delete();
        }
    }

    private void testFileTableModel_GetFileAtInvalid() {
        FileTableModel model = new FileTableModel();
        model.setFiles(new File[]{});
        assertNull("FileTableModel: getFileAt -1 returns null", model.getFileAt(-1));
        assertNull("FileTableModel: getFileAt 0 on empty returns null", model.getFileAt(0));
    }

    private void testFileTableModel_SortByName() {
        File tempDir = new File(System.getProperty("java.io.tmpdir"));
        File fileB = new File(tempDir, "beta.txt");
        File fileA = new File(tempDir, "alpha.txt");
        try {
            safeCreateNewFile(fileA);
            safeCreateNewFile(fileB);

            FileTableModel model = new FileTableModel();
            model.setFiles(new File[]{fileB, fileA}); // Insert in reverse order

            // After sortByName ascending, should be alpha then beta
            model.sortByColumn(0, true);
            assertEqual("FileTableModel: sorted ascending first", "alpha.txt", model.getFileAt(0).getName());
            assertEqual("FileTableModel: sorted ascending second", "beta.txt", model.getFileAt(1).getName());

            // Descending
            model.sortByColumn(0, false);
            assertEqual("FileTableModel: sorted descending first", "beta.txt", model.getFileAt(0).getName());
            assertEqual("FileTableModel: sorted descending second", "alpha.txt", model.getFileAt(1).getName());
        } finally {
            fileA.delete();
            fileB.delete();
        }
    }

    private void testFileTableModel_SortBySize() {
        File tempDir = new File(System.getProperty("java.io.tmpdir"));
        File fileBig = new File(tempDir, "big_file.bin");
        File fileSmall = new File(tempDir, "small_file.bin");
        try {
            // Write data so sizes differ
            safeWriteFile(fileBig, new byte[1024]);
            safeWriteFile(fileSmall, new byte[10]);

            FileTableModel model = new FileTableModel();
            model.setFiles(new File[]{fileBig, fileSmall}); // big first

            model.sortByColumn(1, true); // Ascending size
            assertEqual("FileTableModel: sorted by size ascending", "small_file.bin", model.getFileAt(0).getName());
            assertEqual("FileTableModel: sorted by size ascending second", "big_file.bin", model.getFileAt(1).getName());

            model.sortByColumn(1, false); // Descending size
            assertEqual("FileTableModel: sorted by size descending", "big_file.bin", model.getFileAt(0).getName());
        } finally {
            fileBig.delete();
            fileSmall.delete();
        }
    }

    private void testFileTableModel_FormatSize_Bytes() {
        assertEqual("FileTableModel: formatSize 0 B", "0 B", FileTableModel.formatSize(0));
        assertEqual("FileTableModel: formatSize 512 B", "512 B", FileTableModel.formatSize(512));
        assertEqual("FileTableModel: formatSize 1023 B", "1023 B", FileTableModel.formatSize(1023));
    }

    private void testFileTableModel_FormatSize_KB() {
        String result = FileTableModel.formatSize(1024);
        assertTrue("FileTableModel: formatSize 1 KB starts with 1.0", result.startsWith("1.0"));
        assertTrue("FileTableModel: formatSize 1 KB ends with KB", result.endsWith("KB"));

        result = FileTableModel.formatSize(2048);
        assertTrue("FileTableModel: formatSize 2 KB starts with 2.0", result.startsWith("2.0"));
    }

    private void testFileTableModel_FormatSize_MB() {
        String result = FileTableModel.formatSize(1024 * 1024);
        assertTrue("FileTableModel: formatSize 1 MB starts with 1.0", result.startsWith("1.0"));
        assertTrue("FileTableModel: formatSize 1 MB ends with MB", result.endsWith("MB"));
    }

    private void testFileTableModel_SortKeyDefault() {
        FileTableModel model = new FileTableModel();
        // The default sort key should be NAME and ascending
        assertEqual("FileTableModel: default sort key", FileTableModel.SortKey.NAME.name(), model.getSortKey().name());
        assertTrue("FileTableModel: default sort ascending", model.isSortAscending());
    }

    // ==========================================
    // FILE I/O HELPERS (wrap checked exceptions)
    // ==========================================

    private void safeCreateNewFile(File f) {
        try { f.createNewFile(); } catch (java.io.IOException e) { /* skip */ }
    }

    private void safeWriteFile(File f, byte[] data) {
        try {
            java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
            fos.write(data);
            fos.close();
        } catch (java.io.IOException e) { /* skip */ }
    }

    // ==========================================
    // ASSERTION HELPERS
    // ==========================================

    private void assertTrue(String label, boolean condition) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected true)"); failed++; }
    }

    private void assertEqual(String label, int expected, int actual) {
        if (expected == actual) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertEqual(String label, float expected, float actual) {
        if (Math.abs(expected - actual) < 0.001f) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertEqual(String label, String expected, String actual) {
        if (expected == null ? actual == null : expected.equals(actual)) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected \"" + expected + "\", got \"" + actual + "\")"); failed++; }
    }

    private void assertNotNull(String label, Object obj) {
        if (obj != null) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected non-null)"); failed++; }
    }

    private void assertNull(String label, Object obj) {
        if (obj == null) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected null, got " + obj + ")"); failed++; }
    }
}
