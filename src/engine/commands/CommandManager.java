package engine.commands;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Manages the undo and redo stacks for the editor's Command Pattern system.
 * <p>
 * All commands are executed synchronously on the EDT. The manager is thread-safe
 * via synchronized methods, but callers should only invoke it from the EDT.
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