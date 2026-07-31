package testScripts;

import engine.assets.AssetDatabase;
import engine.assets.AssetDatabase.Category;
import engine.assets.AssetDatabase.AssetEntry;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for {@link engine.assets.AssetDatabase}.
 * <p>
 * Verifies that the asset registry scans the well-known folders, finds the
 * shipped demo assets, and that import/remove round-trips correctly.
 * Uses a temporary test file that is always cleaned up, so it never touches
 * real project assets.
 * </p>
 */
public class TestAssetDatabase {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestAssetDatabase ===");

        AssetDatabase.forceRefresh();

        testTexturesContainPlayerSheet();
        testSfxContainsDemoWav();
        testTilemapsContainsAllSubfolders();
        testTilemapConfigsContainsJson();
        testSlicingConfigs();
        testMusicFolderCreated();
        testImportAndRemoveRoundTrip();
        testNoneItemSentinel();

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
    // TEXTTURES
    // ==========================================

    private void testTexturesContainPlayerSheet() {
        AssetEntry entry = AssetDatabase.find(Category.TEXTURES, "playerSpriteSheet.png");
        check(entry != null, "Textures contains playerSpriteSheet.png");
        if (entry != null) {
            check(entry.relativePath.equals("playerSpriteSheet.png"),
                "playerSpriteSheet.png relativePath is 'playerSpriteSheet.png' (got: " + entry.relativePath + ")");
        }
    }

    // ==========================================
    // SFX (root audio files, backward compatible)
    // ==========================================

    private void testSfxContainsDemoWav() {
        AssetEntry entry = AssetDatabase.find(Category.SFX, "mixkit-fairy-arcade-sparkle-866.wav");
        check(entry != null, "SFX contains mixkit-fairy-arcade-sparkle-866.wav at audio root");
        if (entry != null) {
            check(entry.relativePath.equals("mixkit-fairy-arcade-sparkle-866.wav"),
                "SFX relativePath is the bare filename (got: " + entry.relativePath + ")");
        }
    }

    // ==========================================
    // TILEMAPS (recursive — subfolders included)
    // ==========================================

    private void testTilemapsContainsAllSubfolders() {
        // Everything under assets/tilemaps/ is a tilemap, even in subfolders.
        AssetEntry nested = AssetDatabase.find(Category.TILEMAPS, "Texture/TX Tileset Grass.png");
        check(nested != null, "Tilemaps includes nested subfolder asset Texture/TX Tileset Grass.png");
        if (nested != null) {
            check(nested.relativePath.equals("Texture/TX Tileset Grass.png"),
                "Tilemap nested relativePath preserves subfolder (got: " + nested.relativePath + ")");
        }
    }

    // ==========================================
    // TILEMAP CONFIGS
    // ==========================================

    private void testTilemapConfigsContainsJson() {
        AssetEntry entry = AssetDatabase.find(Category.TILEMAP_CONFIGS, "layered_tilemap_20x15.json");
        check(entry != null, "Tilemap Configs contains layered_tilemap_20x15.json");
        check(entry != null && entry.relativePath.equals("layered_tilemap_20x15.json"),
            "Tilemap config relativePath is the bare filename (got: "
                + (entry != null ? entry.relativePath : "null") + ")");
    }

    // ==========================================
    // SLICING CONFIGS
    // ==========================================

    private void testSlicingConfigs() {
        AssetEntry entry = AssetDatabase.find(Category.SLICING_CONFIGS, "playerSpriteSheet_slicing.json");
        check(entry != null, "Slicing Configs contains playerSpriteSheet_slicing.json");
    }

    // ==========================================
    // MUSIC FOLDER CREATED
    // ==========================================

    private void testMusicFolderCreated() {
        File musicDir = new File(Category.MUSIC.getBaseDir());
        check(musicDir.isDirectory(), "Music folder exists at " + Category.MUSIC.getBaseDir());
    }

    // ==========================================
    // IMPORT / REMOVE ROUND TRIP
    // ==========================================

    private void testImportAndRemoveRoundTrip() {
        // Create a temporary texture file, import it, verify, then remove it.
        File tmp = new File("build/_assetdb_test.png");
        try {
            if (!tmp.getParentFile().exists()) tmp.getParentFile().mkdirs();
            try (FileWriter w = new FileWriter(tmp)) {
                w.write("not a real png but the scanner only checks extensions");
            }

            String importedPath = AssetDatabase.importFile(Category.TEXTURES, tmp);
            check(importedPath != null, "importFile returns a relative path");
            if (importedPath != null) {
                check(AssetDatabase.find(Category.TEXTURES, importedPath) != null,
                    "Imported asset is discoverable: " + importedPath);

                AssetEntry imported = AssetDatabase.find(Category.TEXTURES, importedPath);
                if (imported != null) {
                    boolean removed = AssetDatabase.removeEntry(imported);
                    check(removed, "Imported asset can be removed from disk");
                    check(AssetDatabase.find(Category.TEXTURES, importedPath) == null,
                        "Removed asset no longer appears in the registry");
                }
            }
        } catch (IOException e) {
            results.add("  FAIL: import/remove round trip threw: " + e.getMessage());
            failed++;
        } finally {
            if (tmp.exists()) tmp.delete();
        }
    }

    // ==========================================
    // NONE SENTINEL
    // ==========================================

    private void testNoneItemSentinel() {
        check(AssetDatabase.NONE_ITEM.equals("(None)"),
            "NONE_ITEM constant is '(None)'");
    }
}