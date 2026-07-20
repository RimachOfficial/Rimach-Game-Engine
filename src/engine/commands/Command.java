package engine.commands;

/**
 * Command interface for the Undo/Redo system.
 * Implements the Command Design Pattern to encapsulate all editor operations
 * so they can be executed, undone, and redone.
 */
public interface Command {
    /** Performs the action (or redo). */
    void execute();
    
    /** Reverses the action. */
    void undo();
    
    /** Human-readable description for debug/UI (e.g., "Move 'Player'"). */
    String getDescription();
}