```markdown
# Rimach Engine: Development Log

## 🚀 Project Overview
**Rimach Engine** is a custom-built game engine written in Java[cite: 1]. It is designed specifically to create 2D text-based RPGs, interactive fiction, and visual-novel-style games using Java Swing components (like `JLabels` and `JButtons`) rather than traditional canvas rendering[cite: 1].

The primary design philosophy is a **modular editor shell** that strictly separates the engine's core mathematical and logical systems from the visual user interface[cite: 1].

---

## 🏗️ Core Architecture (The `engine` Package)
The engine utilizes a **Component-Based Architecture** driven by a master game loop.

### 1. The Interface (`ScriptObject`)
*   **Purpose:** Defines a "contract" for all custom behaviors[cite: 1].
*   **How it works:** Any class implementing `ScriptObject` must contain an `Update()` method[cite: 1]. This standardizes all behaviors (dialogue triggers, timers, events)[cite: 1].

### 2. The Entity (`GameObject`)
*   **Purpose:** The central container for scene logic and hierarchy[cite: 1].
*   **Data:** Holds `x` and `y` integer grid coordinates, a unique `Name`, and maintains a `private` array of attached scripts[cite: 1].
*   **Hierarchy:** Features a recursive parent-child node system utilizing an array of children and a parent pointer[cite: 1].

### 3. Scene Management (`Scene.java`)
*   **Data Structure:** Maintains the root list of `GameObjects` and handles recursive searches (e.g., `findGameObject()`)[cite: 1].
*   **Collision Prevention:** Automatically appends indexing (e.g., `Name[1]`, `Name[2]`) if a duplicate GameObject name is detected upon creation[cite: 1].

---

## 🎨 Visual Layer (The `main` Package)
The UI is built using **Java Swing** and follows an **IDE/Editor Layout** using a `BorderLayout`[cite: 1].

### 1. The Editor Shell Layout
*   **Center (`GamePanel`):** The runtime viewport hosting the 16ms master game loop (running at ~60 FPS)[cite: 1].
*   **West (`ObjectPanel`):** The Scene Hierarchy tree (`JTree`) for selecting, creating, and deleting objects[cite: 1].
*   **East (`PropertiesWindowPanel`):** The live Inspector for safely editing coordinates and names[cite: 1].
*   **South (`FileSystemPanel`):** A directory browser for managing `.json` scene files[cite: 1].

### 2. Special Systems
*   **TextDisplay:** Uses a non-blocking `javax.swing.Timer` to create retro typewriter effects on the Event Dispatch Thread (EDT)[cite: 1].

---

## 🛠️ Recent Technical Milestones & Fixes

### 1. JSON Serialization & Scene Graph Reconstruction
*   **The Problem:** Saving parent-child objects to JSON caused infinite recursion (StackOverflow) because the parent references the child, and the child references the parent[cite: 1].
*   **The Fix:** Marked the `parent` pointer as `transient` so Gson ignores it during saving[cite: 1].
*   **The Restoration:** Implemented `restoreParents()` during the load phase to recursively traverse the loaded tree and re-link all child-to-parent pointers in memory[cite: 1].

### 2. Robust UI Architecture & Re-entrancy Guards
*   **Smart Renaming:** The Inspector now utilizes `findGameObject()` to automatically resolve duplicate names edited by the user, throwing a `JOptionPane` warning instead of breaking tree logic[cite: 1].
*   **Event Cascade Prevention:** Added an `isApplying` boolean mutex lock to the Inspector. This prevents `NullPointerExceptions` caused when a modal dialog steals focus and triggers a secondary `focusLost` event mid-execution[cite: 1].
*   **Separation of Concerns:** Consolidated `ActionListener` and `FocusListener` logic for text fields into a single `registerSubmitBehavior()` helper method[cite: 1].
*   **Deselection Logic:** Clicking empty space in the `ObjectPanel` now accurately calculates pixel paths to wipe the active selection and clear the Inspector[cite: 1].

---

## ⚠️ Current Engine Limitations (To-Do / Backlog)

While the data architecture is highly robust, the engine currently has specific constraints that dictate how development must proceed:

1.  **Scripts are Programmatic Only:** There is currently no UI in the `PropertiesWindowPanel` to visually attach, view, or remove `ScriptObjects`[cite: 1]. Developers must assign scripts manually in the Java code via `Add_Script()`[cite: 1].
2.  **Root-Level Execution Only:** The `updateEachObject()` method inside `GamePanel.java` currently only iterates through the scene's root objects[cite: 1]. Scripts attached to nested child objects will **not** execute their `Update()` loops until a recursive traversal update loop is implemented[cite: 1].
3.  **No Graphical Rendering Pipeline:** Visual representation is currently limited to Swing `JLabel` additions; coordinate data (`x` and `y`) is stored perfectly but is not yet mapped to a visual rendering grid[cite: 1].

```