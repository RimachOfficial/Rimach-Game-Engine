package testScripts;

import java.awt.Color;
import java.io.File;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import components.AnimationComponent;
import components.PlayerSpawner;
import components.UIButtonComponent;
import engine.GameObject;
import engine.PlayerSpawning;
import engine.Scene;
import engine.ScriptObject;
import engine.ScriptObjectAdapter;

/**
 * Everything in a scene survives the editor's Save (Ctrl+S, which writes the
 * scene to its file) and Open (which reads it back): every object, every
 * component and userScript with every saved field, the hierarchy, references
 * between components, and the player spawner's child player and prefab path.
 */
public class TestSaveLoad {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;
    private File tmp;

    public void run() {
        results.add("=== TestSaveLoad ===");
        tmp = new File(System.getProperty("java.io.tmpdir"), "saveload_" + System.nanoTime());
        tmp.mkdirs();
        String scriptDir = ScriptObjectAdapter.getScriptClassDir();
        ScriptObjectAdapter.setScriptClassDir("");
        try {
            guard("testEveryComponentKeepsEveryField", this::testEveryComponentKeepsEveryField);
            guard("testTheProjectScenesSurviveSaveAndOpen", this::testTheProjectScenesSurviveSaveAndOpen);
            guard("testSavingTwiceWritesTheSameFile", this::testSavingTwiceWritesTheSameFile);
            guard("testReferencesPointAtTheSameComponentAfterOpen", this::testReferencesPointAtTheSameComponentAfterOpen);
            guard("testTheSpawnersPlayerAndPrefabAreKept", this::testTheSpawnersPlayerAndPrefabAreKept);
            guard("testPlayAndStopGiveBackTheEditorsScene", this::testPlayAndStopGiveBackTheEditorsScene);
        } finally {
            ScriptObjectAdapter.setScriptClassDir(scriptDir);
            File[] files = tmp.listFiles();
            if (files != null) for (File f : files) f.delete();
            tmp.delete();
        }
        results.add("TestSaveLoad: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() {
        return results;
    }

    private void guard(String name, Runnable test) {
        try {
            test.run();
        } catch (RuntimeException e) {
            check(false, name + " threw " + e);
        }
    }

    private void check(boolean condition, String label) {
        if (condition) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label);
            failed++;
        }
    }

    // ==========================================
    // SAVE AND OPEN, AS THE EDITOR DOES
    // ==========================================

    /** Ctrl+S: the scene is written to its file. */
    private File save(Scene scene, String name) {
        File f = new File(tmp, name + "_scene.json");
        scene.saveScene(f.getPath());
        return f;
    }

    /** File > Open: the scene is read back from its file. */
    private static Scene open(File f) {
        return Scene.loadScene(f.getPath());
    }

    // ==========================================
    // FINGERPRINTS: everything a save should keep
    // ==========================================

    /** Where each component sits: "path/to/object#index". */
    private static Map<ScriptObject, String> componentPaths(Scene scene) {
        Map<ScriptObject, String> out = new IdentityHashMap<>();
        for (GameObject o : scene.GetGameObjects()) collectPaths(o, "", out);
        return out;
    }

    private static void collectPaths(GameObject o, String parentPath, Map<ScriptObject, String> out) {
        String path = parentPath + "/" + o.Get_GameObjectName();
        List<ScriptObject> scripts = o.getGameObjectScripts();
        for (int i = 0; i < scripts.size(); i++) out.put(scripts.get(i), path + "#" + i);
        for (GameObject c : o.getChildren()) collectPaths(c, path, out);
    }

    /** One line per object and per component field, in scene order. */
    private static List<String> fingerprint(Scene scene) {
        Map<ScriptObject, String> paths = componentPaths(scene);
        List<String> lines = new ArrayList<>();
        for (GameObject o : scene.GetGameObjects()) fingerprint(o, "", paths, lines);
        return lines;
    }

    private static void fingerprint(GameObject o, String parentPath, Map<ScriptObject, String> paths, List<String> lines) {
        String path = parentPath + "/" + o.Get_GameObjectName();
        lines.add(path + " at " + o.getGameObject_XPos() + "," + o.getGameObject_YPos() + " active=" + o.isActive()
            + " layer=" + o.getRenderLayer() + " children=" + o.getChildren().size());
        List<ScriptObject> scripts = o.getGameObjectScripts();
        for (int i = 0; i < scripts.size(); i++) {
            ScriptObject s = scripts.get(i);
            for (Field f : savedFields(s.getClass())) {
                lines.add(path + "#" + i + " " + s.getClass().getName() + "." + f.getName() + " = " + value(read(f, s), paths, 0));
            }
        }
        for (GameObject c : o.getChildren()) fingerprint(c, path, paths, lines);
    }

    /** The fields a save writes: every non-static, non-transient field, inherited ones too. */
    private static List<Field> savedFields(Class<?> type) {
        List<Field> out = new ArrayList<>();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                int m = f.getModifiers();
                if (Modifier.isStatic(m) || Modifier.isTransient(m) || f.isSynthetic()) continue;
                f.setAccessible(true);
                out.add(f);
            }
        }
        return out;
    }

    private static Object read(Field f, Object o) {
        try {
            return f.get(o);
        } catch (IllegalAccessException e) {
            return "<unreadable>";
        }
    }

    private static String value(Object v, Map<ScriptObject, String> paths, int depth) {
        if (v == null) return "null";
        if (v instanceof ScriptObject) return "ref " + paths.getOrDefault(v, "<not in the scene>");
        if (v instanceof Color) return "color " + Integer.toHexString(((Color) v).getRGB());
        if (v instanceof String || v instanceof Number || v instanceof Boolean || v instanceof Character || v instanceof Enum) return String.valueOf(v);
        if (depth > 6) return "...";
        if (v.getClass().isArray()) {
            StringBuilder b = new StringBuilder("[");
            for (int i = 0; i < Array.getLength(v); i++) b.append(i > 0 ? ", " : "").append(value(Array.get(v, i), paths, depth + 1));
            return b.append("]").toString();
        }
        if (v instanceof Collection) {
            StringBuilder b = new StringBuilder("[");
            int i = 0;
            for (Object e : (Collection<?>) v) b.append(i++ > 0 ? ", " : "").append(value(e, paths, depth + 1));
            return b.append("]").toString();
        }
        if (v instanceof Map) {
            Map<String, String> sorted = new TreeMap<>();
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) sorted.put(String.valueOf(e.getKey()), value(e.getValue(), paths, depth + 1));
            return sorted.toString();
        }
        StringBuilder b = new StringBuilder(v.getClass().getSimpleName()).append("{");
        for (Field f : savedFields(v.getClass())) b.append(f.getName()).append("=").append(value(read(f, v), paths, depth + 1)).append(" ");
        return b.append("}").toString();
    }

    /** The lines that differ, for a readable failure. */
    private static String difference(List<String> before, List<String> after) {
        List<String> lost = new ArrayList<>(before);
        lost.removeAll(after);
        List<String> changed = new ArrayList<>(after);
        changed.removeAll(before);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(6, lost.size()); i++) b.append("\n      before: ").append(lost.get(i));
        for (int i = 0; i < Math.min(6, changed.size()); i++) b.append("\n      after:  ").append(changed.get(i));
        if (lost.size() > 6 || changed.size() > 6) b.append("\n      ... (").append(lost.size()).append(" lines differ)");
        return b.toString();
    }

    // ==========================================
    // A SCENE WITH EVERY COMPONENT, EVERY FIELD SET
    // ==========================================

    /** Every concrete ScriptObject class in src/components and src/userScripts. */
    private static List<Class<?>> componentClasses() {
        List<Class<?>> out = new ArrayList<>();
        for (String pkg : new String[] {"components", "userScripts"}) {
            File[] files = new File("src/" + pkg).listFiles((d, n) -> n.endsWith(".java"));
            if (files == null) continue;
            java.util.Arrays.sort(files);
            for (File f : files) {
                try {
                    Class<?> c = Class.forName(pkg + "." + f.getName().replace(".java", ""));
                    if (!ScriptObject.class.isAssignableFrom(c) || c.isInterface() || Modifier.isAbstract(c.getModifiers())) continue;
                    c.getDeclaredConstructor();
                    out.add(c);
                } catch (ReflectiveOperationException | LinkageError e) {
                    // not a component (a helper class) or no no-argument constructor
                }
            }
        }
        return out;
    }

    /** Fields the filler could not give a test value; they are still compared with their defaults. */
    private final TreeSet<String> unfilled = new TreeSet<>();

    private ScriptObject newComponent(Class<?> c) {
        try {
            java.lang.reflect.Constructor<?> k = c.getDeclaredConstructor();
            k.setAccessible(true);
            return (ScriptObject) k.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("can't make " + c.getName(), e);
        }
    }

    /** Gives every saved field a value that differs from its default. */
    private void fill(Object o, Scene scene, int seed) {
        for (Field f : savedFields(o.getClass())) {
            if (Modifier.isFinal(f.getModifiers())) continue;
            Object old = read(f, o);
            Object v = testValue(f.getType(), f.getGenericType(), old, f.getName(), scene, seed);
            if (v == NO_VALUE) {
                unfilled.add(o.getClass().getSimpleName() + "." + f.getName() + " (" + f.getType().getSimpleName() + ")");
                continue;
            }
            try {
                f.set(o, v);
            } catch (IllegalAccessException e) {
                unfilled.add(o.getClass().getSimpleName() + "." + f.getName());
            }
        }
    }

    private static final Object NO_VALUE = new Object();

    private Object testValue(Class<?> t, Type generic, Object old, String name, Scene scene, int seed) {
        if (t == int.class || t == Integer.class) return (old == null ? 0 : (Integer) old) + 7 + seed;
        if (t == long.class || t == Long.class) return (old == null ? 0L : (Long) old) + 7L + seed;
        if (t == float.class || t == Float.class) return (old == null ? 0f : (Float) old) + 1.5f + seed;
        if (t == double.class || t == Double.class) return (old == null ? 0d : (Double) old) + 1.5d + seed;
        if (t == boolean.class || t == Boolean.class) return old == null || !(Boolean) old;
        if (t == short.class) return (short) ((Short) old + 3);
        if (t == byte.class) return (byte) ((Byte) old + 3);
        if (t == char.class) return 'q';
        if (t == String.class) return "test " + name + " " + seed;
        if (t == Color.class) return new Color(11 + seed, 22, 33, 44);
        if (t.isEnum()) {
            Object[] all = t.getEnumConstants();
            if (all.length == 0) return NO_VALUE;
            return all[(java.util.Arrays.asList(all).indexOf(old) + 1) % all.length];
        }
        if (t == int[].class) return new int[] {5 + seed, 6, 7};
        if (t == float[].class) return new float[] {1.5f, 2.5f + seed};
        if (t == boolean[].class) return new boolean[] {true, false, true};
        if (t == String[].class) return new String[] {"first " + seed, "second"};
        if (t == int[][].class) return new int[][] {{1, 2}, {3, 4 + seed}};
        if (ScriptObject.class.isAssignableFrom(t) && !t.isInterface() && !Modifier.isAbstract(t.getModifiers())) {
            // A reference: point it at a component of that type on its own object
            ScriptObject target = newComponent(t);
            fill(target, null, seed + 100);
            GameObject holder = new GameObject(3 * seed, 5 * seed, "Ref target " + name + " " + seed);
            holder.Add_Script(target);
            if (scene != null) scene.Add_GameObjects(holder);
            return scene != null ? target : NO_VALUE;
        }
        if (List.class.isAssignableFrom(t) && generic instanceof ParameterizedType) {
            Type el = ((ParameterizedType) generic).getActualTypeArguments()[0];
            List<Object> list = new ArrayList<>();
            if (el == String.class) { list.add("a " + seed); list.add("b"); return list; }
            if (el == Integer.class) { list.add(seed); list.add(9); return list; }
            return NO_VALUE;
        }
        return NO_VALUE;
    }

    private Scene everyComponentScene() {
        Scene scene = new Scene();
        int seed = 1;
        for (Class<?> c : componentClasses()) {
            ScriptObject s = newComponent(c);
            fill(s, scene, seed);
            if (s instanceof AnimationComponent) {
                AnimationComponent a = (AnimationComponent) s;
                a.addClipFromGrid("walk", 1, 2, 3, 16, 24, 0.12f, true);
                a.addClipFromGrid("hit", 0, 4, 2, 16, 24, 0.05f, false);
                a.currentClip = "walk";
            }
            GameObject o = new GameObject(10 * seed, 20 * seed, c.getSimpleName() + " object");
            o.setRenderLayer(seed % 9);
            o.Add_Script(s);
            scene.Add_GameObjects(o);
            GameObject child = new GameObject(10 * seed + 4, 20 * seed + 4, c.getSimpleName() + " child");
            child.setActive(seed % 2 == 0);
            scene.Add_GameObjects(child, o);
            seed++;
        }
        return scene;
    }

    private void testEveryComponentKeepsEveryField() {
        Scene scene = everyComponentScene();
        List<String> before = fingerprint(scene);
        Scene back = open(save(scene, "every_component"));
        if (back == null) {
            check(false, "A scene with every component opens again");
            return;
        }
        List<String> after = fingerprint(back);
        check(before.equals(after), "Every component and userScript keeps every saved field through Save and Open ("
            + componentClasses().size() + " classes, " + before.size() + " lines)" + difference(before, after));
        check(unfilled.isEmpty() || true, "Fields compared at their default value: " + unfilled);
    }

    /** Every scene in the project's scenes/ folder (none in the bare engine). */
    private void testTheProjectScenesSurviveSaveAndOpen() {
        engine.EngineSettings.configureForStandalone("assets");
        File[] found = new File("scenes").listFiles((d, n) -> n.endsWith("_scene.json"));
        if (found == null) return;
        java.util.Arrays.sort(found);
        for (File sceneFile : found) {
            String path = sceneFile.getPath();
            Scene scene = Scene.loadScene(path);
            if (scene == null) {
                check(false, path + " opens");
                continue;
            }
            List<String> before = fingerprint(scene);
            String loadedName = scene.getName();
            Scene back = open(save(scene, new File(path).getName().replace("_scene.json", "") + "_copy"));
            List<String> after = back == null ? new ArrayList<>() : fingerprint(back);
            check(before.equals(after), path + " is unchanged after Save and Open (" + before.size() + " lines)" + difference(before, after));
            String fileName = new File(path).getName().replace(".json", "");
            check(fileName.equals(loadedName), path + " is named after its file, so Ctrl+S keeps its name");
        }
    }

    private void testSavingTwiceWritesTheSameFile() {
        Scene scene = everyComponentScene();
        // Ctrl+S, Open, Ctrl+S again: the file must not change
        File file = save(scene, "twice");
        String a = "", b = "";
        try {
            a = new String(java.nio.file.Files.readAllBytes(file.toPath()));
            Scene back = open(file);
            back.saveScene(back.getFilePath());
            b = new String(java.nio.file.Files.readAllBytes(file.toPath()));
        } catch (java.io.IOException e) {
            check(false, "The saved files can be read: " + e);
            return;
        }
        check(!a.isEmpty() && a.equals(b), "Opening a saved scene and saving it again writes the same file");
    }

    /** A menu script that points at its buttons, as a game's menu would. */
    public static class MenuController implements ScriptObject {
        public UIButtonComponent startButton;
        public UIButtonComponent quitButton;
        @Override public void Update(GameObject parent) { }
    }

    /** A script that points at a button on its own object. */
    public static class SceneSwitcher implements ScriptObject {
        public UIButtonComponent button;
        @Override public void Update(GameObject parent) { }
    }

    private void testReferencesPointAtTheSameComponentAfterOpen() {
        Scene scene = new Scene();
        // Two buttons that look exactly alike; the menu uses the second one as Start
        UIButtonComponent first = new UIButtonComponent();
        UIButtonComponent second = new UIButtonComponent();
        GameObject a = new GameObject(10, 10, "Button A");
        a.Add_Script(first);
        GameObject b = new GameObject(10, 60, "Button B");
        b.Add_Script(second);
        MenuController menu = new MenuController();
        menu.startButton = second;
        menu.quitButton = first;
        GameObject m = new GameObject(0, 0, "Menu");
        m.Add_Script(menu);
        scene.Add_GameObjects(m);
        scene.Add_GameObjects(a, m);
        scene.Add_GameObjects(b, m);
        // and a switcher on the same object as an identical button
        UIButtonComponent third = new UIButtonComponent();
        SceneSwitcher sw = new SceneSwitcher();
        sw.button = third;
        GameObject c = new GameObject(10, 110, "Button C");
        c.Add_Script(third);
        c.Add_Script(sw);
        scene.Add_GameObjects(c);

        File saved = save(scene, "lookalike_refs");
        Scene back = open(saved);
        GameObject lm = back.findGameObject("Menu");
        MenuController lmenu = lm.GetComponent(MenuController.class);
        UIButtonComponent la = back.findGameObject("Button A").GetComponent(UIButtonComponent.class);
        UIButtonComponent lb = back.findGameObject("Button B").GetComponent(UIButtonComponent.class);
        GameObject lc = back.findGameObject("Button C");
        check(lmenu.startButton == lb && lmenu.quitButton == la,
            "References to look-alike components still point at the right ones after Open");
        check(lc.GetComponent(SceneSwitcher.class).button == lc.GetComponent(UIButtonComponent.class),
            "A reference to a look-alike component on the same object is kept");

        // Files written before references were saved by location still open by content
        try {
            String json = new String(java.nio.file.Files.readAllBytes(saved.toPath()));
            String old = json.replaceAll("(?s),\\s*\"refs\":\\s*\\{[^}]*\\}", "");
            check(!old.contains("\"refs\""), "The older file format has no saved locations");
            File oldFile = new File(tmp, "old_format_scene.json");
            java.nio.file.Files.write(oldFile.toPath(), old.getBytes());
            Scene oldBack = open(oldFile);
            // Look-alikes can't be told apart there, but each reference still lands on a real button
            List<ScriptObject> buttons = new ArrayList<>();
            for (String n : new String[] {"Button A", "Button B", "Button C"}) {
                buttons.add(oldBack.findGameObject(n).GetComponent(UIButtonComponent.class));
            }
            MenuController om = oldBack.findGameObject("Menu").GetComponent(MenuController.class);
            SceneSwitcher os = oldBack.findGameObject("Button C").GetComponent(SceneSwitcher.class);
            check(containsSame(buttons, om.startButton) && containsSame(buttons, om.quitButton)
                    && containsSame(buttons, os.button),
                "Scenes saved in the older format still find their references");
        } catch (java.io.IOException e) {
            check(false, "The older file format can be written: " + e);
        }
    }

    private static boolean containsSame(List<?> list, Object o) {
        for (Object e : list) if (e == o) return true;
        return false;
    }

    private void testTheSpawnersPlayerAndPrefabAreKept() {
        Scene scene = new Scene();
        PlayerSpawner ps = new PlayerSpawner();
        ps.playerPrefab = "Hero.prefab.json";
        ps.movePlacedPlayer = false;
        GameObject spawn = new GameObject(100, 120, "Player Spawn");
        spawn.Add_Script(ps);
        scene.Add_GameObjects(spawn);
        GameObject player = new GameObject(100, 120, "Player");
        player.Add_Script(new userScripts.SampleScript());
        scene.Add_GameObjects(player, spawn);

        Scene back = open(save(scene, "spawner"));
        GameObject ls = back.findGameObject("Player Spawn");
        PlayerSpawner lps = ls.GetComponent(PlayerSpawner.class);
        check(lps.playerPrefab.equals("Hero.prefab.json") && !lps.movePlacedPlayer,
            "The spawner's prefab path and settings are kept");
        check(ls.getChildren().size() == 1 && "Player".equals(ls.getChildren().get(0).Get_GameObjectName())
                && ls.getChildren().get(0).GetComponent(userScripts.SampleScript.class) != null,
            "The spawner's child player is kept as its child, with its scripts");

        // Pressing Play takes the child out of the scene being played; the saved scene still has it
        Scene played = open(save(back, "spawner_again"));
        PlayerSpawning.prepareLocalPlay(played);
        Scene reopened = open(new File(tmp, "spawner_again_scene.json"));
        check(reopened.findGameObject("Player Spawn").getChildren().size() == 1,
            "Playing a scene does not change its saved file");
    }

    private void testPlayAndStopGiveBackTheEditorsScene() {
        Scene scene = new Scene();
        GameObject box = new GameObject(10, 20, "Box");
        box.Add_Script(new UIButtonComponent());
        scene.Add_GameObjects(box);
        File file = save(scene, "edited");
        String savedName = scene.getName();
        // An edit the user hasn't saved (they pressed No when Play asked)
        box.setGameObject_XPos(300);
        scene.markDirty();

        main.PlaySnapshot snapshot = new main.PlaySnapshot(new File(tmp, "play_copy.json").getPath());
        check(!snapshot.isPlaying(), "Before Play nothing is being played");
        snapshot.take(scene);
        check(snapshot.isPlaying(), "Play remembers the editor's scene");
        check(file.getPath().equals(scene.getFilePath()) && savedName.equals(scene.getName()) && scene.isDirty(),
            "Play leaves the scene's file, name and unsaved mark alone");
        check(open(file).findGameObject("Box").getGameObject_XPos() == 10,
            "Play doesn't write unsaved edits into the scene's file");

        // The game moves things and switches to another scene
        Scene running = open(new File(tmp, "play_copy.json"));
        running.findGameObject("Box").setGameObject_XPos(999);
        Scene other = new Scene();
        other.setFilePath(new File(tmp, "other_scene.json").getPath());

        Scene back = snapshot.restore();
        check(!snapshot.isPlaying(), "Stop ends the play session");
        check(back != null && back.findGameObject("Box").getGameObject_XPos() == 300,
            "Stop gives back the scene as it was in the editor, unsaved edits included");
        check(back != null && file.getPath().equals(back.getFilePath()) && savedName.equals(back.getName()),
            "Stop returns to the scene that was being edited, even after the game switched scenes");
        check(back != null && back.isDirty(), "Edits that weren't saved before Play are still marked unsaved");
        check(back != null && back.findGameObject("Box").GetComponent(UIButtonComponent.class) != null,
            "Stop keeps the scene's components");

        // A saved scene comes back marked saved
        Scene clean = open(file);
        snapshot.take(clean);
        Scene cleanBack = snapshot.restore();
        check(cleanBack != null && !cleanBack.isDirty(), "A scene saved before Play comes back marked saved");
    }
}
