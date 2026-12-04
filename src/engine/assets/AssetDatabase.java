package engine.assets;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;

/**
 * Central asset registry for the editor (RPG-Maker style asset management).
 * <p>
 * Scans the well-known asset folders under {@code assets/} into categorized
 * lists so the editor UI can show "already imported" assets and let the user
 * pick them by name — no manual path typing in the inspector.
 * </p>
 *
 * <h3>Categories</h3>
 * <ul>
 *   <li>{@link Category#TEXTURES} — {@code assets/textures/} (recursive, images)</li>
 *   <li>{@link Category#SFX} — {@code assets/audio/} root level (backward compatible WAVs)</li>
 *   <li>{@link Category#MUSIC} — {@code assets/audio/music/} (recursive WAVs)</li>
 *   <li>{@link Category#TILEMAPS} — {@code assets/tilemaps/} (recursive — everything is a tilemap regardless of subfolders)</li>
 *   <li>{@link Category#TILEMAP_CONFIGS} — {@code assets/tilemap_configs/} + JSON files under {@code assets/tilemaps/}</li>
 *   <li>{@link Category#SLICING_CONFIGS} — {@code assets/slicing_configs/} (JSON)</li>
 * </ul>
 *
 * <p>
 * Asset entries store a stable <em>relative path</em> that is what gets
 * persisted into scene JSON. The relative paths are resolved by the engine
 * components at runtime (e.g. {@code texturesDir + path} for sprites,
 * {@code audioDir + path} for audio, configs dir lookup for tilemaps).
 * </p>
 *
 * <p>Pure Java, no GUI — editor UI lives in {@code main.*}.</p>
 */
public final class AssetDatabase {

    /** Asset categories managed by the editor. */
    public enum Category {
        /** Image files under {@code assets/textures/}. */
        TEXTURES("Textures", "assets/textures/", "png", "jpg", "jpeg"),
        /** WAV files at the root of {@code assets/audio/} (short one-shot sounds). */
        SFX("SFX", "assets/audio/", "wav"),
        /** WAV files under {@code assets/audio/music/} (long looping tracks). */
        MUSIC("Music", "assets/audio/music/", "wav"),
        /** Tilemap tileset images under {@code assets/tilemaps/} (any subfolder). */
        TILEMAPS("Tilemaps", "assets/tilemaps/", "png", "jpg", "jpeg"),
        /** Tilemap JSON config files (from {@code assets/tilemap_configs/} and {@code assets/tilemaps/}). */
        TILEMAP_CONFIGS("Tilemap Configs", "assets/tilemap_configs/", "json"),
        /** Sprite-sheet slicing JSON configs. */
        SLICING_CONFIGS("Slicing Configs", "assets/slicing_configs/", "json");

        private final String displayName;
        private final String baseDir;
        private final String[] extensions;

        Category(String displayName, String baseDir, String... extensions) {
            this.displayName = displayName;
            this.baseDir = baseDir;
            this.extensions = extensions;
        }

        /** Human-readable label (e.g. "Tilemap Configs"). */
        public String getDisplayName() {
            return displayName;
        }

        /** Base directory for this category, relative to the project root. */
        public String getBaseDir() {
            return baseDir;
        }

        /** File extensions accepted for this category (lowercase, no dot). */
        public String[] getExtensions() {
            return extensions;
        }
    }

    /** A single imported asset registration. */
    public static final class AssetEntry {
        /** Category this asset belongs to. */
        public final Category category;

        /** Display name (file name without directory). */
        public final String name;

        /** Stable path stored in scenes — relative to the category base (or project root for tilemap configs). */
        public final String relativePath;

        /** The file on disk. */
        public final File file;

        /** Last modified time at scan time. */
        public final long lastModified;

        AssetEntry(Category category, String name, String relativePath, File file) {
            this.category = category;
            this.name = name;
            this.relativePath = relativePath;
            this.file = file;
            this.lastModified = file.lastModified();
        }
    }

    /** Sentinel combo item representing "no asset selected". */
    public static final String NONE_ITEM = "(None)";

    private static final EnumMap<Category, List<AssetEntry>> registry = new EnumMap<>(Category.class);
    private static long lastRefreshTime = 0L;

    /** Minimum interval (ms) between physical refreshes. */
    private static final long REFRESH_THROTTLE_MS = 250L;

    private AssetDatabase() {}

    // ==========================================
    // REFRESH / SCAN
    // ==========================================

