package main;

import java.io.File;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import engine.Scene;
import engine.SceneLoader;

/**
 * The editor's game tab, as the host of scenes loaded during play.
 * <p>
 * A loaded scene becomes the editor's active scene at once, so the next frame
 * plays and draws it. The hierarchy and inspector follow on the Swing thread.
 * A reload (R in a game) reads the copy of the scene the editor saved when
 * Play was pressed, so it starts from exactly what was played, unsaved edits
 * included.
 * </p>
 */
public class EditorPlayHost implements SceneLoader.Host {

    private final String copyAtPlay;
    private final Consumer<Scene> setActiveScene;
    private final Consumer<Scene> refreshPanels;

    /**
     * @param copyAtPlay     the scene file saved when Play was pressed
     * @param setActiveScene makes a scene the one the editor plays and draws
     * @param refreshPanels  shows a scene in the hierarchy and inspector (run on the Swing thread)
     */
    public EditorPlayHost(String copyAtPlay, Consumer<Scene> setActiveScene, Consumer<Scene> refreshPanels) {
        this.copyAtPlay = copyAtPlay;
        this.setActiveScene = setActiveScene;
        this.refreshPanels = refreshPanels;
    }

    @Override
    public void sceneLoaded(Scene scene) {
        setActiveScene.accept(scene);
        SwingUtilities.invokeLater(() -> refreshPanels.accept(scene));
    }

    @Override
    public String reloadSource(Scene played) {
        if (copyAtPlay != null && new File(copyAtPlay).isFile()) return copyAtPlay;
        return SceneLoader.Host.super.reloadSource(played);
    }
}
