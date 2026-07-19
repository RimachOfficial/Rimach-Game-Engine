# Rimach Game Engine

**Rimach Game Engine** is a custom 2D game engine framework written in Java. Originally conceived for text-based RPG systems, it has evolved to feature a multi-threaded 2D visual rendering viewport and a highly dynamic editor shell.

The primary design philosophy is a **modular editor shell** that strictly separates the engine's core mathematical and logical systems from the visual user interface.

---

## 🏗️ Current Project Architecture

The codebase is split into two major packages to keep the game's core systems decoupled from the editor's Swing UI.

- **`engine/` (Core Logic & Data):**
  - `GameObject.java`: Holds coordinates, scripts, Z-index layers, and hierarchical parent-child relationships.
  - `Scene.java`: Manages the active hierarchy, recursive object hunting, and GSON serialization workflows.
  - `ScriptObject.java`: Interface requiring an `Update()` loop and optional `Render()` hook.
  - `ScriptObjectAdapter.java`: Custom ClassLoader-backed GSON serializer ensuring fresh class bytes bypass standard JVM caching during hot-reloads.
  - `InputManager.java`: Centralized singleton providing raw polling queries for keyboard inputs and real-time mouse vectors/interaction states.
  - `MathUtils.java`: Math utility class providing static helper methods for lerping, clamping, remapping, and distance evaluations.
  - `BoundingBox.java`: Axis-aligned rectangle geometry for collision detection — supports overlap tests, point containment, and positional translation.

- **`components/` (Native Script Components):**
  - `UIShapeComponent.java`: Renders a colored rectangle or oval at the object's position.
  - `UIButtonComponent.java`: Interactive button with hover/press states and click callbacks.
  - `UIChatBoxComponent.java`: Scrollable chat log display.
  - `UILabelComponent.java`: Text label rendering.
  - `UIColliderComponent.java`: Defines a configurable rectangular collider with debug visualization and overlap querying against other colliders.

- **`main/` (Editor & User Interface):**
  - `Main.java`: Entry point; sets up scalable layouts, active project context menus, and global app settings.
  - `GamePanel.java`: Decoupled runtime viewport executing a dedicated `Thread` loop using high-precision `System.nanoTime()` delta timing to safeguard the EDT.
  - `EditorPanel.java`: Workspace canvas utilizing structural flattening arrays to process mouse drag gizmos, viewport zoom states, and layer sorting.
  - `FileSystemPanel.java`: Basic workspace file system explorer supporting quick file creation and directory navigation.
  - `ObjectPanel.java`: Visual tree view managing hierarchy states, parent-child nesting, and entity cleanup.
  - `PropertiesWindowPanel.java`: Reflection-driven inspector displaying primitive transforms and dynamic script configurations.
  - `ConsolePanel.java`: In-editor console tab displaying compiler output, runtime logs, and debug messages with auto-scroll.

---

## ✨ Key Features

- **Multi-Threaded Runtime Workspace:** The game loop runs entirely on an isolated worker thread rather than standard Swing Timers, freeing up the Event Dispatch Thread (EDT) for responsive interface painting.
- **Dynamic Class Loader Re-Loading:** Hot-reloads custom user scripts on the fly by forcing the JVM to dump cached references and compile fresh source files directly into execution memory when entering Play Mode.
- **Reflection-Driven Inspector:** Automatically parses public fields in customized `ScriptObjects` to instantiate matching property fields in the Inspector panel instantly.
- **Direct External Editor Hook:** Double-clicking any attached script class name in the inspector list launches the file instantly inside the host machine's preferred default system IDE.
- **Built-In Console Panel:** Compilation results, syntax errors, and runtime messages are displayed in a dedicated Console tab within the editor — no need to monitor an external terminal.
- **AABB Collision Detection:** The `BoundingBox` geometry class and `UIColliderComponent` provide overlap and point-containment checks for easy object interaction logic.
- **Z-Index Layer Sorting:** A global component rendering layer property allows components to be layered explicitly, preventing overlapping UI glitches.
- **Automatic Duplicate Naming Guard:** Both creation templates and real-time inspector edits enforce naming safety by modifying matching tokens to a `Name[index]` style.
- **Complete Graph Serialization:** Scene structures are written out to readable JSON, relying on `transient` parent bindings to prevent loop failure during storage.

---

## 🚀 How to Build and Run

**Prerequisites:** Java Development Kit (JDK) 17+ and the Google Gson Library.

```bash
# Compile the Source Code (Linux / macOS)
javac -cp "lib/gson-2.14.0.jar:src" -d bin src/main/Main.java

# Execute the Launcher (Linux / macOS)
java -cp "lib/gson-2.14.0.jar:bin" main.Main

# Compile the Source Code (Windows)
javac -cp "lib/gson-2.14.0.jar;src" -d bin src/main/Main.java

# Execute the Launcher (Windows)
java -cp "lib/gson-2.14.0.jar;bin" main.Main