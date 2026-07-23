<div align="center">

# 🎮 Rimach Game Engine

**A lightweight, modular 2D game engine framework written in Java — with a visual editor, hot-reloadable scripts, and a complete runtime loop.**

[![Java Version](https://img.shields.io/badge/Java-17%2B-blue?logo=java)](https://openjdk.org/projects/jdk/17/)
[![License](https://img.shields.io/badge/License-Proprietary-red.svg)](LICENSE)
[![GitHub stars](https://img.shields.io/github/stars/RimachOfficial/Rimach-Game-Engine?style=social)](https://github.com/RimachOfficial/Rimach-Game-Engine)

</div>

---

## ✨ What is Rimach Engine?

Rimach Engine is a **custom-built 2D game engine** written entirely in Java. It combines a visual editor interface with a runtime game loop, enabling rapid prototyping and iteration.

**Key differentiators:**
- **🖥️ Visual Editor** — Scene hierarchy, drag-and-drop positioning, zoom/pan camera, gizmo controls
- **⚡ Hot-Reload Scripts** — Edit code in your IDE, press Play, and see changes instantly — no restart needed
- **🔍 Reflection-Driven Inspector** — Public fields in your scripts automatically become editable properties in the UI
- **🧩 Component-Based Architecture** — Attach behaviors (scripts), shapes, labels, buttons, colliders to any GameObject
- **📜 Full Scene Serialization** — Save/load entire scenes (including hierarchy and script state) as readable JSON

---

## 🖼️ Quick Preview

```
┌─────────────────────────────────────────────────────────┐
│  File  Edit                                             │
├──────────┬──────────────────────────────┬───────────────┤
|          |     [Scene│Game│Console]     |               |
│  Object  │  ┌───┐                       │  Inspector    │
│  Panel   │  │   │  ██  (grid/canvas)    │  ┌──────┐     │
│  ─────   │  └───┘                       │  │Name  │     │
│  Scene   │                              │  │X: 100│     │
│  ├Player │  (EditorPanel with           │  │Y: 200│     │
│  ├Coin 1 │   camera, zoom, gizmos)      │  └──────┘     │
│  └Coin 2 │                              │               │
├──────────┴──────────────────────────────┴───────────────┤
│  [Up]  [New File]   /home/user/project/scenes/          │
└─────────────────────────────────────────────────────────┘
```
*The editor is organized into four panels: Hierarchy Tree (left), Viewport (center), Inspector (right), and File Browser (bottom).*

---

## 🚀 Getting Started

### Prerequisites

- **JDK 17+** (the engine needs `javax.tools.JavaCompiler` for runtime script compilation)
- **Google Gson** library (included at `lib/gson-2.14.0.jar`)

### Build & Run

```bash
# Clone the repository
git clone https://github.com/RimachOfficial/Rimach-Game-Engine.git
cd Rimach-Game-Engine

# Compile
javac -cp "lib/gson-2.14.0.jar:src" -d bin src/main/Main.java

# Run
java -cp "lib/gson-2.14.0.jar:bin" main.Main
```

> **Windows users:** Replace `:` with `;` in classpath separators.

---

## 🏗️ Architecture Overview

```
src/
├── engine/              # Core logic — no GUI dependencies
│   ├── GameObject.java      # Entity with position, hierarchy, scripts
│   ├── Scene.java           # Scene graph + JSON serialization
│   ├── ScriptObject.java    # Interface for all behaviors
│   ├── ScriptObjectAdapter.java  # Custom classloader for hot-reloads
│   ├── InputManager.java    # Keyboard/mouse polling
│   ├── MathUtils.java       # Lerp, clamp, distance, random
│   ├── BoundingBox.java     # AABB collision geometry
│   ├── EasingFunctions.java # 25 easing curves
│   ├── ScreenShake.java     # Camera shake effect
│   ├── TimerManager.java    # Timer / coroutine system
│   ├── ObjectPool.java      # Generic object pooling
│   ├── Pathfinding.java     # Grid-based A* pathfinding
│   └── commands/            # Undo/redo command pattern (9 commands)
├── components/          # Native built-in components
│   ├── UIShapeComponent.java     # Rectangle/oval rendering
│   ├── UILabelComponent.java     # Text with typewriter effect
│   ├── UIButtonComponent.java    # Interactive button
│   ├── UIChatBoxComponent.java   # Scrollable chat box
│   └── UIColliderComponent.java  # AABB collider with debug viz
├── main/                # Editor UI (Swing)
│   ├── Main.java               # Entry point
│   ├── EditorPanel.java        # Camera, grid, gizmos
│   ├── GamePanel.java          # Game loop thread
│   ├── ObjectPanel.java        # Hierarchy tree
│   ├── PropertiesWindowPanel.java # Reflection inspector
│   ├── ConsolePanel.java       # In-editor logging
│   ├── FileSystemPanel.java    # File browser
│   └── SettingsManager.java    # Persisted settings
└── userScripts/         # User-authored scripts
    ├── CoinCollector.java      # Full demo (movement, collision, scoring)
    └── SampleScript.java       # Boilerplate template
```

### Design Philosophy

> **Modular editor shell** — The engine's core mathematical and logical systems (`engine/`) are completely decoupled from the visual Swing user interface (`main/`). This means you can use the engine's features (pathfinding, timers, easing, etc.) from scripts without any GUI dependency.

---

## 🎯 Core Concepts

### GameObject & ScriptObject

Every entity in the scene is a **GameObject**. Behaviors are attached as **ScriptObject** implementations:

```java
public class MyScript implements ScriptObject {
    public float speed = 5.0f;  // Shows up in the Inspector!

    @Override
    public void Update(GameObject parent) {
        // Move right
        parent.setGameObject_XPos(parent.getGameObject_XPos() + (int) speed);
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        g2.setColor(Color.GREEN);
        g2.fillRect(parent.getGameObject_XPos(), parent.getGameObject_YPos(), 32, 32);
    }
}
```

### Script Lifecycle (executed every frame)

```
EarlyUpdate → Update → LateUpdate → FixedUpdate → Render (sorted)
```

### Component Lookup

```java
// Find a single component
UIColliderComponent col = parent.GetComponent(UIColliderComponent.class);

// Find an object by name anywhere in the scene
GameObject coin = GameObject.Find("Coin 1");

// Find an object and get a component in one call
UILabelComponent label = GameObject.FindComponent("Score Display", UILabelComponent.class);
```

---

## 📚 Full Documentation

See the **[Engine Guide](docs/ENGINE_GUIDE.md)** for comprehensive documentation covering:

- ✅ GameObject & ScriptObject system
- ✅ Editor workflow (hierarchy, inspector, scene editor)
- ✅ All 5 native components with field references
- ✅ Writing & attaching custom scripts (with `CoinCollector` walkthrough)
- ✅ Scene management & JSON serialization
- ✅ Play mode workflow & hot-reloading
- ✅ Best practices & common pitfalls
- ✅ Built-in utilities (easing, screen shake, timers, object pooling, pathfinding)

---

## 🧩 Built-In Utilities

| System | Description |
|---|---|
| **EasingFunctions** | 25 easing curves (quad, cubic, bounce, elastic, back, etc.) |
| **ScreenShake** | Decaying camera shake with `shake(intensity, duration)` |
| **TimerManager** | `delay()` and `repeat()` callbacks with cancel support |
| **ObjectPool** | Generic pool for reusing GameObjects (`request()` / `returnObject()`) |
| **Pathfinding** | Grid-based A* pathfinding with 4-directional movement |

---

## 🛠️ Contributing

Contributions are welcome! Before contributing, please read:
- [Contributing Guidelines](CONTRIBUTING.md)
- [Code of Conduct](CODE_OF_CONDUCT.md)

**Important:** By submitting a Pull Request, you agree to grant RimachOfficial full copyright ownership of your contributed code, or sign a Contributor License Agreement (CLA). See the [Contributing Guidelines](CONTRIBUTING.md) for details.

**Quick start for contributors:**
```bash
git clone https://github.com/RimachOfficial/Rimach-Game-Engine.git
cd Rimach-Game-Engine
# Open in your favorite IDE and hack away!
```

---

## 📄 License

This project is **proprietary software** — all rights reserved. See the [LICENSE](LICENSE) file for details.

---

<div align="center">
  <sub>Built with ❤️ using Java & Swing</sub>
</div>