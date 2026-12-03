package main;

import java.util.function.Supplier;

import engine.Scene;
import engine.commands.Command;
import engine.commands.CommandManager;

/**
 * Brings the editor up to date after a command runs, is undone or is redone.
 * <p>
 * Commands change the scene behind the views' backs (Ctrl+Z moves an object
 * back without any mouse event), so this tells the scene it changed: its
 * listeners refresh the hierarchy and repaint the scene view. After undo and
 * redo the inspector is refreshed too, so it shows the restored values. (A
 * command the inspector itself just ran leaves it alone, so the field being
 * typed in keeps its focus.)
 * </p>
 */
public final class EditorCommandListener implements CommandManager.CommandListener {

    private final Supplier<Scene> scene;
    private final Runnable refreshInspector;

    /**
     * @param scene            the scene being edited (looked up on each change,
     *                         since loading a scene replaces it)
     * @param refreshInspector redraws the inspector from the selected object,
     *                         may be {@code null}
     */
    public EditorCommandListener(Supplier<Scene> scene, Runnable refreshInspector) {
        this.scene = scene;
        this.refreshInspector = refreshInspector;
    }

    @Override
    public void onCommandApplied(Command cmd, CommandManager.Change change) {
        Scene current = scene != null ? scene.get() : null;
        if (current != null) {
            current.notifyListeners();
            current.markDirty();
        }
        if (refreshInspector != null && change != CommandManager.Change.RUN) refreshInspector.run();
    }
}
