package engine;

/**
 * Runtime settings shared by the engine, the editor and the standalone player:
 * asset folders and audio volumes.
 * <p>
 * The editor's {@code SettingsManager} loads and saves the volumes in
 * {@code settings.properties}; the standalone player points the asset folders
 * at an exported game's assets with {@link #configureForStandalone(String)}.
 * </p>
 */
public final class EngineSettings {

    private EngineSettings() {}

    /** Master volume (0.0 to 1.0). */
    public static float masterVolume = 1.0f;
    /** Sound effects volume (0.0 to 1.0). */
    public static float sfxVolume = 1.0f;
    /** Music volume (0.0 to 1.0). */
    public static float musicVolume = 1.0f;

    /** Folder for sprite textures. */
    public static String texturesDir = "assets/textures/";
    /** Folder for sprite-sheet slicing configs. */
    public static String slicingConfigsDir = "assets/slicing_configs/";
    /** Folder for tileset images. */
    public static String tilemapsDir = "assets/tilemaps/";
    /** Folder for tilemap JSON configs. */
    public static String tilemapConfigsDir = "assets/tilemap_configs/";
    /** Folder for audio (sound effects at the root, music in {@code music/}). */
    public static String audioDir = "assets/audio/";

    /**
     * Points every asset folder at an exported game's asset root.
     *
     * @param assetsRoot the folder that contains textures/, audio/, tilemaps/ and so on
     */
    public static void configureForStandalone(String assetsRoot) {
        String base = assetsRoot;
        if (base.endsWith("/") || base.endsWith("\\")) {
            base = base.substring(0, base.length() - 1);
        }
        texturesDir       = base + "/textures/";
        slicingConfigsDir = base + "/slicing_configs/";
        tilemapsDir       = base + "/tilemaps/";
        tilemapConfigsDir = base + "/tilemap_configs/";
        audioDir          = base + "/audio/";
    }
}
