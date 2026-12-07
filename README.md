<div align="center">

# Rimach Game Engine

**A Java engine and visual editor for text-based, story-driven RPGs: games that read like a terminal adventure but give the player far more control than a command prompt.**

[![Release 1.0.0](docs/images/badge-release-1.0.0.svg)](https://github.com/RimachOfficial/Rimach-Game-Engine/releases)
[![Java Version](https://img.shields.io/badge/Java-17%2B-blue?logo=java)](https://openjdk.org/projects/jdk/17/)
[![License](https://img.shields.io/badge/License-Proprietary-red.svg)](LICENSE)
[![GitHub stars](https://img.shields.io/github/stars/RimachOfficial/Rimach-Game-Engine?style=flat&label=Stars&color=yellow)](https://github.com/RimachOfficial/Rimach-Game-Engine/stargazers)

</div>

---

## What is Rimach Engine?

Rimach Engine is a **custom-built engine for text-based, story-driven RPGs**, written entirely in Java. Text is at the centre: story boxes that type out line by line, labels and buttons for choices, and menus. Around the text you get a real 2D scene, so the player can click, move, explore and watch the world react instead of only typing commands. A visual editor and a runtime game loop let you go from prototype to a released game.

The 1.0 engine is single-player and built to be event-driven: threads sleep until there is work, with no polling or busy-waiting.

<div align="center">

<img width="768" alt="Typing commands in the Macbeth sample: suggestions, Tab completion and colour-coded words" src="docs/images/macbeth_typing.gif" />

</div>

**What you get today:**
 - Story games: a story log that keeps what the game said and what the player typed (`UIStoryLogComponent`), a typed input box with suggestions, Tab completion and colour-coded words (`UITextInputComponent`), and one command system behind typing and clicking (`CommandProcessor`, `CommandButton`), including asking the player questions
 - Text adventures: rooms are scenes (`RoomComponent`) linked by a `WorldComponent` hub that keeps items, inventory, visited rooms and game variables, and gives you go, look, take, drop and inventory
 - Save games: `GameSave.save("name", player)`, `GameSave.load(player)` and `GameSave.hasSave(player)`, separate from scene files
 - Objects that survive scene loads, like Unity's `DontDestroyOnLoad` (Keep on Load), for the story's hub, music or a HUD
 - Text and story UI: `UIChatBoxComponent` story boxes with word wrap and a typewriter effect (`say(text)`), `UILabelComponent` text, `UIButtonComponent` choices, and screen-space UI that keeps working while the game is paused
 - Scenes as chapters: switch scenes during play with `SceneLoader`, and drive a story or day clock with `ITimeProvider`
 - Visual editor: scene hierarchy, drag-and-drop positioning, zoom/pan camera, gizmos, undo/redo
 - Hot-reload scripts: edit code in your IDE, press Play, and see the change with no restart
 - Reflection-driven inspector: public fields in your scripts become editable properties
 - Component-based objects: attach scripts, sprites, shapes, labels, buttons, colliders, particles, lights and audio to any GameObject
 - Readable saves: whole scenes, including hierarchy and script state, are stored as JSON
 - 2D scene rendering: camera, tilemaps, particles, lighting and layers for the world around the text

**Planned, not built yet:** a dialogue-tree system with branching conversations, and editing the World's room and item lists in the inspector.
---

<div align="center">

<img width="768" alt="The fifth ingredient goes in and the cauldron boils over with particles" src="docs/images/macbeth_cauldron.gif" />
<br><br>
<img width="380" alt="Colour-coded input: a known command in green, an unknown word in red" src="docs/images/macbeth_colours_and_errors.png" />&nbsp;&nbsp;&nbsp;&nbsp;<img width="380" alt="The witches' spell, the end of the adventure and a score of 15 of 15" src="docs/images/macbeth_win.png" />
<br>
<sub>The Macbeth text adventure sample (<code>./samples/macbeth/play.sh</code>)</sub>

</div>

## Getting Started

### Prerequisites

 - JDK 17+ (the engine needs `javax.tools.JavaCompiler` for runtime script compilation)
 - Google Gson library (included at `lib/gson-2.14.0.jar`)

### Build & Run

```bash
# Clone the repository
git clone https://github.com/RimachOfficial/Rimach-Game-Engine.git
cd Rimach-Game-Engine
```

| Task | Command |
|---|---|
| **Build** (no tests) | `./build.sh` |
| **Build + run tests** | `./build.sh --run-tests` (or `./test.sh`) |
| **Test only** | `./test.sh --test-only` |
| **Validate scene JSON** | `./build.sh --validate` |
| **Clean build** | `./build.sh --clean --run-tests` |
| **Rebuild user scripts** (after `git pull`) | `./build.sh --user-scripts` |
| **Run the editor** | `./run.sh` |

> **Windows users:** Run these commands in Git Bash, which comes with Git for Windows.

### Sample: a Macbeth text adventure

**In the Middle, a Cauldron Boiling** is a ten-room text adventure on main that uses the story pieces: rooms as scenes, a kept World hub, typed and clicked commands, a story log, save games, a name prompt and particles for the big moments. Bring the witches their five ingredients:

```bash
./samples/macbeth/play.sh
```

See [samples/macbeth/README.md](samples/macbeth/README.md) for the map and how it is built.

### Showcase: Last Light

**Last Light**, a top-down night-survival game, shows what else the engine can do: tilemaps, lights and shadows, enemy AI, particles, sound, day and night. It lives on its own branch so the engine stays focused on story-driven RPGs:

```bash
git checkout last-light-showcase
./run_demo.sh
```

---

## Architecture Overview

```
src/
├── engine/               # Core runtime logic
│   ├── GameObject.java       # Entity with position, hierarchy, scripts
│   ├── Scene.java            # Scene graph + JSON serialization
│   ├── ScriptObject.java     # Interface for all behaviors
│   ├── ScriptObjectAdapter.java  # Custom classloader for hot-reloads
│   ├── EngineContext.java    # Static service locator (collision, scene, delta time)
│   ├── GameLoop.java         # Reusable fixed 60 Hz timestep loop + profiling
│   ├── InputManager.java     # Keyboard/mouse polling
│   ├── CollisionSystem.java  # AABB collision + spatial partitioning
│   ├── LightSystem.java      # 2D lighting and shadows
│   ├── AudioManager.java     # Music/SFX playback + volume controls
│   ├── Camera.java           # View transform, zoom, follow
│   ├── ParticleEmitter.java  # High-performance particle bursts
│   ├── Pathfinding.java      # Grid-based A* pathfinding
│   ├── SpriteBatcher.java    # Per-thread sprite batching for drawQuad
│   ├── TextureManager.java   # Texture loading/caching
│   ├── SceneRenderer.java    # Layered render pipeline
│   ├── SceneUpdater.java     # Ordered update pipeline
│   ├── ParallelRenderer.java # Multi-threaded scene drawing (up to 4 threads)
│   ├── ParallelDispatcher.java # Multi-threaded update phases (opt-in)
│   ├── math/                 # BoundingBox, ColorUtils, GeometryUtils
│   ├── collision/            # SpatialGrid, MovementResolver, TilemapCollider
│   ├── pathfinding/          # AStarSolver, FlowField
│   ├── particles/            # ParticleSimulator, ParticleRenderer, snapshot system
│   ├── scene/                # SceneSerializer, CrossReferenceResolver, NameResolver
│   ├── story/                # StoryLog, LogLayout, input assist, commands (story/command/)
│   ├── save/                 # GameSave: save and load script fields of game objects
│   └── commands/             # Undo/redo command pattern
├── components/           # Native built-in components
│   ├── SpriteComponent.java       # Textured sprite rendering
│   ├── AnimationComponent.java    # Frame-based sprite animation
│   ├── TilemapComponent.java      # Layered tilemap rendering
│   ├── LightComponent.java        # Point light source
│   ├── ParticleEffectComponent.java  # Configurable particle effects
│   ├── CameraFollowComponent.java # Smooth camera tracking
│   ├── MusicPlayerComponent.java  # Looping background music
│   ├── SFXPlayerComponent.java    # One-shot sound effects
│   ├── UIShapeComponent.java      # Rectangle/oval rendering
│   ├── UILabelComponent.java      # Text with typewriter effect
│   ├── UIButtonComponent.java     # Interactive button
│   ├── UIChatBoxComponent.java    # Scrollable chat box
│   ├── UIColliderComponent.java   # AABB collider with debug viz
│   ├── UIStoryLogComponent.java   # Story so far, typed out, scrollable, savable
│   ├── UITextInputComponent.java  # Typed input with suggestions and colours
│   ├── CommandProcessor.java      # Runs typed and clicked commands
│   ├── CommandButton.java         # A button that runs a command
│   ├── WorldComponent.java        # Text adventure hub: rooms, items, variables
│   ├── RoomComponent.java         # A scene's room: exits and descriptions
│   └── FollowParentTransform.java # Child transform inheritance
├── main/                # Editor UI (Swing) + launchers
│   ├── Main.java               # Editor entry point
│   ├── StandalonePlayer.java   # Standalone runtime (exported games)
│   ├── EditorPanel.java        # Camera, grid, gizmos
│   ├── GamePanel.java          # Game loop thread
│   ├── ObjectPanel.java        # Hierarchy tree
│   ├── PropertiesWindowPanel.java # Reflection inspector
│   ├── ConsolePanel.java       # In-editor logging
│   ├── FileSystemPanel.java    # File browser
│   ├── SettingsManager.java    # Persisted settings
│   ├── TilemapEditorDialog.java / SpriteSheetEditorDialog.java  # Asset tools
│   └── inspector/              # Dynamic field UI + ScriptCompiler
├── userScripts/         # User-authored scripts (hot-reloadable); macbeth/ is the sample's
└── testScripts/         # Unit tests + performance benchmarks
```

### Design Philosophy

> **Modular editor shell** — The engine's runtime (`engine/`, `components/`) does not depend on the Swing editor (`main/`). The editor plugs into it through small hooks: `EngineLog` for console output, `EngineSettings` for asset folders and volumes, and `EditorHooks` for the selected viewport tab. Both the editor (`main.Main`) and the standalone launcher (`main.StandalonePlayer`) resolve runtime singletons through `EngineContext`, so the same scripts run in the editor and standalone. Game scripts extend the engine through interfaces (`ScreenSpaceRenderer`, `PlayStopListener`, `ITimeProvider`) and inspector annotations, so the editor never refers to a particular game.

For a map of every system, the key files, and the main flows (game loop, save/load, hot-reload, Play mode), read **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)**.

---

## Core Concepts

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
EarlyUpdate → FixedUpdate → Update → LateUpdate → Render (sorted)
```

All collision/physics logic must go in `FixedUpdate`; gameplay reactions belong in `Update`; camera/UI follows in `LateUpdate`. The scripts on an object run in `getExecutionOrder()` order and draw in `getRenderOrder()` order, lowest first.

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

## Built-In Engine Systems

| System | Description |
|---|---|
| **CollisionSystem** | AABB collisions with `SpatialGrid` spatial partitioning, `MovementResolver` sliding, `TilemapCollider` |
| **LightSystem** | 2D lighting with point lights and shadow polygons (`LightComponent`) |
| **Particles** | CPU-friendly `ParticleEmitter` / `ParticleSimulator` with configurable shapes, colors, and snapshots. The simulation thread runs only while particles exist and are in view; emitters outside the camera's reach don't emit |
| **PlayerSpawner / Prefab** | A `PlayerSpawner` places the player on Play. If the scene has none, it creates one from its prefab, or else from its child object (right-click the player > **Make Player Spawner**). A player placed in the scene by hand carries a `PlayerTag`. Save any object with **Edit > Save as Prefab...** |
| **Pathfinding** | Grid-based A* (`Pathfinding`) plus high-performance `AStarSolver` and `FlowField` |
| **SpriteBatcher** | Per-thread sprite batching; quads queued with `ScriptObject.drawQuad` are drawn in order right after each script renders |
| **TimerManager** | `delay()` and `repeat()` callbacks with cancel support |
| **ObjectPool** | Generic pool for reusing GameObjects (`request()` / `returnObject()`) |
| **EasingFunctions** | 24 easing curves (quad, cubic, bounce, elastic, back, etc.) |
| **ScreenShake** | Decaying camera shake with `shake(intensity, duration)` |
| **AudioManager** | Background music + SFX with volume clamping (`MusicPlayerComponent`, `SFXPlayerComponent`) |
| **ParallelRenderer** | Draws large scenes on up to 4 threads (one per CPU core), keeping exact layer order; small scenes draw on one thread |
| **ParallelDispatcher** | Multi-threaded update phases for scripts written to run in parallel (opt-in; play mode updates on one thread) |
| **GameLoop** | Fixed 60 Hz loop with FPS tracking and rolling tick profiling (min/max/avg, slow-tick warnings). Between frames the thread sleeps through a `FramePacer`: **parkNanos** (tick rate) or **VSync** (display rate), chosen in **File → Preferences → Frame Pacing** and exported with the game |
| **DebugOverlay / FpsTracker** | Runtime diagnostics |
| **Story** | `StoryLog` + `UIStoryLogComponent`, `UITextInputComponent`, `CommandProcessor` (verbs, synonyms, shortcuts, suggestions, `ask`), `WorldComponent` + `RoomComponent` for text adventures |
| **GameSave** | Script-level save games by object name, one JSON file per slot, written by a writer thread that sleeps until there is work |
| **Keep on Load** | Top-level objects carried into every scene loaded during play |

---

## Full Documentation

See **[Architecture](docs/ARCHITECTURE.md)** for how the systems fit together, and the **[Engine Guide](docs/ENGINE_GUIDE.md)** for comprehensive documentation covering:

- GameObject & ScriptObject system
- Editor workflow (hierarchy, inspector, scene editor)
- All native components with field references
- Writing & attaching custom scripts (with CoinCollector walkthrough)
- Scene management & JSON serialization
- Play mode workflow & hot-reloading
- Best practices & common pitfalls
- Built-in utilities (easing, screen shake, timers, object pooling, pathfinding, particles, lighting)
- Story games: save games, typed input, the story log, commands, rooms and the World

Also see the **[Development Log](docs/Rimach%20Engine%20Development.md)** for the full technical history. Networking was taken out of the 1.0 engine; the old client-server code is kept on the `networking` branch.

---

## Contributing

Contributions are welcome! Before contributing, please read:
- [Contributing Guidelines](CONTRIBUTING.md)
- [Code of Conduct](CODE_OF_CONDUCT.md)

**Important:** By submitting a Pull Request, you agree to grant RimachOfficial full copyright ownership of your contributed code, or sign a Contributor License Agreement (CLA). See the [Contributing Guidelines](CONTRIBUTING.md) for details.

**Testing requirements:**
```bash
./test.sh   # Build + run the full test suite (26 test classes)
```
The tests create any sample files they need and remove them afterwards, so the full suite passes on a fresh clone.
Engine changes require test coverage in `src/testScripts/`; engine performance changes should add benchmarks to `PerformanceBenchmark.java`.

---

## Star History

<a href="https://star-history.com/#RimachOfficial/Rimach-Game-Engine&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=RimachOfficial/Rimach-Game-Engine&type=Date&theme=dark" />
    <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=RimachOfficial/Rimach-Game-Engine&type=Date" />
  </picture>
</a>

---

## License

This project is **proprietary software** — all rights reserved. See the [LICENSE](LICENSE) file for details.

---

<div align="center">
 <sub>Built with Java & Swing</sub>
</div>