    /**
     * Rescans all asset folders. Throttled so that repeatedly opening
     * inspector dropdowns in the same frame/session does not re-scan the disk
     * every time. Call {@link #forceRefresh()} after imports/removals.
     */
    public static void refresh() {
        long now = System.currentTimeMillis();
        if (now - lastRefreshTime < REFRESH_THROTTLE_MS && !registry.isEmpty()) {
            return;
        }
        forceRefresh();
    }

    /** Always rescans the asset folders, ignoring the throttle. */
    public static void forceRefresh() {
        registry.clear();
        for (Category cat : Category.values()) {
            registry.put(cat, scanCategory(cat));
        }
        lastRefreshTime = System.currentTimeMillis();
    }

    private static List<AssetEntry> scanCategory(Category cat) {
        List<AssetEntry> result = new ArrayList<>();
        String base = cat.getBaseDir();

        // MUSIC lives in a subfolder that may not exist yet — create it so the manager can import into it.
        if (cat == Category.MUSIC) {
            new File(base).mkdirs();
        }

        File root = new File(base);
        if (!root.isDirectory()) {
            return result;
        }

        if (cat == Category.SFX) {
            // Root-level only — do not descend into music/ (or any other subfolder).
            scanSingleLevel(root, base, cat, result, false);
        } else if (cat == Category.TILEMAP_CONFIGS) {
            // Configs come from tilemap_configs/ plus any JSON found under tilemaps/.
            scanRecursive(root, base, cat, result);
            File tilemapsJsonRoot = new File(Category.TILEMAPS.getBaseDir());
            scanRecursive(tilemapsJsonRoot, Category.TILEMAPS.getBaseDir(), cat, result);
        } else {
            scanRecursive(root, base, cat, result);
        }

        Collections.sort(result, (a, b) -> a.relativePath.compareToIgnoreCase(b.relativePath));
        return result;
    }

