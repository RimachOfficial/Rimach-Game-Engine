package testScripts;

import engine.GameObject;
import engine.commands.ChangePropertyCommand;
import engine.commands.CommandManager;
import engine.commands.MoveObjectCommand;
import engine.commands.RenameObjectCommand;
import engine.ScriptObject;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for {@code src/engine/commands/} package.
 * <p>
 * Tests CommandManager singleton (execute, undo, redo, clear, canUndo/canRedo),
 * RenameObjectCommand, MoveObjectCommand, and ChangePropertyCommand.
 * </p>
 */
public class TestCommands {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestCommands ===");

        testCommandManager_InitialState();
        testCommandManager_ExecuteAndUndo();
        testCommandManager_ExecuteAndRedo();
        testCommandManager_ExecuteClearsRedo();
        testCommandManager_UndoEmpty();
        testCommandManager_RedoEmpty();
        testCommandManager_DoubleUndo();
        testCommandManager_Clear();
        testCommandManager_UndoAfterClear();

        testRenameObjectCommand_Execute();
        testRenameObjectCommand_Undo();

        testMoveObjectCommand_Execute();
        testMoveObjectCommand_Undo();
        testMoveObjectCommand_Description();

        testChangePropertyCommand_ExecuteInt();
        testChangePropertyCommand_ExecuteString();
        testChangePropertyCommand_Undo();
        testChangePropertyCommand_Description();

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    public List<String> getResults() { return results; }

    /**
     * Helper test script with simple public fields.
     */
    public static class TestScript implements ScriptObject {
        public int health = 100;
        public String name = "Test";
        public float speed = 1.0f;
        public boolean enabled = true;

        @Override public void Update(GameObject parent) {}
        @Override public int getExecutionOrder() { return 0; }
        @Override public int getRenderOrder() { return 0; }
    }

    // ==========================================
    // CommandManager Tests
    // ==========================================

    private void testCommandManager_InitialState() {
        CommandManager cm = CommandManager.getInstance();
        cm.clear();
        assertFalse("CommandManager: canUndo after clear", cm.canUndo());
        assertFalse("CommandManager: canRedo after clear", cm.canRedo());
    }

    private void testCommandManager_ExecuteAndUndo() {
        CommandManager cm = CommandManager.getInstance();
        cm.clear();

        GameObject obj = new GameObject(0, 0, "TestObj");
        RenameObjectCommand cmd = new RenameObjectCommand(obj, "TestObj", "Renamed");
        cm.executeCommand(cmd);

        assertTrue("CommandManager: canUndo after execute", cm.canUndo());
        assertEqual("CommandManager: object renamed", "Renamed", obj.Get_GameObjectName());
        assertFalse("CommandManager: canRedo after execute", cm.canRedo());

        cm.undo();
        assertEqual("CommandManager: object name restored after undo", "TestObj", obj.Get_GameObjectName());
        assertTrue("CommandManager: canRedo after undo", cm.canRedo());
    }

    private void testCommandManager_ExecuteAndRedo() {
        CommandManager cm = CommandManager.getInstance();
        cm.clear();

        GameObject obj = new GameObject(10, 20, "RedoObj");
        MoveObjectCommand cmd = new MoveObjectCommand(obj, 10, 20, 100, 200);
        cm.executeCommand(cmd);
        cm.undo(); // back to (10,20)
        assertEqual("CommandManager: undone move x", 10, obj.getGameObject_XPos());

        cm.redo();
        assertEqual("CommandManager: redone move x", 100, obj.getGameObject_XPos());
        assertEqual("CommandManager: redone move y", 200, obj.getGameObject_YPos());
    }

    private void testCommandManager_ExecuteClearsRedo() {
        CommandManager cm = CommandManager.getInstance();
        cm.clear();

        GameObject obj = new GameObject(0, 0, "CmdTest");
        cm.executeCommand(new RenameObjectCommand(obj, "CmdTest", "First"));
        cm.undo();
        assertTrue("CommandManager: canRedo after undo", cm.canRedo());

        // Executing a new command should clear the redo stack
        cm.executeCommand(new RenameObjectCommand(obj, "CmdTest", "Second"));
        assertFalse("CommandManager: canRedo false after new command", cm.canRedo());
    }

    private void testCommandManager_UndoEmpty() {
        CommandManager cm = CommandManager.getInstance();
        cm.clear();
        // Should not throw
        cm.undo();
        // State should still be consistent
        assertFalse("CommandManager: canUndo after undo on empty", cm.canUndo());
    }

    private void testCommandManager_RedoEmpty() {
        CommandManager cm = CommandManager.getInstance();
        cm.clear();
        cm.redo();
        assertFalse("CommandManager: canRedo after redo on empty", cm.canRedo());
    }

    private void testCommandManager_DoubleUndo() {
        CommandManager cm = CommandManager.getInstance();
        cm.clear();

        GameObject obj = new GameObject(0, 0, "DoubleUndo");
        cm.executeCommand(new RenameObjectCommand(obj, "DoubleUndo", "Step1"));
        cm.executeCommand(new RenameObjectCommand(obj, "Step1", "Step2"));

        assertEqual("CommandManager: name after 2 execs", "Step2", obj.Get_GameObjectName());
        cm.undo();
        assertEqual("CommandManager: name after 1 undo", "Step1", obj.Get_GameObjectName());
        cm.undo();
        assertEqual("CommandManager: name after 2 undos", "DoubleUndo", obj.Get_GameObjectName());
        assertFalse("CommandManager: canUndo after double undo", cm.canUndo());
    }

