```markdown
# Rimach Game Engine

**Rimach Game Engine** is a custom 2D game engine framework written in Java. Originally conceived for text-based RPG systems, it has evolved to feature a multi-threaded 2D visual rendering viewport and a highly dynamic editor shell[cite: 1]. 

The primary design philosophy is a **modular editor shell** that strictly separates the engine's core mathematical and logical systems from the visual user interface.

---

## 🏗️ Current Project Architecture

The codebase is split into two major packages to keep the game's core systems decoupled from the editor's Swing UI.

*   **`engine/` (Core Logic & Data):**
    *   `GameObject.java`: Holds coordinates, scripts, Z-index layers, and hierarchical parent-child relationships[cite: 1].
    *   `Scene.java`: Manages the active hierarchy, recursive object hunting, and GSON serialization workflows[cite: 1].
    *   `ScriptObject.java`: Interface requiring an `Update()` loop and optional `Render()` hook[cite: 1].
    *   `ScriptObjectAdapter.java`: Custom ClassLoader-backed GSON serializer ensuring fresh class bytes bypass standard JVM caching during hot-reloads[cite: 1].
    *   `InputManager.java`: Centralized singleton providing raw polling queries for keyboard inputs and real-time mouse vectors/interaction states[cite: 1].
    *   `MathUtils.java`: Math utility class providing static helper methods for lerping, clamping, remapping, and distance evaluations[cite: 1].
*   **`main/` (Editor & User Interface):**
    *   `Main.java`: Entry point; sets up scalable layouts, active project context menus, and global app settings[cite: 1].
    *   `GamePanel.java`: Decoupled runtime viewport executing a dedicated `Thread` loop using high-precision `System.nanoTime()` delta timing to safeguard the EDT[cite: 1].
    *   `EditorPanel.java`: Workspace canvas utilizing structural flattening arrays to process mouse drag gizmos, viewport zoom states, and layer sorting[cite: 1].
    *   `FileSystemPanel.java`: Basic workspace file system explorer supporting quick file creation and directory navigation[cite: 1].
    *   `ObjectPanel.java`: Visual tree view managing hierarchy states, parent-child nesting, and entity cleanup[cite: 1].
    *   `PropertiesWindowPanel.java`: Reflection-driven inspector displaying primitive transforms and dynamic script configurations[cite: 1].

---

## ✨ Key Features

*   **Multi-Threaded Runtime Workspace:** The game loop runs entirely on an isolated worker thread rather than standard Swing Timers, freeing up the Event Dispatch Thread (EDT) for responsive interface painting[cite: 1].
*   **Dynamic Class Loader Re-Loading:** Hot-reloads custom user scripts on the fly by forcing the JVM to dump cached references and compile fresh source files directly into execution memory when entering Play Mode[cite: 1].
*   **Reflection-Driven Inspector:** Automatically parses public fields in customized `ScriptObjects` to instantiate matching property fields in the Inspector panel instantly[cite: 1].
*   **Direct External Editor Hook:** Double-clicking any attached script class name in the inspector list launches the file instantly inside the host machine's preferred default system IDE[cite: 1].
*   **Z-Index Layer Sorting:** A global component rendering layer property allows components to be layered explicitly, preventing overlapping UI glitches[cite: 1].
*   **Automatic Duplicate Naming Guard:** Both creation templates and real-time inspector edits enforce naming safety by modifying matching tokens to a `Name[index]` style[cite: 1].
*   **Complete Graph Serialization:** Scene structures are written out to readable JSON, relying on `transient` parent bindings to prevent loop failure during storage[cite: 1].

---

## ⚠️ Core Limitations & Backlog

1.  **Passive File Browsing:** The `FileSystemPanel` cannot open project assets or update scenes; clicking a JSON scene profile does not load it into the engine runner[cite: 1].
2.  **Blind Script Failures:** The runtime compiler silently fails on syntax compilation errors; users must monitor external system terminals to notice if user script builds break[cite: 1].
3.  **Missing Physics/Collision Context:** While `MathUtils` offers linear calculations and scalar vector distance checks, the engine lacks native AABB or spatial collider components out of the box[cite: 1].

---

## 🚀 How to Build and Run

**Prerequisites:** Java Development Kit (JDK) 17+ and the Google Gson Library.

```bash
# Compile the Source Code (Windows)
javac -cp "lib/gson-2.10.1.jar;src" -d bin src/main/Main.java

# Execute the Launcher (Windows)
java -cp "lib/gson-2.10.1.jar;bin" main.Main

```

```


