package engine;

/**
 * Runtime settings shared by the engine, the editor and the standalone player:
 * asset folders, audio volumes and frame pacing.
 * <p>
 * The project's {@code settings.properties} holds the volumes and frame pacing
 * ({@link #readFrom} and {@link #writeTo}). The editor saves it, export copies
 * it next to the game, and the standalone player loads it, so an exported game
 * uses what was chosen in the editor. The standalone player also points the
 * asset folders at the game's assets with {@link #configureForStandalone(String)}.
 * </p>
 */
public final class EngineSettings {

    private EngineSettings() {}

    /**
     * Width of the game's design resolution: the size, in game pixels, that the
     * camera's view and screen UI are laid out in. The window and the render
     * resolution scale this up or down, so the game looks the same at any size.
     */
    public static int designWidth = 768;
    /** Height of the game's design resolution (see {@link #designWidth}). */
    public static int designHeight = 432;

    /** Master volume (0.0 to 1.0). */
    public static float masterVolume = 1.0f;
    /** Sound effects volume (0.0 to 1.0). */
    public static float sfxVolume = 1.0f;
    /** Music volume (0.0 to 1.0). */
    public static float musicVolume = 1.0f;

    /** How game loops wait between frames (saved as {@code framePacing}). */
    public static engine.timing.FramePacing framePacing = engine.timing.FramePacing.PARK_NANOS;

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
    /** Folder for prefabs (objects saved to their own file). */
    public static String prefabsDir = "assets/prefabs/";

    /**
     * Reads the engine's project settings (volumes and frame pacing) from
     * properties, keeping the current value for any missing or invalid key.
     *
     * @param props the loaded {@code settings.properties}
     */
    public static void readFrom(java.util.Properties props) {
        masterVolume = parseFloat(props.getProperty("masterVolume"), masterVolume);
        sfxVolume = parseFloat(props.getProperty("sfxVolume"), sfxVolume);
        musicVolume = parseFloat(props.getProperty("musicVolume"), musicVolume);
        String pacing = props.getProperty("framePacing");
        if (pacing != null) framePacing = engine.timing.FramePacing.parse(pacing);
    }

    /**
     * Writes the engine's project settings (volumes and frame pacing) into properties.
     *
     * @param props the properties to be saved as {@code settings.properties}
     */
    public static void writeTo(java.util.Properties props) {
        props.setProperty("masterVolume", String.valueOf(masterVolume));
        props.setProperty("sfxVolume", String.valueOf(sfxVolume));
        props.setProperty("musicVolume", String.valueOf(musicVolume));
        props.setProperty("framePacing", framePacing.name());
    }

    private static float parseFloat(String value, float fallback) {
        if (value == null) return fallback;
        try {
            return Float.parseFloat(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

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
        prefabsDir        = base + "/prefabs/";
    }
}
