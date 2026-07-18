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
*   **The Fix:** Marked the `parent` pointer as `transient` so Gson ignores it during saving[cite: 1].
*   **The Restoration:** Implemented `restoreParents()` during the load phase to recursively traverse the loaded tree and re-link all child-to-parent pointers in memory[cite: 1].

### 2. Runtime Compilation & Reflection Inspector
*   **Dynamic Loading:** Integrated `javax.tools.JavaCompiler` to compile user scripts from `.java` to `.class` without restarting the engine[cite: 1].
*   **UI Script Management:** Upgraded the `PropertiesWindowPanel` to visually add, view, and remove scripts via a graphical UI[cite: 1]. 
*   **Reflection:** The Inspector now scans user scripts via reflection to automatically generate variable input fields[cite: 1].
*   **OS Integration Hook:** Added a mouse listener shortcut where double-clicking any attached script in the inspector automatically opens it in the operating system's default IDE or text editor[cite: 1].

### 3. Robust UI Architecture & Re-entrancy Guards
*   **Event Cascade Prevention:** Added an `isApplying` boolean mutex lock to the Inspector[cite: 1]. This prevents `NullPointerExceptions` caused when a modal dialog steals focus and triggers a secondary `focusLost` event mid-execution[cite: 1].
*   **Smart Renaming:** The Inspector utilizes `findGameObject()` to automatically resolve duplicate names, throwing a warning instead of breaking tree logic[cite: 1].
*   **Clean Deselection:** Clicking empty space in the `ObjectPanel` accurately calculates pixel paths to wipe the active selection[cite: 1].

### 4. 2D Visual Rendering Pipeline & Recursive Hierarchy Fixes
*   **Camera System:** Implemented full panning, zooming, and background grid rendering in the `EditorPanel` using an `AffineTransform` state[cite: 1].
*   **[RESOLVED] Deep Component Traversal:** Refactored `updateEachObject()` and the rendering loops to recursively process the entire hierarchy using `flattenHierarchy()` arrays[cite: 1]. Child objects now successfully execute their updates and draw relative to their render layers[cite: 1].
*   **Render Layers (Z-Index):** Exposed a dedicated render layer integer in the inspector to cleanly sort visual components before drawing them to the screen[cite: 1].

---

## ⚠️ Current Development Focus

**High Priority: Editor Usability & Architectural Upgrades**
*   **File Explorer Interactivity:** Double-clicking files in the `FileSystemPanel` only navigates directories; it needs to be hooked up to automatically parse and load `_scene.json` files into the active project workspace[cite: 1].
*   **Compilation Error Tracking:** Runtime script errors print directly to standard terminal error channels, leaving the engine user blind inside the graphical interface if a syntax error breaks compilation[cite: 1].
