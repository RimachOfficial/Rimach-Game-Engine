# Rimach Game Engine

**Rimach Game Engine** is a custom 2D game engine framework written in Java. It is specifically built for creating **text-based RPGs, interactive fiction, and visual-novel-style games** utilizing Java Swing components.

Instead of drawing continuous pixel graphics onto a canvas, the engine's design leverages Swing components—using `JLabels` for output, `JButtons` for player choices, and a custom `TextDisplay` class for retro-style typewriter dialogue delivery.

---

## 🏗️ Current Project Architecture

The codebase is split into two major packages to keep the game's core mathematical and logical systems decoupled from the editor's Swing UI.

```text
src/
├── engine/                       # CORE LOGIC & DATA
│   ├── GameObject.java           # Holds coordinates, scripts, and hierarchical parent-child relationships[cite: 1]
│   ├── Scene.java                # Manages the active hierarchy, recursive searches, and GSON serialization[cite: 1]
│   ├── ScriptObject.java         # Interface requiring an Update() method for attached behaviors[cite: 1]
│   └── ScriptObjectAdapter.java  # Custom GSON serializer to cleanly save/load polymorphic scripts[cite: 1]
│
├── main/                         # EDITOR & USER INTERFACE
│   ├── Main.java                 # Entry point; sets up panels, window framework, and the File menu bar[cite: 1]
│   ├── GamePanel.java            # Primary runtime viewport; runs a ~60FPS loop via javax.swing.Timer[cite: 1]
│   ├── FileSystemPanel.java      # Basic directory explorer to browse files and create new scene files[cite: 1]
│   ├── ObjectPanel.java          # Visual hierarchy tree that handles object selection, creation, and nesting[cite: 1]
│   ├── PropertiesWindowPanel.java# Properties Inspector to edit GameObject names and grid coordinates[cite: 1]
│   └── TextDisplay.java          # Non-blocking typewriter timer for narrative text presentation[cite: 1]
│
└── playerScripts/                # CUSTOM BEHAVIORS
    └── TestScript.java           # A standard output script template[cite: 1]

```

---

## 🔎 Key Features (What Actually Works Right Now)

* **Custom Scene Graph Hierarchy:** Supports unlimited nesting of parent and child `GameObjects`.


* **Automatic Duplicate Naming Guard:** Both the visual creation menu and the Properties Inspector automatically rename duplicates to a clean `Name[1]`, `Name[2]` format with warning dialogues to protect key selection logic.


* **Fully Restored GSON Serialization:** Saves the entire nested scene tree to a structured `.json` format. It utilizes a `transient parent` pointer structure to prevent infinite serialization loops, and automatically re-links child-to-parent references upon loading.


* **Deselection Event Handler:** Clicking on any blank space in the visual hierarchy panel immediately clears the active selection and the Properties Inspector.


* **Re-entrancy Locked Inspector:** The Properties Inspector updates variables either on `ENTER` or when a field loses focus, guarded by logical locks to prevent null-pointer crashes during modal dialog prompts.



---

## ⚠️ Core Limitations & Current Constraints

Because the engine is actively in development, there are major constraints to keep in mind when working with the current build:

1. **No Visual Graphical Renderer:** The engine does *not* draw image assets, sprites, or custom shapes onto the `GamePanel` screen. Currently, the visual panel only displays text elements via Swing `JLabel` elements.


2. **No UI Script Manager:** There is no component manager in the Properties Inspector. You cannot add, remove, or view attached scripts visually; it is strictly restricted to editing Name, Position X, and Position Y values.


3. **Scripts Must Be Added via Code:** To attach a behavior to a `GameObject`, you must manually edit the source code and call the `.Add_Script()` method.


4. **No Recursive Script Execution:** The master loop in `GamePanel.java` only updates root-level objects. If you attach a script to a child object that is nested inside another object, **its `Update()` logic will not run** because the game loop does not crawl down the tree.



---

## 🚀 How to Build and Run

### Prerequisites

* **Java Development Kit (JDK):** Version 17 or higher.
* **External Library:** [Google Gson Library](https://github.com/google/gson) (Required to handle the JSON saving/loading pipeline).



### 1. Compile the Source Code

Navigate to your project's root folder and run the Java compiler, linking the GSON JAR file in your classpath:

```bash
# On Windows
javac -cp "lib/gson-2.10.1.jar;src" -d bin src/main/Main.java

# On Linux / macOS
javac -cp "lib/gson-2.10.1.jar:src" -d bin src/main/Main.java

```

### 2. Execute the Launcher

Run the compiled project through your command line tool:

```bash
# On Windows
java -cp "lib/gson-2.10.1.jar;bin" main.Main

# On Linux / macOS
java -cp "lib/gson-2.10.1.jar:bin" main.Main

```

---

## 🎮 Writing and Attaching Behaviors (Current Framework)

To run custom script logic inside your game, follow these manual steps:

### 1. Define Your Script Class

Create your class file inside the `playerScripts` folder and implement `ScriptObject`:

```java
package playerScripts;

import engine.ScriptObject;

public class MyCustomScript implements ScriptObject {
    @Override
    public void Update() {
        // Runs every single frames (Only if attached to a root-level GameObject!)
        System.out.println("Script update loop running.");
    }
}

```

### 2. Manually Bind it in Your Code

Since there is no drag-and-drop editor UI for scripts yet, programmatically instantiate and assign it to a root object inside your engine setup code:

```java
// Create the game entity
GameObject player = new GameObject(5, 10, "PlayerOne");

// Attach your behavior manually
player.Add_Script(new MyCustomScript());

// Add it to the active scene as a ROOT object so it receives loop updates
Main.activeScene.Add_GameObjects(player);

```
