package engine.commands;

import java.lang.reflect.Field;
import engine.ScriptObject;

/**
 * Command to change a public field on a ScriptObject via reflection.
 * Stores both old and new values as strings for undo/redo.
 */
public class ChangePropertyCommand implements Command {

    private final ScriptObject script;
    private final String fieldName;
    private final String oldValue;
    private final String newValue;

    public ChangePropertyCommand(ScriptObject script, String fieldName, String oldValue, String newValue) {
        this.script = script;
        this.fieldName = fieldName;
        this.oldValue = oldValue;
        this.newValue = newValue;
    }

    @Override
    public void execute() {
        setField(newValue);
    }

    @Override
    public void undo() {
        setField(oldValue);
    }

    private void setField(String value) {
        try {
            Field field = script.getClass().getField(fieldName);
            Class<?> type = field.getType();

            if (type == int.class || type == Integer.class) {
                field.set(script, Integer.parseInt(value));
            } else if (type == float.class || type == Float.class) {
                field.set(script, Float.parseFloat(value));
            } else if (type == double.class || type == Double.class) {
                field.set(script, Double.parseDouble(value));
            } else if (type == boolean.class || type == Boolean.class) {
                field.set(script, Boolean.parseBoolean(value));
            } else if (type == String.class) {
                field.set(script, value);
            }
        } catch (NoSuchFieldException | IllegalAccessException e) {
            System.err.println("ChangePropertyCommand error: " + e.getMessage());
        }
    }

    @Override
    public String getDescription() {
        return "Change " + script.getClass().getSimpleName() + "." + fieldName;
    }
}