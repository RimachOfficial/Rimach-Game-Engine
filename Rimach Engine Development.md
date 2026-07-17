```markdown
# Rimach Engine: Development Log

## 🚀 Project Overview
**Rimach Engine** is a custom-built game engine written in Java[cite: 4]. The primary design philosophy is a **modular editor shell** that strictly separates the engine's core mathematical and logical systems from the visual user interface[cite: 4].

## 🏗️ Core Architecture 
The engine utilizes a **Component-Based Architecture** driven by a master game loop[cite: 4].

*   **The Interface (`ScriptObject`):** Defines a "contract" for all custom behaviors[cite: 4]. Any class implementing `ScriptObject` must contain an `Update()` method, standardizing all behaviors[cite: 4].
*   **The Entity (`GameObject`):** The central container for scene logic and hierarchy[cite: 4]. Holds integer grid coordinates, a unique `Name`, and maintains an array of attached scripts[cite: 4]. Features a recursive parent-child node system utilizing an array of children and a parent pointer[cite: 4].
*   **Scene Management (`Scene.java`):** Maintains the root list of `GameObjects` and handles recursive searches (e.g., `findGameObject()`)[cite: 4]. Automatically appends indexing if a duplicate GameObject name is detected[cite: 4].

---

## 🛠️ Technical Milestones & Fixes

### 1. JSON Serialization & Scene Graph Reconstruction
*   **The Problem:** Saving parent-child objects to JSON caused infinite recursion (StackOverflow) because the parent references the child, and the child references the parent[cite: 4].
*   **The Fix:** Marked the `parent` pointer as `transient` so Gson ignores it during saving[cite: 4].
*   **The Restoration:** Implemented `restoreParents()` during the load phase to recursively traverse the loaded tree and re-link all child-to-parent pointers in memory[cite: 4].

### 2. Runtime Compilation & Reflection Inspector
*   **Dynamic Loading:** Integrated `javax.tools.JavaCompiler` to compile user scripts from `.java` to `.class` without restarting the engine.
*   **UI Script Management:** Upgraded the `PropertiesWindowPanel` to visually add, view, and remove scripts via a graphical UI. 
*   **Reflection:** The Inspector now scans user scripts via reflection to automatically generate variable input fields.

### 3. Robust UI Architecture & Re-entrancy Guards
*   **Event Cascade Prevention:** Added an `isApplying` boolean mutex lock to the Inspector[cite: 4]. This prevents `NullPointerExceptions` caused when a modal dialog steals focus and triggers a secondary `focusLost` event mid-execution[cite: 4].
*   **Smart Renaming:** The Inspector utilizes `findGameObject()` to automatically resolve duplicate names, throwing a warning instead of breaking tree logic[cite: 4].
*   **Clean Deselection:** Clicking empty space in the `ObjectPanel` accurately calculates pixel paths to wipe the active selection[cite: 4].

### 4. 2D Visual Rendering Pipeline
*   Replaced the strictly text-based constraints with a functional 2D Editor Viewport.
*   Implemented panning, zooming, and background grid rendering.
*   Hooked up a `Render(Graphics2D, GameObject)` pipeline for active scripts to draw to the screen.

---

## ⚠️ Current Development Focus

**High Priority: Recursive Execution & Child Object Visibility**
*   **The Issue:** Child objects do not display properly in the editor or game runtime.
*   **The Cause:** `updateEachObject()` inside `GamePanel.java` currently only iterates through the scene's root objects[cite: 4].
*   **Next Steps:** Refactor the core loop to recursively crawl the GameObject tree so that nested children process their spatial data, `Update()`, and `Render()` logic.

```