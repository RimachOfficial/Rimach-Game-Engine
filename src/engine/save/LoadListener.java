package engine.save;

/**
 * Implemented by scripts that need to react after {@link GameSave#load} wrote
 * saved values into their fields, for example to rebuild runtime state from them.
 */
public interface LoadListener {

    /** Called once per {@code GameSave.load}, after this script's fields were set. */
    void onLoaded();
}
