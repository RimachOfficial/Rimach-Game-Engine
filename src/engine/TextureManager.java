package engine;

import main.ConsolePanel;
import main.SettingsManager;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;

/**
 * A static texture cache that loads PNG/JPG images from disk and caches them
 * in memory for efficient reuse across SpriteComponents.
 * <p>
 * All texture paths are resolved relative to {@link SettingsManager#texturesDir}.
 * </p>
 */
public final class TextureManager {

    private static final HashMap<String, BufferedImage> textureCache = new HashMap<>();

    private TextureManager() {} // prevent instantiation

    /**
     * Loads a texture from the given path (relative to the textures directory)
     * and caches it. If already cached, returns the cached image.
     *
     * @param path relative path to the texture file (e.g. "player/idle.png")
     * @return the loaded BufferedImage, or null if the file could not be loaded
     */
    public static BufferedImage loadTexture(String path) {
        if (path == null || path.isEmpty()) return null;

        // Return cached version if exists
        if (textureCache.containsKey(path)) {
            BufferedImage cached = textureCache.get(path);
            if (cached != null) return cached;
            // Cache contains a null marker for previously failed loads — remove and retry
            textureCache.remove(path);
        }

        // Build absolute path from the configured textures directory
        String fullPath = SettingsManager.texturesDir + path;
        File file = new File(fullPath);

        if (!file.exists()) {
            ConsolePanel.writeLine("TextureManager: File not found: " + fullPath);
            textureCache.put(path, null); // Cache null to avoid repeated failed lookups
            return null;
        }

        try {
            BufferedImage image = ImageIO.read(file);
            if (image == null) {
                ConsolePanel.writeLine("TextureManager: Failed to decode image (unsupported format?): " + fullPath);
                textureCache.put(path, null);
                return null;
            }
            textureCache.put(path, image);
            return image;
        } catch (IOException e) {
            ConsolePanel.writeLine("TextureManager: IO error loading " + fullPath + ": " + e.getMessage());
            textureCache.put(path, null);
            return null;
        }
    }

    /**
     * Returns a previously loaded texture from the cache, or null if not loaded.
     * Does <b>not</b> attempt to load the texture from disk.
     *
     * @param path the relative texture path used during {@link #loadTexture(String)}
     * @return the cached BufferedImage, or null
     */
    public static BufferedImage getTexture(String path) {
        if (path == null || path.isEmpty()) return null;
        return textureCache.get(path);
    }

    /**
     * Ensures a texture is in the cache. If it isn't, loads it from disk.
     * Convenience method equivalent to {@link #loadTexture(String)}.
     *
     * @param path relative path to the texture file
     * @return the BufferedImage, or null if loading failed
     */
    public static BufferedImage getOrLoadTexture(String path) {
        BufferedImage img = getTexture(path);
        if (img != null) return img;
        return loadTexture(path);
    }

    /**
     * Preloads all PNG and JPG files from a subdirectory within the textures directory.
     * Files are cached under their relative path from the textures root.
     *
     * @param relativeDirPath subdirectory relative to {@link SettingsManager#texturesDir}
     */
    public static void preloadDirectory(String relativeDirPath) {
        String dirPath = SettingsManager.texturesDir + relativeDirPath;
        File dir = new File(dirPath);
        if (!dir.isDirectory()) {
            ConsolePanel.writeLine("TextureManager: Directory not found: " + dirPath);
            return;
        }

        File[] files = dir.listFiles((d, name) -> {
            String lower = name.toLowerCase();
            return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg");
        });

        if (files == null) return;

        int count = 0;
        for (File file : files) {
            String relativePath = relativeDirPath.isEmpty()
                    ? file.getName()
                    : relativeDirPath + "/" + file.getName();
            if (loadTexture(relativePath) != null) count++;
        }
        ConsolePanel.writeLine("TextureManager: Preloaded " + count + " textures from " + relativeDirPath);
    }

    /**
     * Removes a specific texture from the cache. The next access will reload it from disk.
     *
     * @param path the relative path of the texture to remove
     */
    public static void unloadTexture(String path) {
        if (path != null) {
            textureCache.remove(path);
        }
    }

    /**
     * Clears the entire texture cache. All textures will be reloaded from disk on next access.
     * Call this if textures on disk have changed and need to be refreshed.
     */
    public static void clearCache() {
        textureCache.clear();
    }

    /**
     * Returns the number of textures currently cached.
     */
    public static int getCacheSize() {
        return textureCache.size();
    }
}