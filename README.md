```markdown
# Rimach Game Engine

**Rimach Game Engine** is a custom 2D game engine framework written in Java[cite: 5]. It was originally conceived for text-based RPGs utilizing Java Swing components[cite: 5], but has evolved to include a visual 2D rendering viewport and a highly dynamic editor shell[cite: 4]. 

The primary design philosophy is a **modular editor shell** that strictly separates the engine's core mathematical and logical systems from the visual user interface[cite: 4].

---

## 🏗️ Current Project Architecture

The codebase is split into two major packages to keep the game's core systems decoupled from the editor's Swing UI[cite: 5].

*   **`engine/` (Core Logic & Data):**
    *   `GameObject.java`: Holds coordinates, scripts, and hierarchical parent-child relationships[cite: 5].
    *   `Scene.java`: Manages the active hierarchy, recursive searches, and GSON serialization[cite: 5].
    *   `ScriptObject.java`: Interface requiring an `Update()` method for attached behaviors[cite: 5].
    *   `ScriptObjectAdapter.java`: Custom GSON serializer to cleanly save/load polymorphic scripts[cite: 5].
*   **`main/` (Editor & User Interface):**
    *   `Main.java`: Entry point; sets up panels, window framework, and the File menu bar[cite: 5].
    *   `GamePanel.java`: Primary runtime viewport; runs a ~60FPS loop via `javax.swing.Timer`[cite: 5].
    *   `FileSystemPanel.java`: Basic directory explorer to browse and create new scene files[cite: 5].
    *   `ObjectPanel.java`: Visual hierarchy tree that handles object selection, creation, and nesting[cite: 5].
    *   `PropertiesWindowPanel.java`: Properties Inspector to edit GameObject data and manage scripts[cite: 5].

---

## ✨ Key Features

*   **Runtime Script Compilation:** Mimics professional engine workflows by using `javax.tools.JavaCompiler` to dynamically compile and load `.java` user scripts directly within the editor.
*   **Reflection-Driven Inspector:** Automatically scans user-attached scripts for public variables and generates dynamic UI input fields in the Properties Window.
*   **Script Manager UI:** A fully functional graphical interface in the Inspector to add, view, edit, and remove `ScriptObjects` from GameObjects on the fly.
*   **2D Editor Viewport:** Features a functional 2D camera with panning, zooming, background grid drawing, and real-time script rendering hooks (`script.Render()`).
*   **Custom Scene Graph Hierarchy:** Supports unlimited nesting of parent and child `GameObjects`[cite: 5].
*   **Automatic Duplicate Naming Guard:** Both the visual creation menu and the Properties Inspector automatically rename duplicates to a clean `Name[1]`, `Name[2]` format to protect key selection logic[cite: 5].
*   **Fully Restored GSON Serialization:** Saves the entire nested scene tree to a structured `.json` format[cite: 5]. Utilizes a `transient parent` pointer structure to prevent infinite serialization loops[cite: 5]. Automatically re-links child-to-parent references upon loading[cite: 5].

---

## ⚠️ Core Limitations & Backlog

1.  **[IN PROGRESS] Recursive Object Updates:** Currently, the master loop in `GamePanel.java` only updates root-level objects[cite: 5]. Scripts attached to nested child objects will **not** execute their `Update()` loops until a recursive traversal update loop is implemented[cite: 4, 5]. **Child Objects are currently not visible in the game or editor.**
2.  **Thread Decoupling:** The game loop relies on a single-threaded Swing `Timer`[cite: 5]. Heavy mathematical calculations in user scripts risk blocking the Event Dispatch Thread (EDT).

---

## 🚀 How to Build and Run

**Prerequisites:** Java Development Kit (JDK) 17+ and the Google Gson Library[cite: 5].

```bash
# Compile the Source Code (Windows)
javac -cp "lib/gson-2.10.1.jar;src" -d bin src/main/Main.java

# Execute the Launcher (Windows)
java -cp "lib/gson-2.10.1.jar;bin" main.Main

```