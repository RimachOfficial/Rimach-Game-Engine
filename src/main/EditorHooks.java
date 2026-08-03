package main;

/**
 * Lightweight runtime hook for detecting whether the Rimach <b>editor</b> is
 * active, without ever triggering {@link main.Main} class initialization.
 * <p>
 * {@link main.Main}'s static initializer builds the whole Swing editor UI.
 * Engine/components/user scripts must <b>never</b> reference {@link main.Main}
 * from a fresh-JVM render/update path: doing so starts its class
 * initialization, which can deadlock against Swing's {@code AWTTreeLock}
 * (class-init monitor vs tree lock) and freeze standalone clients on a white
 * window (Open Client / exported games).
 * </p>
 * <p>
 * {@link main.Main} sets {@link #setEditorActive(boolean)} to {@code true} at
 * startup. Components should check {@link #isEditorActive()} before touching
 * any editor singleton ({@code Main.getViewportTabs()}, {@code Main.objpl},
 * etc.).
 * </p>
 */
public final class EditorHooks {

    /** Whether the editor JVM is running (set once at editor startup). */
    private static volatile boolean editorActive = false;

    private EditorHooks() {}

    /**
     * Marks the current JVM as the editor. Call once from {@link main.Main#main}
     * before building any UI.
     *
     * @param active {@code true} when the editor is running
     */
    public static void setEditorActive(boolean active) {
        editorActive = active;
    }

    /**
     * Returns {@code true} when running inside the Rimach editor.
     * <p>
     * Standalone launches (StandalonePlayer, exported games, dedicated
     * servers) never call {@link #setEditorActive(boolean)}, so this returns
     * {@code false} there and components safely skip editor-only logic.
     * </p>
     *
     * @return whether the editor is active
     */
    public static boolean isEditorActive() {
        return editorActive;
    }
}