    private static void scanRecursive(File dir, String baseDir, Category cat, List<AssetEntry> out) {
        if (dir == null || !dir.isDirectory()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                scanRecursive(child, baseDir, cat, out);
            } else if (matchesExtension(child, cat.getExtensions())) {
                out.add(buildEntry(child, baseDir, cat));
            }
        }
    }

    private static void scanSingleLevel(File dir, String baseDir, Category cat, List<AssetEntry> out, boolean recursive) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                if (recursive) scanSingleLevel(child, baseDir, cat, out, true);
                continue;
            }
            if (matchesExtension(child, cat.getExtensions())) {
                out.add(buildEntry(child, baseDir, cat));
            }
        }
    }

    private static boolean matchesExtension(File f, String[] extensions) {
        String lower = f.getName().toLowerCase();
        for (String ext : extensions) {
            if (lower.endsWith("." + ext)) return true;
        }
        return false;
    }

    /**
     * Builds an entry. The stored {@code relativePath} is chosen so that the
     * engine components can resolve it at runtime:
     * <ul>
     *   <li>Most categories: path relative to the category base dir.</li>
     *   <li>Tilemap configs found outside {@code tilemap_configs/}: path relative to project root
     *       (so {@code TilemapComponent.resolveTilemapFile} can find it as-is).</li>
     * </ul>
     */
    private static AssetEntry buildEntry(File file, String baseDir, Category cat) {
        String absBase = new File(baseDir).getAbsolutePath();
        String absFile = file.getAbsolutePath();
        String relative;

        if (absFile.startsWith(absBase)) {
            relative = absFile.substring(absBase.length());
            if (relative.startsWith("/") || relative.startsWith("\\")) {
                relative = relative.substring(1);
            }
        } else {
            // Fall back to project-relative path
            relative = file.getPath().replace('\\', '/');
        }

        // For tilemap configs outside the configs dir (e.g. JSON in assets/tilemaps/),
        // store a project-root relative path so resolveTilemapFile() finds it directly.
        if (cat == Category.TILEMAP_CONFIGS && absFile.startsWith(new File(Category.TILEMAPS.getBaseDir()).getAbsolutePath())) {
            relative = file.getPath().replace('\\', '/');
        }

        // Asset paths always use '/', also on Windows
        return new AssetEntry(cat, file.getName(), relative.replace('\\', '/'), file);
    }

    // ==========================================
    // QUERY API
    // ==========================================

    /** Returns all registered asset entries for a category (never null). */
    public static List<AssetEntry> getEntries(Category cat) {
        refresh();
        return registry.getOrDefault(cat, Collections.emptyList());
    }

    /**
     * Returns the stable relative paths for a category, sorted for display.
     * Each string is what gets persisted into scene JSON fields.
     */
    public static List<String> getRelativePaths(Category cat) {
        List<String> paths = new ArrayList<>();
        for (AssetEntry e : getEntries(cat)) {
            paths.add(e.relativePath);
        }
        return paths;
    }

    /** Returns file names only, sorted — good for simple listeners. */
    public static List<String> getNames(Category cat) {
        List<String> names = new ArrayList<>();
        for (AssetEntry e : getEntries(cat)) {
            names.add(e.name);
        }
        return names;
    }

    /**
     * Finds an entry by name (or by relative path) within a category.
     *
     * @return the matching entry, or null
     */
    public static AssetEntry find(Category cat, String nameOrRelativePath) {
        if (nameOrRelativePath == null || nameOrRelativePath.isEmpty()) return null;
        for (AssetEntry e : getEntries(cat)) {
            if (e.relativePath.equals(nameOrRelativePath) || e.name.equals(nameOrRelativePath)) {
                return e;
            }
        }
        return null;
    }

    /** Returns true if any asset exists in the given category. */
    public static boolean hasAssets(Category cat) {
        return !getEntries(cat).isEmpty();
    }

    /** Returns the total count of tracked assets across all categories. */
    public static int getTotalAssetCount() {
        int total = 0;
        for (Category cat : Category.values()) {
            total += getEntries(cat).size();
        }
        return total;
    }

    // ==========================================
    // IMPORT / REMOVE
    // ==========================================

    /**
     * Imports (copies) an external file into the given category's folder.
     * <p>
     * For {@link Category#SFX} the file is copied to the root of
     * {@code assets/audio/}; for {@link Category#MUSIC} it is copied into
     * {@code assets/audio/music/}. For other categories it is copied into the
     * category's base directory.
     * </p>
     *
     * @param cat    destination category
     * @param source the file to import (kept untouched)
     * @return the new relative path (as stored in scenes), or null on failure
     */
    public static String importFile(Category cat, File source) {
        if (source == null || !source.isFile()) return null;

        // Ensure target directory exists
        File targetDir = new File(cat.getBaseDir());
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            return null;
        }

        String fileName = source.getName();
        File dest = new File(targetDir, fileName);

        // Deduplicate names (foo.png -> foo (1).png)
        int counter = 1;
        while (dest.exists()) {
            int dot = fileName.lastIndexOf('.');
            String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
            String ext = dot > 0 ? fileName.substring(dot) : "";
            dest = new File(targetDir, stem + " (" + counter + ")" + ext);
            counter++;
        }

        try (FileInputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[8192];
            int read;
            while ((read = in.read(buf)) >= 0) {
                out.write(buf, 0, read);
            }
        } catch (IOException e) {
            System.err.println("AssetDatabase: Import failed for " + source.getPath() + ": " + e.getMessage());
            return null;
        }

        forceRefresh();
        return buildEntry(dest, cat.getBaseDir(), cat).relativePath;
    }

    /**
     * Removes an imported asset from disk after confirmation (caller handles confirm UI).
     *
     * @return true if the file was deleted
     */
    public static boolean removeEntry(AssetEntry entry) {
        if (entry == null || entry.file == null || !entry.file.isFile()) return false;
        boolean ok = entry.file.delete();
        if (ok) forceRefresh();
        return ok;
    }

    // ==========================================
    // PATH RESOLUTION HELPERS
    // ==========================================

    /**
     * Resolves a stored relative path for a category to an absolute File, or
     * null if the file does not exist.
     *
     * @param cat          the category the path belongs to
     * @param relativePath the stored relative path (e.g. "player.png", "music/track.wav")
     */
    public static File resolveFile(Category cat, String relativePath) {
        if (relativePath == null || relativePath.isEmpty()) return null;
        File f = new File(cat.getBaseDir() + relativePath);
        if (f.exists()) return f;
        // Fallback: project-root relative (used by tilemap configs from tilemaps/)
        File alt = new File(relativePath);
        if (alt.exists()) return alt;
        return null;
    }

    /** Best-effort absolute path for display, or the raw relative path. */
    public static String toAbsolutePath(Category cat, String relativePath) {
        File f = resolveFile(cat, relativePath);
        return f != null ? f.getAbsolutePath() : relativePath;
    }

    /**
     * Ensures all category base folders exist (called once at editor startup).
     */
    public static void ensureDirectories() {
        for (Category cat : Category.values()) {
            new File(cat.getBaseDir()).mkdirs();
        }
    }
}