package main;

import engine.EngineSettings;
import engine.GameObject;
import engine.scene.Prefab;
import java.awt.Component;
import java.io.File;
import java.io.IOException;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;

/**
 * The editor's save and open dialogs for prefab files ({@value Prefab#EXTENSION}),
 * built like the scene dialogs: a {@link JFileChooser} that starts in the
 * prefabs folder and lists only prefab files.
 * <p>
 * Used by Edit &gt; Save as Prefab... and by the Browse... button on a
 * {@code PlayerSpawner}'s prefab field.
 * </p>
 */
public final class PrefabFileChooser {

    private static final String DESCRIPTION = "Prefab Files (*" + Prefab.EXTENSION + ")";

    private PrefabFileChooser() {}

    /**
     * A save dialog for a prefab, suggesting the object's name as the file name.
     *
     * @param objectName the name of the object being saved
     * @return the dialog, not yet shown
     */
    public static JFileChooser createSaveChooser(String objectName) {
        JFileChooser chooser = createChooser("Save Prefab");
        chooser.setDialogType(JFileChooser.SAVE_DIALOG);
        String name = objectName == null || objectName.isBlank() ? "Prefab" : objectName;
        chooser.setSelectedFile(new File(prefabsDir(), name.replaceAll("[^A-Za-z0-9_. -]", "_") + Prefab.EXTENSION));
        return chooser;
    }

    /**
     * An open dialog for picking a prefab.
     *
     * @return the dialog, not yet shown
     */
    public static JFileChooser createOpenChooser() {
        JFileChooser chooser = createChooser("Select Prefab");
        chooser.setDialogType(JFileChooser.OPEN_DIALOG);
        return chooser;
    }

    /**
     * Gives a typed file name the prefab extension, the way scene files get
     * {@code _scene.json}: {@code Hero} and {@code Hero.json} both become
     * {@code Hero.prefab.json}.
     *
     * @param file the file the user typed or picked
     * @return the file with the prefab extension
     */
    public static File withPrefabExtension(File file) {
        String path = file.getPath();
        if (path.endsWith(Prefab.EXTENSION)) return file;
        if (path.endsWith(".json")) path = path.substring(0, path.length() - ".json".length());
        return new File(path + Prefab.EXTENSION);
    }

    /**
     * How a picked prefab is stored on a spawner: by file name when it is in
     * the prefabs folder (so an exported game finds it in its own prefabs
     * folder), otherwise by its full path.
     *
     * @param file the picked prefab
     * @return the value to store
     */
    public static String toStoredPath(File file) {
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null && parent.equals(prefabsDir())) return file.getName();
        return file.getAbsolutePath();
    }

    /**
     * Shows the save dialog and saves the object (with its children) as a prefab.
     * Asks before replacing an existing file.
     *
     * @param parent the window the dialog belongs to
     * @param obj    the object to save
     * @return the saved file, or {@code null} if cancelled or it failed
     */
    public static File savePrefab(Component parent, GameObject obj) {
        if (obj == null) {
            JOptionPane.showMessageDialog(parent, "Select an object to save as a prefab.",
                "Save as Prefab", JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        JFileChooser chooser = createSaveChooser(obj.Get_GameObjectName());
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return null;
        File file = withPrefabExtension(chooser.getSelectedFile());
        if (file.exists()) {
            int answer = JOptionPane.showConfirmDialog(parent,
                file.getName() + " already exists. Replace it?", "Save as Prefab", JOptionPane.YES_NO_OPTION);
            if (answer != JOptionPane.YES_OPTION) return null;
        }
        try {
            Prefab.save(obj, file);
            System.out.println("Saved prefab " + file.getPath());
            JOptionPane.showMessageDialog(parent, "Prefab saved successfully as:\n" + file.getName());
            return file;
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(parent, "Could not save the prefab: " + ex.getMessage(),
                "Save as Prefab", JOptionPane.ERROR_MESSAGE);
            return null;
        }
    }

    /**
     * Shows the open dialog.
     *
     * @param parent the component the dialog belongs to
     * @return the value to store for the picked prefab (see {@link #toStoredPath}), or {@code null} if cancelled
     */
    public static String choosePrefab(Component parent) {
        JFileChooser chooser = createOpenChooser();
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) return null;
        return toStoredPath(chooser.getSelectedFile());
    }

    private static JFileChooser createChooser(String title) {
        File dir = prefabsDir();
        if (!dir.isDirectory()) dir.mkdirs();
        JFileChooser chooser = new JFileChooser(dir);
        chooser.setDialogTitle(title);
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setFileFilter(new javax.swing.filechooser.FileFilter() {
            public boolean accept(File f) {
                return f.isDirectory() || f.getName().endsWith(Prefab.EXTENSION);
            }
            public String getDescription() {
                return DESCRIPTION;
            }
        });
        return chooser;
    }

    private static File prefabsDir() {
        return new File(EngineSettings.prefabsDir).getAbsoluteFile();
    }
}
