***

# Rimach Engine: Development Log

## 🚀 Project Overview
**Rimach Engine** is a custom-built game engine written in Java. The initial goal was to create a modular editor shell that separates the engine's core logic from the visual user interface, allowing for a component-based workflow.

---

## 🏗️ Core Architecture (The `engine` Package)
The engine uses a **Component-Based Architecture**. Instead of creating rigid hierarchies (like a "Player" class that can do everything), the engine uses "Entities" that have "Scripts" attached to them.

### 1. The Interface (`ScriptObject`)
*   **Purpose:** Defines a "contract" for all behaviors.
*   **How it works:** Any class that implements `ScriptObject` is required to have an `Update()` method. This allows the engine to treat every behavior (movement, combat, timers) exactly the same way.

### 2. The Entity (`GameObject`)
*   **Purpose:** Acts as a container for logic.
*   **How it works:** It maintains a private `ArrayList` of `ScriptObject`s.
*   **Encapsulation:** The list is `private` to prevent external corruption. To add a behavior, a developer must use the `Add_Script()` method (the "Gatekeeper" pattern).
*   **The Execution Chain:** It features an `Update()` method that iterates through all attached scripts and calls their individual `Update()` methods.

---

## 🎨 Visual Layer (The `main` Package)
The UI is built using **Java Swing** and follows an **IDE/Editor Layout** pattern using `BorderLayout`.

### 1. The Editor Shell
The workspace is divided into four distinct regions:
*   **Center (`GamePanel`):** The primary viewport where the game world is rendered.
*   **West (`ObjectPanel`):** A sidebar intended for the Scene Hierarchy (the list of objects in the world).
*   **East (`PropertiesWindowPanel`):** A sidebar intended for inspecting and editing the properties of a selected object.
*   **South (`FileSystemPanel`):** A status bar/file manager at the bottom of the window.

### 2. Special UI Effects
*   **Typewriter Effect (`TextDisplay`):** Uses a `javax.swing.Timer` to append characters one by one at a set interval. Because it runs on the **Event Dispatch Thread (EDT)**, the text animates smoothly without freezing the rest of the application.

### 3. The Heartbeat (The Master Loop)
*   **Location:** `GamePanel`
*   **Mechanism:** A single `javax.swing.Timer` running at ~60 Frames Per Second (16ms delay).
*   **Workflow:** This is the "Central Nervous System." Every 16ms, the loop triggers `updateEachObject()`, which cascades down through every `GameObject` and every `ScriptObject`.
*   **Rendering:** After the logic updates, `repaint()` is called to refresh the screen, ensuring the visual state matches the logical state.

---

## 🛠️ Technical Implementation Details

### Design Patterns Used
*   **Component-Based Design:** Decoupling logic from objects via `ScriptObject`.
*   **Observer/Update Pattern:** The engine "observes" time and tells objects to update via the Master Loop
