package engine;

/**
 * The engine's release number, shown in the editor's title bar.
 */
public final class EngineVersion {

    private EngineVersion() {}

    /** The engine release, as {@code major.minor.patch}. */
    public static final String VERSION = "1.0.0";

    /** The window title for the editor: the engine's name and version. */
    public static String title() {
        return "Rimach Engine " + VERSION;
    }

    /** The window title for the editor with the open scene's name after it. */
    public static String title(String sceneName) {
        if (sceneName == null || sceneName.isEmpty()) return title();
        return title() + " - " + sceneName;
    }
}
