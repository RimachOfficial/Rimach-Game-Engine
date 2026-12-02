package main.inspector;

import engine.ScriptObject;
import main.ConsolePanel;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Static utilities for runtime script compilation and class loading.
 * <p>
 * Extracted from {@link main.PropertiesWindowPanel} and {@link main.GamePanel}
 * to eliminate DRY violations in script compilation logic.
 * </p>
 */
public final class ScriptCompiler {

    /** Shared class loader for loading compiled user scripts. */
    private static URLClassLoader scriptClassLoader;

    private ScriptCompiler() {}

    /**
     * Compiles a single Java source file to the bin output directory.
     *
     * @param sourceFile the .java file to compile
     * @return true if compilation succeeded
     */
    public static boolean compile(File sourceFile) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            ConsolePanel.writeLine("ERROR: JDK required for runtime compilation.");
            return false;
        }

        // Use the runtime classpath (build/classes, lib/*.jar, or the IDE's output
        // directory) so the engine/components/main packages are visible to javac,
        // then append "bin" for cross-references between freshly compiled user scripts.
        String classPath = "bin";
        String runtimeClassPath = System.getProperty("java.class.path");
        if (runtimeClassPath != null && !runtimeClassPath.isBlank()) {
            classPath = runtimeClassPath + File.pathSeparator + classPath;
        }

        ByteArrayOutputStream errStream = new ByteArrayOutputStream();
        PrintStream errPrintStream = new PrintStream(errStream);

        int result = compiler.run(null, null, errPrintStream,
                "-d", "bin",
                "-cp", classPath,
                sourceFile.getPath());

        errPrintStream.close();
        String errorOutput = errStream.toString();

        if (result != 0) {
            ConsolePanel.writeLine("FAILED: " + sourceFile.getName());
            ConsolePanel.writeLine(errorOutput);
            return false;
        }
        ConsolePanel.writeLine("OK: " + sourceFile.getName());
        return true;
    }

    /**
     * Compiles all .java files in the userScripts directory.
     *
     * @return true if ALL files compiled successfully
     */
    public static boolean compileAll() {
        ConsolePanel.writeLine("Compiling all scripts...");
        List<File> files = findScriptSources(new File("."));

        if (files.isEmpty()) {
            ConsolePanel.writeLine("No scripts found to compile.");
            return true;
        }

        boolean anyFailed = false;
        for (File sourceFile : files) {
            if (!compile(sourceFile)) {
                anyFailed = true;
            }
        }

        if (!anyFailed) {
            reloadClassLoader();
        }
        ConsolePanel.writeLine("Compilation finished.");
        return !anyFailed;
    }

    /** Script packages that hot-reload, in compile order. Matches ScriptObjectAdapter's loader. */
    public static final String[] SCRIPT_PACKAGES = { "userScripts", "playerScripts" };

    /**
     * Lists every {@code .java} file in the hot-reloadable script folders
     * ({@code src/userScripts} then {@code src/playerScripts}) under the given project root.
     *
     * @param projectRoot the project folder that contains {@code src/}
     * @return the script source files, sorted by name within each folder
     */
    public static List<File> findScriptSources(File projectRoot) {
        List<File> sources = new ArrayList<>();
        for (String pkg : SCRIPT_PACKAGES) {
            File dir = new File(projectRoot, "src/" + pkg);
            File[] files = dir.listFiles((d, name) -> name.endsWith(".java"));
            if (files == null) continue;
            Arrays.sort(files);
            sources.addAll(Arrays.asList(files));
        }
        return sources;
    }

    /**
     * Loads a compiled script class and instantiates it.
     *
     * @param sourceFile the compiled .java source file
     * @return a new ScriptObject instance, or null on failure
     */
    public static ScriptObject compileAndLoad(File sourceFile) {
        if (!compile(sourceFile)) return null;

        try {
            String className = packageOf(sourceFile) + "." + sourceFile.getName().replace(".java", "");
            URLClassLoader classLoader = getClassLoader();
            Class<?> clazz = Class.forName(className, true, classLoader);

            if (ScriptObject.class.isAssignableFrom(clazz)) {
                return (ScriptObject) clazz.getDeclaredConstructor().newInstance();
            } else {
                ConsolePanel.writeLine("ERROR: " + sourceFile.getName() + " must implement ScriptObject.");
            }
        } catch (Exception e) {
            ConsolePanel.writeLine("ERROR: Failed to load compiled class " + sourceFile.getName() + ".");
            ConsolePanel.writeLine(e.getMessage());
        }
        return null;
    }

    /** The script package a source file belongs to, from its folder name (defaults to userScripts). */
    private static String packageOf(File sourceFile) {
        File parent = sourceFile.getAbsoluteFile().getParentFile();
        String dir = parent != null ? parent.getName() : "";
        for (String pkg : SCRIPT_PACKAGES) {
            if (pkg.equals(dir)) return pkg;
        }
        return "userScripts";
    }

    /**
     * Returns the shared script class loader, creating it if necessary.
     */
    public static URLClassLoader getClassLoader() {
        if (scriptClassLoader == null) {
            try {
                File classesDir = new File("bin");
                scriptClassLoader = new URLClassLoader(new URL[]{classesDir.toURI().toURL()});
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return scriptClassLoader;
    }

    /**
     * Discards the current class loader and creates a fresh one.
     * Call after recompilation so subsequent loads pick up new bytecode.
     */
    public static void reloadClassLoader() {
        if (scriptClassLoader != null) {
            try {
                scriptClassLoader.close();
            } catch (IOException e) {
                e.printStackTrace();
            }
            scriptClassLoader = null;
        }
        // Also reload ScriptObjectAdapter's class loader for deserialization
        engine.ScriptObjectAdapter.reloadClassLoader();
    }

    /**
     * Writes standard boilerplate for a new ScriptObject implementation.
     *
     * @param className  the class name
     * @param outputFile the file to write to
     * @throws IOException if writing fails
     */
    public static void generateScriptBoilerplate(String className, File outputFile) throws IOException {
        String template =
            "package userScripts;\n\n" +
            "import components.UIColliderComponent;\n" +
            "import engine.GameObject;\n" +
            "import engine.ScriptObject;\n" +
            "import java.awt.Graphics2D;\n\n" +
            "public class " + className + " implements ScriptObject {\n\n" +
            "    // Public variables here will automatically appear in the engine's Inspector window!\n" +
            "    public float exampleSpeed = 5.0f;\n\n" +
            "    // Execution order: lower values run first. Override to customize.\n" +
            "    // @Override\n" +
            "    // public int getExecutionOrder() { return 0; }\n" +
            "    // @Override\n" +
            "    // public int getRenderOrder() { return 0; }\n\n" +
            "    @Override\n" +
            "    public void EarlyUpdate(GameObject parent) {\n" +
            "        // Called first each frame. Use for input, camera setup.\n" +
            "    }\n\n" +
            "    @Override\n" +
            "    public void Update(GameObject parent) {\n" +
            "        // Main gameplay logic. Runs ~60 times a second while playing.\n" +
            "        // Collision-aware movement example:\n" +
            "        //   UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);\n" +
            "        //   if (collider == null || !collider.isOverlapping(parent, otherObject)) {\n" +
            "        //       parent.setGameObject_XPos(parent.getGameObject_XPos() + (int) exampleSpeed);\n" +
            "        //   }\n" +
            "    }\n\n" +
            "    @Override\n" +
            "    public void LateUpdate(GameObject parent) {\n" +
            "        // Called after Update. Use for camera follow, UI positioning.\n" +
            "    }\n\n" +
            "    @Override\n" +
            "    public void FixedUpdate(GameObject parent) {\n" +
            "        // Called at fixed timestep (physics). Currently runs once per frame.\n" +
            "    }\n\n" +
            "    @Override\n" +
            "    public void Render(Graphics2D g2, GameObject parent) {\n" +
            "        // Custom rendering logic. Sorted by getRenderOrder().\n" +
            "    }\n" +
            "}\n";
        java.nio.file.Files.writeString(outputFile.toPath(), template);
    }
}