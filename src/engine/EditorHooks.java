package engine;

import java.util.function.IntSupplier;

/**
 * Lets runtime code ask about the editor without depending on editor classes.
 * <p>
 * The editor sets {@link #setEditorActive(boolean)} to {@code true} at startup
 * and installs a supplier for the selected viewport tab. In a standalone or
 * server JVM nothing is installed, so {@link #isEditorActive()} is false and
 * {@link #getViewportTab()} is {@link #TAB_NONE}.
 * </p>
 * <p>
 * Runtime code must never touch editor singletons directly: initializing the
 * editor's main class builds the whole Swing UI and can deadlock a standalone
 * client against Swing's tree lock.
 * </p>
 */
public final class EditorHooks {

    /** No editor viewport (standalone player or server). */
    public static final int TAB_NONE = -1;
    /** The editor's Scene Editor tab. */
    public static final int TAB_SCENE_EDITOR = 0;
    /** The editor's Game Preview tab. */
    public static final int TAB_GAME_PREVIEW = 1;

    private static volatile boolean editorActive = false;
    private static volatile IntSupplier viewportTabSupplier;

    private EditorHooks() {}

    /** Called by the editor at startup. */
    public static void setEditorActive(boolean active) {
        editorActive = active;
    }

    /** True when running inside the editor. */
    public static boolean isEditorActive() {
        return editorActive;
    }

    /**
     * Installs the supplier of the editor's selected viewport tab.
     *
     * @param supplier returns {@link #TAB_SCENE_EDITOR}, {@link #TAB_GAME_PREVIEW} or another tab index
     */
    public static void setViewportTabSupplier(IntSupplier supplier) {
        viewportTabSupplier = supplier;
    }

    /** The selected editor viewport tab, or {@link #TAB_NONE} outside the editor. */
    public static int getViewportTab() {
        if (!editorActive) return TAB_NONE;
        IntSupplier s = viewportTabSupplier;
        return s != null ? s.getAsInt() : TAB_NONE;
    }

    /** True when the editor is showing the Game Preview tab. */
    public static boolean isGamePreviewVisible() {
        return getViewportTab() == TAB_GAME_PREVIEW;
    }

    /** True when the editor is showing the Scene Editor tab. */
    public static boolean isSceneEditorVisible() {
        return getViewportTab() == TAB_SCENE_EDITOR;
    }
}
