> **This branch is a frozen showcase.** It holds **Last Light**, a top-down night-survival game that shows what else the engine can do (tilemaps, lights and shadows, enemy AI, particles, sound, day and night). It is a snapshot of the engine as of 2026-12-07 and is not kept up to date. The current engine, focused on text-based, story-driven RPGs, is on [`main`](https://github.com/RimachOfficial/Rimach-Game-Engine/tree/main). The rest of this README describes the engine as it was at that snapshot.

<div align="center">

# Rimach Game Engine

**A lightweight, modular 2D game engine framework written in Java — with a visual editor, hot-reloadable scripts, built-in networking, and a complete runtime loop.**

[![Java Version](https://img.shields.io/badge/Java-17%2B-blue?logo=java)](https://openjdk.org/projects/jdk/17/)
[![License](https://img.shields.io/badge/License-Proprietary-red.svg)](LICENSE)
[![GitHub stars](https://img.shields.io/github/stars/RimachOfficial/Rimach-Game-Engine?style=social)](https://github.com/RimachOfficial/Rimach-Game-Engine)

</div>

---

## What is Rimach Engine?

Rimach Engine is a **custom-built 2D game engine** written entirely in Java. It combines a visual editor interface with a runtime game loop, enabling rapid prototyping and iteration all the way to released games.

<div align="center">

<img width="840" alt="first_playtest_engine" src="https://github.com/user-attachments/assets/dc08736b-9aba-410d-851a-1c50f70c58ec" />

</div>

**Key differentiators:**
 - Visual Editor — Scene hierarchy, drag-and-drop positioning, zoom/pan camera, gizmo controls
 - Hot-Reload Scripts — Edit code in your IDE, press Play, and see changes instantly — no restart needed
 - Reflection-Driven Inspector — Public fields in your scripts automatically become editable properties in the UI
 - Component-Based Architecture — Attach behaviors (scripts), sprites, shapes, labels, buttons, colliders, particles, lights, audio to any GameObject
 - Client-Server Networking — Authoritative UDP server with client-side interpolation, field-level state sync, and remote proxies
 - Full Scene Serialization — Save/load entire scenes (including hierarchy and script state) as readable JSON
 - Layered 2D Rendering — Camera transforms, tilemaps, particles, lighting, and Z-index layers

---

<div align="center">

<img width="380" alt="exploding_particles" src="https://github.com/user-attachments/assets/7e151109-fd1d-48a2-904e-777d4006a079" />&nbsp;&nbsp;&nbsp;&nbsp;<img width="380" alt="moving_particles_test" src="https://github.com/user-attachments/assets/851daf35-6826-447e-ae93-71bf03e1a077" />
<br><br>
<img width="380" alt="exporting_game" src="https://github.com/user-attachments/assets/03e1a749-6bd1-4ed0-a5c0-4553b4f62fd0" />&nbsp;&nbsp;&nbsp;&nbsp;<img width="380" alt="real_time_shadows" src="https://github.com/user-attachments/assets/e3f81a19-948d-4d4c-a704-3fe9d0093f96" />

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
| **Play the demo (Last Light)** | `./run_demo.sh` |
| **Run a dedicated server** | `./run_server.sh scenes/your_scene.json` |
| **Run a networked client** | `./run_client.sh scenes/your_scene.json [server_address]` |

> **Windows users:** Run these commands in Git Bash, which comes with Git for Windows.

### Try the demo

**Last Light** is a single-player night-survival level that ships with the engine. A rescue helicopter is waiting on the far side of a zombie-filled town: answer the radio, find the crashed ground team, open the east gate, light the flare on the helipad and get on board before the horde gets you. Night falls every few minutes, and the zombies come for anyone outside the camp.

 - Play it on its own with `./run_demo.sh`, or open `scenes/DEMO_scene.json` in the editor and press **Play**.
 - Controls: **WASD / arrow keys** move, **Shift** sprints, **Space / left click** shoots, **Esc** opens the pause menu, **R** restarts.
 - It is built only from the engine's components and the scripts in `src/userScripts` (no demo-only code), and shows every engine feature except networking:

| Feature | Where you see it |
|---|---|
| Layered tilemap with solid walls (`TilemapComponent`) | The town: a ground layer and a solid layer of houses, fences and hedges (`assets/tilemap_configs/last_light.json`) |
| Sprites and animation (`SpriteComponent`, `AnimationComponent`) | Survivor and zombies walking, crates that show when they're empty, barricades and the floodlight that change when repaired, burning barrels, the radio, the flare, the helicopter's rotor |
| Player spawner (`PlayerSpawner`) | The player is the spawner's child in the camp |
| Movement and collisions (`CollisionSystem`, `UIColliderComponent`) | Walking and sliding along walls, bullets stopping at walls, the locked east gate |
| Input (`InputManager`) | WASD, Shift, Space, mouse clicks, Esc, R |
| Object pools (`ObjectPool`) | The gun fires bullets from a pool of sleeping bullets (`PlayerController` + `BulletController`); `NightManager` keeps its zombies in a pool off the map too |
| Enemy AI and pathfinding (`EnemyAI`) | Zombies that wander, chase around houses, wake when you get close (dormant ones) and come at gunfire |
| Health, damage and screen shake (`HealthSystem`, `ScreenShake`) | Zombie health bars, getting bitten shakes the screen |
| Inventory and loot (`InventorySystem`, `LootDrop`, `TriggerZone`) | Crates of materials and food, medicine bags that disappear when taken |
| Upgrades (`UpgradePoint`) | Spend materials on barbed-wire barricades, the camp floodlight and the gate lock |
| Day and night (`NightManager`, `DayNightCycle`, `LightSystem`) | Dusk, night waves, dawn; the town goes dark and the lights matter |
| Lights and shadows (`LightComponent`) | The player's light, street lamps (one flickers), burning barrels, the floodlight, the flare; walls and the gate cast shadows |
| Particles (`ParticleEffectComponent`) | Muzzle flash, loot sparkles, fire embers, wreck smoke, flare sparks |
| Sound (`SFXPlayerComponent`, `MusicPlayerComponent`) | Gunshots, loot chimes, the music loop (`assets/audio/demo`) |
| Story and dialogue (`StoryManager`, `UIChatBoxComponent`, `TypewriterEffect`) | Radio messages typed out in the story box |
| Respawning (`RespawnManager`) | Die and you come back at dawn, or revive at the altar with medicine and food |
| Screen-space UI and HUD (`UILabelComponent`, `UIButtonComponent`, `UIShapeComponent`, `SurvivalHUDScript`) | The main menu, the HUD with day, wave, health, bag and objective |
| Pause (`MenuController`) | Esc pauses the game behind the menu; Start, Resume and Quit buttons; the title drops in with an easing bounce |
| Scene loading (`SceneLoader`, `SceneSwitcher`, `ExtractionManager`) | R reloads the level; boarding the helicopter loads `scenes/DEMO_ending_scene.json`, whose Play Again button loads the town again |
| Camera (`CameraFollowComponent`) | Follows the player and stays inside the town |

 - `testScripts/TestDemoGame` plays both scenes through, and `testScripts/TestShowcaseScripts` checks the scripts it is built from.

---

## Architecture Overview

```
src/
├── engine/               # Core runtime logic
│   ├── GameObject.java       # Entity with position, hierarchy, scripts
│   ├── Scene.java            # Scene graph + JSON serialization
│   ├── ScriptObject.java     # Interface for all behaviors
│   ├── ScriptObjectAdapter.java  # Custom classloader for hot-reloads
│   ├── EngineContext.java    # Static service locator (collision, scene, network)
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
│   ├── net/                  # Client/Server managers, PacketBuffer, SyncSerializer
│   └── commands/             # Undo/redo command pattern (10 commands)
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
│   └── FollowParentTransform.java # Child transform inheritance
├── main/                # Editor UI (Swing) + launchers
│   ├── Main.java               # Editor entry point
│   ├── StandalonePlayer.java   # Headless/standalone + networked runtime
│   ├── EditorPanel.java        # Camera, grid, gizmos
│   ├── GamePanel.java          # Game loop thread
│   ├── ObjectPanel.java        # Hierarchy tree
│   ├── PropertiesWindowPanel.java # Reflection inspector
│   ├── ConsolePanel.java       # In-editor logging
│   ├── FileSystemPanel.java    # File browser
│   ├── SettingsManager.java    # Persisted settings
│   ├── TilemapEditorDialog.java / SpriteSheetEditorDialog.java  # Asset tools
│   └── inspector/              # Dynamic field UI + ScriptCompiler
├── userScripts/         # User-authored scripts (hot-reloadable)
└── testScripts/         # Unit tests + performance benchmarks
```

### Design Philosophy

> **Modular editor shell** — The engine's runtime (`engine/`, `components/`) does not depend on the Swing editor (`main/`). The editor plugs into it through small hooks: `EngineLog` for console output, `EngineSettings` for asset folders and volumes, and `EditorHooks` for the selected viewport tab. Both the editor (`main.Main`) and the standalone launcher (`main.StandalonePlayer`) resolve runtime singletons through `EngineContext`, so the same scripts run in the editor, standalone, or networked. Game scripts extend the engine through interfaces (`ScreenSpaceRenderer`, `PlayStopListener`, `ServerReplicated`) and inspector annotations, so the editor and server never refer to a particular game.

For a map of every system, the key files, and the main flows (game loop, save/load, hot-reload, Play mode, network sync), read **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)**.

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

## Networking

<div align="center">
<img width="620" alt="multiplayer" src="https://github.com/user-attachments/assets/784f6687-fda1-4a6c-907c-9766c80b3801" />
</div>

The engine ships with a **client-server networking layer** over raw UDP with a fixed 20 Hz tick:

 - Authoritative server — `ServerNetworkManager` runs physics/AI/scripts, collects networked entities, and broadcasts world snapshots
 - Validated client movement — clients send `CLIENT_INPUT` packets (position + input state); the server limits each move to the maximum player speed and keeps exact sub-pixel positions
 - Field-level state sync — `SyncSerializer` auto-syncs public non-transient fields of primitive/String/Color types
 - Custom sync overrides — scripts override `writeSyncData()` / `readSyncData()` for complex fields
 - Remote proxies — server-authoritative components are kept on clients (skipped for logic) so visuals still work
 - Snapshot interpolation — `NetworkTransform` lerps between buffered snapshots for smooth remote rendering
 - Batched component states — component state packets are batched into a single datagram per tick (O(N) → O(1))
 - Out-of-order rejection — snapshot tick sequences prevent stale overwrites over UDP
 - Event-driven connect — `connect()` blocks until the server's `JOIN_ACK` arrives (resending the request up to 3 times over a 3 s timeout), with no polling
 - Spawn points — the server places each joining player at the scene's `PlayerSpawner` objects in turn and sends the position in the `JOIN_ACK`

**Attach a networked script:**
```java
// 1. Add a NetworkIdentity to the GameObject
// 2. In the scene JSON, list the script for sync:
//    "syncOverrides": { "userScripts.MyComponent": true }
// 3. true (default) → server-authoritative: runs on the server; clients keep
//                     it as a remote proxy that renders but skips its updates
//    false          → client-local: runs only on clients, stripped on the server
```

**Run a networked game:**
```bash
./run_server.sh scenes/your_scene.json                     # host at 127.0.0.1:5455
./run_client.sh scenes/your_scene.json 127.0.0.1:5455      # join as a client
```

---

## Built-In Engine Systems

| System | Description |
|---|---|
| **Networking** | UDP client/server, snapshot interpolation, field-level component sync, remote proxies |
| **CollisionSystem** | AABB collisions with `SpatialGrid` spatial partitioning, `MovementResolver` sliding, `TilemapCollider` |
| **LightSystem** | 2D lighting with point lights and shadow polygons (`LightComponent`) |
| **Particles** | CPU-friendly `ParticleEmitter` / `ParticleSimulator` with configurable shapes, colors, and snapshots. The simulation thread runs only while particles exist and are in view; emitters outside the camera's reach don't emit |
| **PlayerSpawner / Prefab** | A `PlayerSpawner` places the player on Play. If the scene has none, it creates one from its prefab, or else from its child object (right-click the player > **Make Player Spawner**). The server spawns joining players at spawners. Save any object with **Edit > Save as Prefab...** |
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

---

## Full Documentation

See **[Architecture](docs/ARCHITECTURE.md)** for how the systems fit together, and the **[Engine Guide](docs/ENGINE_GUIDE.md)** for comprehensive documentation covering:

- GameObject & ScriptObject system
- Editor workflow (hierarchy, inspector, scene editor)
- All native components with field references
- Writing & attaching custom scripts (with CoinCollector walkthrough)
- Scene management & JSON serialization
- Networking guide (identity, sync overrides, custom serialization)
- Play mode workflow & hot-reloading
- Best practices & common pitfalls
- Built-in utilities (easing, screen shake, timers, object pooling, pathfinding, particles, lighting)

Also see the **[Development Log](docs/Rimach%20Engine%20Development.md)** for the full technical history, and **[FIXES.md](FIXES.md)** / **[Network Analysis Report](NETWORK_ANALYSIS_REPORT.md)** for networking audit details.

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

## License

This project is **proprietary software** — all rights reserved. See the [LICENSE](LICENSE) file for details.

---

<div align="center">
 <sub>Built with using Java & Swing</sub>
</div>
