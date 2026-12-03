package engine.commands;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages the undo and redo stacks for the editor's Command Pattern system.
 * <p>
 * All commands are executed synchronously on the EDT. The manager is thread-safe
 * via synchronized methods, but callers should only invoke it from the EDT.
 * </p>
 * <p>
 * Views that show the scene register a {@link CommandListener}; they hear
 * about every change a command makes, including undo and redo, so they
 * redraw when the scene changes and never on a timer.
 * </p>
 */
public class CommandManager {

    private static final int MAX_UNDO_STACK = 100;

    private static final CommandManager instance = new CommandManager();

    private final Deque<Command> undoStack = new ArrayDeque<>();
    private final Deque<Command> redoStack = new ArrayDeque<>();

    /** Optional callback invoked after each undo/redo for UI logging. */
    private CommandLogCallback logCallback;

    public interface CommandLogCallback {
        void onLog(String message);
    }

    /** How a command just changed the scene. */
    public enum Change { RUN, UNDONE, REDONE }

    /** Hears about every command that was run, undone or redone. */
    public interface CommandListener {
        /**
         * Called after {@code cmd} changed the scene.
         *
         * @param cmd    the command
         * @param change whether it ran, was undone or was redone
         */
        void onCommandApplied(Command cmd, Change change);
    }

    private final List<CommandListener> listeners = new CopyOnWriteArrayList<>();

    /** Starts telling {@code listener} about every command run, undone or redone. */
    public void addListener(CommandListener listener) {
        if (listener != null && !listeners.contains(listener)) listeners.add(listener);
    }

    /** Stops telling {@code listener} about commands. */
    public void removeListener(CommandListener listener) {
        listeners.remove(listener);
    }

    private void announce(Command cmd, Change change) {
        for (CommandListener listener : listeners) {
            try {
                listener.onCommandApplied(cmd, change);
            } catch (RuntimeException e) {
                log("Command listener failed after " + cmd.getDescription() + ": " + e);
            }
        }
    }

    public void setLogCallback(CommandLogCallback callback) {
        this.logCallback = callback;
    }

    private CommandManager() {}

    /** Returns the singleton instance. */
    public static CommandManager getInstance() {
        return instance;
    }

    private void log(String message) {
        if (logCallback != null) {
            logCallback.onLog(message);
        }
        System.out.println(message);
    }

    /**
     * Executes the given command, pushes it onto the undo stack,
     * and clears the redo stack (since the history branch is now invalid).
     */
    public synchronized void executeCommand(Command cmd) {
        cmd.execute();
        undoStack.push(cmd);
        redoStack.clear();

        // Trim the undo stack to prevent memory leaks
        if (undoStack.size() > MAX_UNDO_STACK) {
            undoStack.removeLast();
        }
        announce(cmd, Change.RUN);
    }

    /**
     * Undoes the most recent command: pops from undo stack, calls undo(),
     * and pushes onto redo stack.
     */
    public synchronized void undo() {
        if (undoStack.isEmpty()) return;

        Command cmd = undoStack.pop();
        try {
            cmd.undo();
            redoStack.push(cmd);
            log("Undo: " + cmd.getDescription());
            announce(cmd, Change.UNDONE);
        } catch (Exception e) {
            log("Undo failed for: " + cmd.getDescription() + " — " + e.getMessage());
            // Clear both stacks to avoid corruption after a failed undo
            undoStack.clear();
            redoStack.clear();
        }
    }

    /**
     * Redoes the most recently undone command: pops from redo stack, calls execute(),
     * and pushes onto undo stack.
     */
    public synchronized void redo() {
        if (redoStack.isEmpty()) return;

        Command cmd = redoStack.pop();
        try {
            cmd.execute();
            undoStack.push(cmd);
            log("Redo: " + cmd.getDescription());
            announce(cmd, Change.REDONE);
        } catch (Exception e) {
            log("Redo failed for: " + cmd.getDescription() + " — " + e.getMessage());
            undoStack.clear();
            redoStack.clear();
        }
    }

    /** Returns whether there are commands available to undo. */
    public synchronized boolean canUndo() {
        return !undoStack.isEmpty();
    }

    /** Returns whether there are commands available to redo. */
    public synchronized boolean canRedo() {
        return !redoStack.isEmpty();
    }

    /** Clears both undo and redo stacks. Call when loading a new scene. */
    public synchronized void clear() {
        undoStack.clear();
        redoStack.clear();
    }
}