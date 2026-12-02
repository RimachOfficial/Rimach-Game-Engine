package engine;


import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * A static texture cache that loads PNG/JPG images from disk and caches them
 * in memory for efficient reuse across SpriteComponents.
 * <p>
 * All texture paths are resolved relative to {@link SettingsManager#texturesDir}.
 * </p>
 *
 * <h3>Mipmap Support</h3>
 * <p>
 * When a texture is loaded with the {@code generateMipmaps} parameter set to
 * {@code true}, a chain of progressively smaller copies is generated (each
 * half the size of the previous, down to 1×1). The mip chain is stored
 * alongside the full-resolution image. When {@link #getOrLoadTexture(String, float)}
 * is called with a requested scale factor, the nearest matching mip level is
 * returned, reducing aliasing when rendering at small scales.
 * </p>
 *
 * <h3>LRU Cache Limit</h3>
 * <p>
 * To prevent unbounded memory growth, the texture cache enforces a maximum
 * number of entries ({@link #MAX_CACHE_ENTRIES}). When the cache exceeds this
 * limit, the least recently used textures are evicted. Accessed textures are
 * moved to the front of the LRU queue.
 * </p>
 */
public final class TextureManager {

    /** Maximum number of textures in the cache (LRU eviction prevents unbounded growth). */
    private static final int MAX_CACHE_ENTRIES = 256;

    /**
     * Main texture cache. For textures with mipmaps, the value is a
     * {@link TextureEntry} containing the full image and mip chain.
     * For textures without mipmaps, the value is the raw {@link BufferedImage}
     * (for backward compatibility).
     */
    private static final LinkedHashMap<String, Object> textureCache =
        new LinkedHashMap<String, Object>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Object> eldest) {
                if (size() > MAX_CACHE_ENTRIES) {
                    // Flush the evicted image to free native memory
                    Object val = eldest.getValue();
                    if (val instanceof BufferedImage) {
                        ((BufferedImage) val).flush();
                    } else if (val instanceof TextureEntry) {
                        ((TextureEntry) val).dispose();
                    }
                    EngineLog.info("TextureManager: LRU evicted '" + eldest.getKey()
                        + "' (cache size: " + size() + ")");
                    return true;
                }
                return false;
            }
        };

    private TextureManager() {} // prevent instantiation

    // ==========================================
    // LOADING (backward-compatible)
    // ==========================================

    /**
     * Loads a texture from the given path (relative to the textures directory)
     * and caches it. If already cached, returns the cached image.
     * <p>
     * This is the backward-compatible method that does not generate mipmaps.
     *
     * @param path relative path to the texture file (e.g. "player/idle.png")
     * @return the loaded BufferedImage, or null if the file could not be loaded
     */
    public static synchronized BufferedImage loadTexture(String path) {
        return loadTexture(path, false);
    }

    /**
     * Loads a texture from the given path (relative to the textures directory)
     * and optionally generates a mipmap chain.
     * <p>
     * If already cached, returns the cached image regardless of the
     * {@code generateMipmaps} flag. To regenerate mipmaps, call
     * {@link #unloadTexture(String)} first.
     *
     * @param path            relative path to the texture file
     * @param generateMipmaps if true, generate a scaled-down mip chain
     * @return the loaded BufferedImage (full resolution), or null on failure
     */
    public static synchronized BufferedImage loadTexture(String path, boolean generateMipmaps) {
        if (path == null || path.isEmpty()) return null;

        // Return cached version if exists
        Object cached = textureCache.get(path);
        if (cached != null) {
            if (cached instanceof BufferedImage) {
                return (BufferedImage) cached;
            } else if (cached instanceof TextureEntry) {
                return ((TextureEntry) cached).fullImage;
            }
            // null marker — remove and retry
            textureCache.remove(path);
        }

        // Build absolute path from the configured textures directory
        String fullPath = engine.EngineSettings.texturesDir + path;
        File file = new File(fullPath);

        if (!file.exists()) {
            EngineLog.info("TextureManager: File not found: " + fullPath);
            textureCache.put(path, null); // Cache null to avoid repeated failed lookups
            return null;
        }

        try {
            BufferedImage image = ImageIO.read(file);
            if (image == null) {
                EngineLog.info("TextureManager: Failed to decode image (unsupported format?): " + fullPath);
                textureCache.put(path, null);
                return null;
            }

            if (generateMipmaps) {
                TextureEntry entry = new TextureEntry(image, generateMipChain(image));
                textureCache.put(path, entry);
            } else {
                textureCache.put(path, image);
            }
            return image;
        } catch (IOException e) {
            EngineLog.info("TextureManager: IO error loading " + fullPath + ": " + e.getMessage());
            textureCache.put(path, null);
            return null;
        }
    }

    // ==========================================
    // CACHE ACCESS (backward-compatible)
    // ==========================================

    /**
     * Returns a previously loaded texture from the cache, or null if not loaded.
     * Does <b>not</b> attempt to load the texture from disk.
     * <p>
     * This is the backward-compatible method. For textures loaded with mipmaps,
     * the full-resolution image is returned.
     *
     * @param path the relative texture path used during loading
     * @return the cached BufferedImage (full resolution), or null
     */
    public static synchronized BufferedImage getTexture(String path) {
        if (path == null || path.isEmpty()) return null;
        Object cached = textureCache.get(path);
        if (cached instanceof BufferedImage) {
            return (BufferedImage) cached;
        } else if (cached instanceof TextureEntry) {
            return ((TextureEntry) cached).fullImage;
        }
        return null;
    }

    /**
     * Ensures a texture is in the cache. If it isn't, loads it from disk
     * (without mipmaps).
     * <p>
     * This is the backward-compatible method.
     *
     * @param path relative path to the texture file
     * @return the BufferedImage (full resolution), or null if loading failed
     */
    public static synchronized BufferedImage getOrLoadTexture(String path) {
        BufferedImage img = getTexture(path);
        if (img != null) return img;
        return loadTexture(path, false);
    }

    /**
     * Returns a texture at a scale factor, selecting the nearest mip level
     * if mipmaps were generated.
     * <p>
     * If the texture was loaded without mipmaps, the full-resolution image is
     * returned regardless of {@code requestedScale}. If the texture is not
     * cached, it is loaded from disk (without mipmaps).
     *
     * @param path           relative path to the texture file
     * @param requestedScale the desired scale factor (e.g. 0.25 for quarter size)
     * @return a BufferedImage at the nearest mip level, or the full image if
     *         no mipmaps are available
     */
    public static synchronized BufferedImage getOrLoadTexture(String path, float requestedScale) {
        if (path == null || path.isEmpty()) return null;

        Object cached = textureCache.get(path);
        if (cached == null) {
            // Load without mipmaps
            return loadTexture(path, false);
        }

        if (cached instanceof BufferedImage) {
            // No mipmaps — return full image
            return (BufferedImage) cached;
        }

        if (cached instanceof TextureEntry entry) {
            if (entry.mipChain == null || entry.mipChain.isEmpty()) {
                return entry.fullImage;
            }
            // Find nearest mip level based on requested scale
            int level = nearestMipLevel(requestedScale, entry.mipChain.size());
            return entry.mipChain.get(level);
        }

        return null;
    }

    // ==========================================
    // PRELOADING
    // ==========================================

    /**
     * Preloads all PNG and JPG files from a subdirectory within the textures directory.
     * Files are cached under their relative path from the textures root.
     *
     * @param relativeDirPath subdirectory relative to {@link SettingsManager#texturesDir}
     */
    public static synchronized void preloadDirectory(String relativeDirPath) {
        preloadDirectory(relativeDirPath, false);
    }

    /**
     * Preloads all PNG and JPG files from a subdirectory, optionally generating mipmaps.
     *
     * @param relativeDirPath subdirectory relative to {@link SettingsManager#texturesDir}
     * @param generateMipmaps if true, generate mip chains for each loaded texture
     */
    public static synchronized void preloadDirectory(String relativeDirPath, boolean generateMipmaps) {
        String dirPath = engine.EngineSettings.texturesDir + relativeDirPath;
        File dir = new File(dirPath);
        if (!dir.isDirectory()) {
            EngineLog.info("TextureManager: Directory not found: " + dirPath);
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
            if (loadTexture(relativePath, generateMipmaps) != null) count++;
        }
        EngineLog.info("TextureManager: Preloaded " + count + " textures from " + relativeDirPath);
    }

    // ==========================================
    // CACHE MANAGEMENT
    // ==========================================

    /**
     * Removes a specific texture from the cache. The next access will reload it from disk.
     *
     * @param path the relative path of the texture to remove
     */
    public static synchronized void unloadTexture(String path) {
        if (path == null) return;
        Object removed = textureCache.remove(path);
        if (removed instanceof BufferedImage) {
            ((BufferedImage) removed).flush();
        } else if (removed instanceof TextureEntry) {
            ((TextureEntry) removed).dispose();
        }
    }

    /**
     * Clears the entire texture cache. All textures will be reloaded from disk on next access.
     * Call this if textures on disk have changed and need to be refreshed.
     */
    public static synchronized void clearCache() {
        for (Object val : textureCache.values()) {
            if (val instanceof BufferedImage) {
                ((BufferedImage) val).flush();
            } else if (val instanceof TextureEntry) {
                ((TextureEntry) val).dispose();
            }
        }
        textureCache.clear();
    }

    /**
     * Returns the number of textures currently cached.
     */
    public static synchronized int getCacheSize() {
        return textureCache.size();
    }

    /**
     * Returns the maximum number of textures the cache can hold before
     * LRU eviction begins.
     */
    public static int getMaxCacheEntries() {
        return MAX_CACHE_ENTRIES;
    }

    // ==========================================
    // MIPMAP GENERATION
    // ==========================================

    /**
     * Generates a mipmap chain by repeatedly halving the image dimensions.
     *
     * @param fullImage the full-resolution source image
     * @return a list of progressively smaller images, starting from the next level
     *         (not including the full image itself)
     */
    private static List<BufferedImage> generateMipChain(BufferedImage fullImage) {
        List<BufferedImage> chain = new ArrayList<>();
        int w = fullImage.getWidth() / 2;
        int h = fullImage.getHeight() / 2;

        while (w >= 1 && h >= 1) {
            BufferedImage mip = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g2 = mip.createGraphics();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(fullImage, 0, 0, w, h, null);
            g2.dispose();
            chain.add(mip);
            w /= 2;
            h /= 2;
        }
        return chain;
    }

    /**
     * Finds the nearest mip level index for a given scale factor.
     * Level 0 corresponds to the first mip (half resolution), level 1 to quarter, etc.
     *
     * @param scale   the desired scale factor
     * @param numLevels the number of mip levels available
     * @return the nearest mip level index (clamped to valid range)
     */
    private static int nearestMipLevel(float scale, int numLevels) {
        if (scale >= 0.75f) return 0; // closest to full res is mip 0
        // Determine the ideal level based on scale
        // scale 0.5 → level 0 (half), scale 0.25 → level 1 (quarter), etc.
        float idealLevel = (float) (-Math.log(scale) / Math.log(2) - 1); // -1 because level 0 is half
        int level = Math.round(idealLevel);
        return Math.max(0, Math.min(level, numLevels - 1));
    }

    // ==========================================
    // TEXTURE ENTRY (full image + mip chain)
    // ==========================================

    /**
     * Internal container for a texture with an optional mipmap chain.
     */
    private static final class TextureEntry {
        final BufferedImage fullImage;
        final List<BufferedImage> mipChain;

        TextureEntry(BufferedImage fullImage, List<BufferedImage> mipChain) {
            this.fullImage = fullImage;
            this.mipChain = mipChain;
        }

        void dispose() {
            fullImage.flush();
            if (mipChain != null) {
                for (BufferedImage mip : mipChain) {
                    mip.flush();
                }
            }
        }
    }
}
