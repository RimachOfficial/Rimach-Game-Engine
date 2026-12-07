package components;

import engine.EngineContext;
import engine.GameObject;
import engine.PlayStopListener;
import engine.Scene;
import engine.ScriptObject;

/**
 * Turns the {@link UIButtonComponent} on the same object into a command: a
 * click runs {@link #command} through the scene's {@link CommandProcessor},
 * exactly as if the player typed it.
 * <p>
 * With {@link #hideWhenUnavailable} on, the button hides while its command
 * can't run, so a "North" button is only there in rooms with a north exit.
 * It checks again whenever the processor says the game changed, not every frame.
 * </p>
 */
public class CommandButton implements ScriptObject, PlayStopListener,
        engine.PlayStartListener, engine.SceneLoadListener {

    /** The line the button runs, like "go north" or "inventory". */
    public String command = "look";
    /** Hide the button while its command can't run. */
    public boolean hideWhenUnavailable = false;

    private transient UIButtonComponent button;
    private transient CommandProcessor processor;
    private transient Runnable clickListener;
    private transient Runnable changeListener;
    private transient GameObject owner;
    private transient boolean triedOnFirstFrame;

    @Override
    public boolean runsWhilePaused() { return true; }

    @Override
    public void Update(GameObject parent) {
        owner = parent;
        if (triedOnFirstFrame) return;   // hooked up when play starts or a scene loads; nothing per frame
        triedOnFirstFrame = true;
        hook();
    }

    @Override
    public void onPlayStarted(Scene scene) { hook(); }

    @Override
    public void onSceneLoaded(Scene scene) { hook(); }

    private void hook() {
        if (processor != null) {
            refresh();
            return;
        }
        if (owner == null) owner = ownerIn(EngineContext.getActiveScene());
        if (owner == null) return;
        button = owner.GetComponent(UIButtonComponent.class);
        processor = findProcessor();
        if (button == null || processor == null) {
            processor = null;
            return;
        }
        clickListener = () -> processor.submit(command);
        changeListener = this::refresh;
        button.addClickListener(clickListener);
        processor.addChangeListener(changeListener);
        refresh();
    }

    /** Shows or hides the button by whether its command can run now. */
    private void refresh() {
        if (button == null || processor == null) return;
        if (hideWhenUnavailable) button.visible = processor.canRun(command);
    }

    /** The button left the game (its scene was unloaded, or play stopped): stop listening. */
    @Override
    public void onPlayStopped() {
        if (processor != null && changeListener != null) processor.removeChangeListener(changeListener);
        if (button != null && clickListener != null) button.removeClickListener(clickListener);
        processor = null;
        button = null;
        triedOnFirstFrame = false;
    }

    private GameObject ownerIn(Scene scene) {
        if (scene == null) return null;
        for (GameObject obj : new java.util.ArrayList<>(scene.getAllGameObjectsFlat())) {
            if (obj.getGameObjectScripts().contains(this)) return obj;
        }
        return null;
    }

    private static CommandProcessor findProcessor() {
        Scene scene = EngineContext.getActiveScene();
        if (scene == null) return null;
        for (GameObject obj : new java.util.ArrayList<>(scene.getAllGameObjectsFlat())) {
            CommandProcessor p = obj.GetComponent(CommandProcessor.class);
            if (p != null) return p;
        }
        return null;
    }
}
