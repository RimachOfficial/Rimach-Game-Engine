# Rimach Engine: Development Log

## 🚀 Project Overview
**Rimach Engine** is a custom-built game engine written in Java. The primary design philosophy is a **modular editor shell** that strictly separates the engine's core mathematical and logical systems from the visual user interface.

## 🏗️ Core Architecture 
The engine utilizes a **Component-Based Architecture** driven by a master game loop.

*   **The Interface (`ScriptObject`):** Defines a "contract" for all custom behaviors. Any class implementing `ScriptObject` must contain an `Update()` method, standardizing all behaviors.
*   **The Entity (`GameObject`):** The central container for scene logic and hierarchy. Holds integer grid coordinates, a unique `Name`, and maintains an array of attached scripts. Features a recursive parent-child node system utilizing an array of children and a parent pointer.
*   **Scene Management (`Scene.java`):** Maintains the root list of `GameObjects` and handles recursive searches (e.g., `findGameObject()`). Automatically appends indexing if a duplicate GameObject name is detected.

---

## 🛠️ Technical Milestones & Fixes

### 1. JSON Serialization & Scene Graph Reconstruction
*   **The Problem:** Saving parent-child objects to JSON caused infinite recursion (StackOverflow) because the parent references the child, and the child references the parent.
*   **The Fix:** Marked the `parent` pointer as `transient` so Gson ignores it during saving.
*   **The Restoration:** Implemented `restoreParents()` during the load phase to recursively traverse the loaded tree and re-link all child-to-parent pointers in memory.

### 2. Runtime Compilation & Reflection Inspector
*   **Dynamic Loading:** Integrated `javax.tools.JavaCompiler` to compile user scripts from `.java` to `.class` without restarting the engine.
*   **UI Script Management:** Upgraded the `PropertiesWindowPanel` to visually add, view, and remove scripts via a graphical UI. 
*   **Reflection:** The Inspector now scans user scripts via reflection to automatically generate variable input fields.
*   **OS Integration Hook:** Added a mouse listener shortcut where double-clicking any attached script in the inspector automatically opens it in the operating system's default IDE or text editor.

### 3. Robust UI Architecture & Re-entrancy Guards
*   **Event Cascade Prevention:** Added an `isApplying` boolean mutex lock to the Inspector. This prevents `NullPointerExceptions` caused when a modal dialog steals focus and triggers a secondary `focusLost` event mid-execution.
*   **Smart Renaming:** The Inspector utilizes `findGameObject()` to automatically resolve duplicate names, throwing a warning instead of breaking tree logic.
*   **Clean Deselection:** Clicking empty space in the `ObjectPanel` accurately calculates pixel paths to wipe the active selection.

### 4. 2D Visual Rendering Pipeline & Recursive Hierarchy Fixes
*   **Camera System:** Implemented full panning, zooming, and background grid rendering in the `EditorPanel` using an `AffineTransform` state.
*   **[RESOLVED] Deep Component Traversal:** Refactored `updateEachObject()` and the rendering loops to recursively process the entire hierarchy using `flattenHierarchy()` arrays. Child objects now successfully execute their updates and draw relative to their render layers.
*   **Render Layers (Z-Index):** Exposed a dedicated render layer integer in the inspector to cleanly sort visual components before drawing them to the screen.

### 5. Engine Console & Compilation Error Visibility
*   **The Problem:** Compilation errors from `compileAllScripts()` were silently written to `System.err`, invisible to users working inside the graphical editor.
*   **The Fix:** Created `ConsolePanel.java` — a singleton panel with a monospaced, scrollable text area that captures compiler output and displays it in a dedicated "📟 Console" tab within the viewport.
*   **Clear on Play:** The console automatically clears each time the Play button is pressed, ensuring fresh output per run.
*   **Separation of Concerns:** The console is an independent component with a static API (`writeLine`, `write`, `clear`), reusable for any future logging or debug output.

### 6. Native 2D Box Collider Component
*   **The Problem:** The engine had no collision detection system — `MathUtils` only provided point-to-point distance checks, with no AABB or spatial overlap support.
*   **The Solution:** Two new classes:
    *   `BoundingBox.java` (engine package): A pure geometry value object representing an axis-aligned rectangle. Provides `overlaps()`, `containsPoint()`, and `movedBy()` methods with no dependencies on game components.
    *   `UIColliderComponent.java` (components package): A `ScriptObject` with configurable `width` and `height` fields, debug rendering (semi-transparent green outline), and a public API for overlap queries (`isOverlapping()`, `containsPoint()`).
*   **Usage:** User scripts can call `parent.GetComponent(UIColliderComponent.class)` and use `isOverlapping(parent, otherObject)` to detect collisions.

---

## ✅ Resolved Limitations

The following items from the original backlog have been addressed:

1. ~~**Blind Script Failures:** The runtime compiler silently fails on syntax compilation errors; users must monitor external system terminals to notice if user script builds break.~~ → **Resolved in Milestone 5:** Compiler output is now captured and displayed in the in-editor Console tab.

2. ~~**Missing Physics/Collision Context:** While `MathUtils` offers linear calculations and scalar vector distance checks, the engine lacks native AABB or spatial collider components out of the box.~~ → **Resolved in Milestone 6:** `BoundingBox` and `UIColliderComponent` provide full AABB collision detection.