    private void testCommandManager_Clear() {
        CommandManager cm = CommandManager.getInstance();
        cm.clear();

        GameObject obj = new GameObject(0, 0, "ClearTest");
        cm.executeCommand(new RenameObjectCommand(obj, "ClearTest", "Changed"));
        cm.executeCommand(new RenameObjectCommand(obj, "Changed", "AlsoChanged"));
        assertTrue("CommandManager: canUndo before clear", cm.canUndo());

        cm.clear();
        assertFalse("CommandManager: canUndo after clear", cm.canUndo());
        assertFalse("CommandManager: canRedo after clear", cm.canRedo());
    }

    private void testCommandManager_UndoAfterClear() {
        CommandManager cm = CommandManager.getInstance();
        cm.clear();
        GameObject obj = new GameObject(0, 0, "AfterClear");
        cm.executeCommand(new RenameObjectCommand(obj, "AfterClear", "NewName"));
        cm.clear();
        cm.undo(); // Should be no-op, not throw
        assertEqual("CommandManager: object unchanged after clear+undo", "NewName", obj.Get_GameObjectName());
    }

    // ==========================================
    // RenameObjectCommand Tests
    // ==========================================

    private void testRenameObjectCommand_Execute() {
        GameObject obj = new GameObject(0, 0, "Before");
        RenameObjectCommand cmd = new RenameObjectCommand(obj, "Before", "After");
        cmd.execute();
        assertEqual("RenameObjectCommand: execute renames", "After", obj.Get_GameObjectName());
    }

    private void testRenameObjectCommand_Undo() {
        GameObject obj = new GameObject(0, 0, "Original");
        RenameObjectCommand cmd = new RenameObjectCommand(obj, "Original", "Changed");
        cmd.execute();
        cmd.undo();
        assertEqual("RenameObjectCommand: undo restores", "Original", obj.Get_GameObjectName());
    }

    // ==========================================
    // MoveObjectCommand Tests
    // ==========================================

    private void testMoveObjectCommand_Execute() {
        GameObject obj = new GameObject(50, 60, "Mover");
        MoveObjectCommand cmd = new MoveObjectCommand(obj, 50, 60, 200, 300);
        cmd.execute();
        assertEqual("MoveObjectCommand: execute x", 200, obj.getGameObject_XPos());
        assertEqual("MoveObjectCommand: execute y", 300, obj.getGameObject_YPos());
    }

    private void testMoveObjectCommand_Undo() {
        GameObject obj = new GameObject(10, 20, "MoverUndo");
        MoveObjectCommand cmd = new MoveObjectCommand(obj, 10, 20, 999, 888);
        cmd.execute();
        cmd.undo();
        assertEqual("MoveObjectCommand: undo x", 10, obj.getGameObject_XPos());
        assertEqual("MoveObjectCommand: undo y", 20, obj.getGameObject_YPos());
    }

    private void testMoveObjectCommand_Description() {
        GameObject obj = new GameObject(0, 0, "DescObj");
        MoveObjectCommand cmd = new MoveObjectCommand(obj, 0, 0, 5, 10);
        assertEqual("MoveObjectCommand: description", "Move 'DescObj' to (5, 10)", cmd.getDescription());
    }

    // ==========================================
    // ChangePropertyCommand Tests
    // ==========================================

    private void testChangePropertyCommand_ExecuteInt() {
        TestScript script = new TestScript();
        ChangePropertyCommand cmd = new ChangePropertyCommand(script, "health", "100", "75");
        cmd.execute();
        assertEqual("ChangePropertyCommand: int health changed", 75, script.health);
    }

    private void testChangePropertyCommand_ExecuteString() {
        TestScript script = new TestScript();
        ChangePropertyCommand cmd = new ChangePropertyCommand(script, "name", "Test", "Hero");
        cmd.execute();
        assertEqual("ChangePropertyCommand: string name changed", "Hero", script.name);
    }

    private void testChangePropertyCommand_Undo() {
        TestScript script = new TestScript();
        script.health = 50;

        ChangePropertyCommand cmd = new ChangePropertyCommand(script, "health", "50", "100");
        cmd.execute();
        assertEqual("ChangePropertyCommand: after execute", 100, script.health);

        cmd.undo();
        assertEqual("ChangePropertyCommand: after undo", 50, script.health);
    }

    private void testChangePropertyCommand_Description() {
        TestScript script = new TestScript();
        ChangePropertyCommand cmd = new ChangePropertyCommand(script, "speed", "1.0", "5.0");
        String desc = cmd.getDescription();
        assertEqual("ChangePropertyCommand: description contains class", "TestScript.speed", 
                     desc.replace("Change ", ""));
    }

    // ==========================================
    // ASSERTION HELPERS
    // ==========================================

    private void assertTrue(String label, boolean condition) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected true)"); failed++; }
    }

    private void assertFalse(String label, boolean condition) {
        if (!condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected false)"); failed++; }
    }

    private void assertEqual(String label, int expected, int actual) {
        if (expected == actual) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertEqual(String label, float expected, float actual) {
        if (Math.abs(expected - actual) < 0.001f) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertEqual(String label, String expected, String actual) {
        if (expected == null ? actual == null : expected.equals(actual)) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected \"" + expected + "\", got \"" + actual + "\")"); failed++; }
    }
}