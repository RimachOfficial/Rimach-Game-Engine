package main;

import engine.Scene;
import engine.scene.SceneSerializer;

/**
 * The editor's scene as it was when Play was pressed, so Stop can give it back.
 * <p>
 * Play writes a copy of the scene to its own file (never to the scene's file,
 * so edits the user chose not to save stay unsaved). Stop reads that copy back
 * and gives it the scene's file, name and unsaved mark again, whatever the game
 * did meanwhile, including switching to other scenes. While a game is playing,
 * the editor doesn't save, so a running game never ends up in a scene file.
 * </p>
 */
public final class PlaySnapshot {

    private final String copyFile;
    private boolean playing;
    private String filePath;
    private String name;
    private boolean dirty;

    /** @param copyFile where the copy of the scene is written when Play is pressed */
    public PlaySnapshot(String copyFile) {
        this.copyFile = copyFile;
    }

    /** @return the file the copy is written to (scenes reloaded during play read it) */
    public String getCopyFile() {
        return copyFile;
    }

    /** @return true from Play until Stop */
    public boolean isPlaying() {
        return playing;
    }

    /** Play: remembers the editor's scene, leaving it and its file untouched. */
    public void take(Scene editing) {
        filePath = editing.getFilePath();
        name = editing.getName();
        dirty = editing.isDirty();
        SceneSerializer.saveScene(editing, copyFile);
        if (dirty) editing.markDirty();
        playing = true;
    }

    /**
     * Stop: the scene as it was when Play was pressed.
     *
     * @return the editor's scene again, or null when the copy can't be read
     */
    public Scene restore() {
        playing = false;
        Scene scene = SceneSerializer.loadScene(copyFile);
        if (scene == null) return null;
        scene.setFilePath(filePath);
        scene.setName(name);
        if (dirty) scene.markDirty(); else scene.clearDirty();
        return scene;
    }
}
