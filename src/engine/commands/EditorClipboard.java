package engine.commands;

/**
 * The editor's object clipboard, shared by copy, {@link CutCommand} and {@link PasteCommand}.
 * Holds the copied object (with its children and scripts) as scene JSON.
 */
public final class EditorClipboard {

    private EditorClipboard() {}

    /** The copied object as JSON, or empty when nothing has been copied. */
    public static String json = "";

    /** True when the clipboard came from a cut rather than a copy. */
    public static boolean isCut = false;
}
