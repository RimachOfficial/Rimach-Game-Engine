# Rimach Engine Guide

A comprehensive guide to building games with the **Rimach Game Engine** — a custom 2D game engine framework written in Java.

For how the systems connect internally and the main flows, see **[ARCHITECTURE.md](ARCHITECTURE.md)**.

---

## Table of Contents

1. [Engine Overview & Project Structure](#1-engine-overview--project-structure)
2. [The GameObject & ScriptObject System](#2-the-gameobject--scriptobject-system)
3. [Editor Workflow](#3-editor-workflow)
4. [Native UI & Physics Components](#4-native-ui--physics-components)
5. [Writing & Attaching Custom Scripts](#5-writing--attaching-custom-scripts)
6. [Scene Management](#6-scene-management)
7. [Play Mode Workflow](#7-play-mode-workflow)
8. [Best Practices & Common Patterns](#8-best-practices--common-patterns)
9. [Built-in Engine Utilities](#9-built-in-engine-utilities)

---

## 1. Engine Overview & Project Structure

The engine follows a **modular editor shell** philosophy — core mathematical and logical systems are strictly separated from the visual Swing-based user interface.

### Package Layout

```
src/
├── engine/              # Core logic, data, and infrastructure
│   ├── GameObject.java      # Entity with hierarchy, position, scripts
│   ├── Scene.java           # Scene graph management & serialization
│   ├── ScriptObject.java    # Interface contract for all behaviors
│   ├── ScriptObjectAdapter.java  # Gson serializer with custom classloader
│   ├── EngineContext.java   # Static service locator (collision, scene, network, delta time)
│   ├── GameLoop.java        # Reusable fixed 60 Hz timestep loop + tick profiling
│   ├── GameLoopRunner.java  # GameLoop lifecycle wiring
│   ├── InputManager.java    # Keyboard/mouse polling singleton
│   ├── MathUtils.java       # Lerp, clamp, distance, random utilities
│   ├── BoundingBox.java     # AABB collision geometry
│   ├── EasingFunctions.java # 25+ easing curves (quad, bounce, elastic, etc.)
│   ├── ScreenShake.java     # Camera shake with decaying offset
│   ├── TimerManager.java    # Timer/coroutine system (delay, repeat, cancel)
│   ├── ObjectPool.java      # Generic object pool with pre-allocation
│   ├── Pathfinding.java     # Grid-based A* pathfinding
│   ├── FlowField.java       # Flow-field pathfinding (in pathfinding/)
│   ├── AStarSolver.java     # High-performance A* solver (in pathfinding/)
│   ├── CollisionSystem.java # Central AABB collision + spatial partitioning
│   ├── LightSystem.java     # 2D lighting & shadow polygons
│   ├── AudioManager.java    # Music/SFX playback + volume controls
│   ├── Camera.java          # View transform, zoom, camera follow
│   ├── ParticleEmitter.java # High-performance particle bursts
│   ├── SpriteBatcher.java   # Per-thread sprite batching for drawQuad
│   ├── TextureManager.java  # Texture loading/caching
│   ├── SceneRenderer.java   # Layered render pipeline
│   ├── SceneUpdater.java    # Ordered update pipeline
│   ├── SceneListener.java   # Observer interface for hierarchy changes
│   ├── ParallelRenderer.java   # Multi-threaded scene drawing (up to 4 threads)
│   ├── ParallelDispatcher.java # Multi-threaded update phases (opt-in)
│   ├── EngineLog.java       # Log lines (editor console or standard output)
│   ├── EngineSettings.java  # Volumes and asset folders
│   ├── EditorHooks.java     # Lets runtime code ask about the editor
│   ├── math/                # BoundingBox, ColorUtils, GeometryUtils
│   ├── collision/           # SpatialGrid, MovementResolver, TilemapCollider, ColliderEntry
│   ├── pathfinding/         # AStarSolver, FlowField, Dir
│   ├── particles/           # ParticleSimulator, ParticleRenderer, ParticleSnapshot, shapes
│   ├── scene/               # SceneSerializer, CrossReferenceResolver, NameResolver, HierarchyUtils, SceneQuery
│   ├── net/                 # Client/Server managers, PacketBuffer, SyncSerializer, NetworkIdentity
│   └── commands/            # Undo/Redo command pattern (9 commands)
│       ├── Command.java
│       ├── CommandManager.java
│       ├── MoveObjectCommand.java
│       ├── RenameObjectCommand.java
│       ├── AddObjectCommand.java
│       ├── DeleteObjectCommand.java
│       ├── DuplicateObjectCommand.java
│       ├── ChangeLayerCommand.java
│       ├── ChangePropertyCommand.java
│       ├── CutCommand.java
│       └── PasteCommand.java
├── components/          # Native built-in components (ScriptObject implementations)
│   ├── UIShapeComponent.java      # Rectangle/oval rendering
│   ├── UIButtonComponent.java     # Interactive button with hover/press states
│   ├── UIChatBoxComponent.java    # Scrollable chat box with typewriter
│   ├── UILabelComponent.java      # Text with typewriter effect
│   ├── UIColliderComponent.java   # AABB collider with debug viz
│   ├── SpriteComponent.java       # Textured sprite rendering
│   ├── AnimationComponent.java    # Frame-based sprite animation
│   ├── TilemapComponent.java      # Layered tilemap rendering
│   ├── LightComponent.java        # Point light source
│   ├── ParticleEffectComponent.java  # Configurable particle effects
│   ├── CameraFollowComponent.java # Smooth camera tracking
│   ├── MusicPlayerComponent.java  # Looping background music
│   ├── SFXPlayerComponent.java    # One-shot sound effects
│   └── FollowParentTransform.java # Child transform inheritance
├── main/                # Editor panels, Swing UI & launchers
│   ├── Main.java               # Editor entry point
│   ├── StandalonePlayer.java   # Headless/standalone + networked runtime
│   ├── GamePanel.java          # In-editor game loop
│   ├── EditorPanel.java        # Camera, grid, gizmos
│   ├── ObjectPanel.java        # Hierarchy tree
│   ├── PropertiesWindowPanel.java  # Reflection inspector (incl. network sync UI)
│   ├── ConsolePanel.java       # In-editor logging
│   ├── FileSystemPanel.java    # File browser
│   ├── SettingsManager.java    # Persisted settings
│   ├── TilemapEditorDialog.java    # Tilemap editing tool
│   ├── SpriteSheetEditorDialog.java # Sprite-sheet slicing tool
│   ├── ExportDialog.java       # Game export wizard
│   ├── TextDisplay.java
│   ├── SimpleActionListener.java
│   └── inspector/              # DynamicFieldPanel, ScriptCompiler, ColorInspectorUI
└── userScripts/         # User-authored runtime scripts
    ├── SampleScript.java         // Basic template & collision-aware movement
    ├── CoinCollector.java        // Coin collection demo (movement, collision, score)
    ├── PlayerController.java     // Full player controller (sprint, health integration)
    ├── EnemyAI.java              // Patrol + chase AI with A* pathfinding
    ├── HealthSystem.java         // Reusable health & damage via SendMessage (networked)
    ├── BulletController.java     // ObjectPool projectile with lifetime + collision
    ├── MenuController.java       // Pause/main menu with UIButtonComponent
    ├── SceneSwitcher.java        // Level transitions (collision-triggered scene loading)
    └── DayNightCycle.java        // Networked day/night cycle (GLOBAL_STATE sync)
```

### Entry Point

The application starts at `main.Main.main()`:

```java
public static void main(String[] args) {
    SettingsManager.loadSettings();
    SettingsManager.applySettings(...);
    SwingUtilities.invokeLater(() -> {
        initializeWindow();
        initializePanels();
        setupMenuBar();
        finalizeWindow();
    });
}
```

It loads persisted settings, then builds the editor window with four main panels arranged around a central tabbed viewport:
 - Left — `ObjectPanel` (hierarchy tree)
 - Center — Tabbed viewport (`EditorPanel`, `GamePanel`, `ConsolePanel`)
 - Right — `PropertiesWindowPanel` (inspector)
 - Bottom — `FileSystemPanel` (file browser)

### Static Access Points

Key static references are available for quick access from any script:

| Field | Type | Purpose |
|---|---|---|
| `Main.activeScene` | `Scene` | The currently loaded/active scene |
| `Main.objpl` | `ObjectPanel` | The hierarchy tree panel |
| `Main.pwp` | `PropertiesWindowPanel` | The inspector panel |
| `Main.editorPanel` | `EditorPanel` | The scene editor canvas |
| `InputManager.getCurrent()` | `InputManager` | Active input polling instance |
| `ConsolePanel` | (static API) | `writeLine()`, `write()`, `clear()` |

---

## 2. The GameObject & ScriptObject System

### GameObject

A `GameObject` is the fundamental entity in the engine. It represents a single object in the scene with:

 - Position — integer X/Y coordinates (world space)
 - Name — unique identifier (duplicate names are automatically indexed)
 - Render Layer — Z-index for draw order
 - Parent-Child Hierarchy — tree structure with parent pointer and children list
 - Scripts — list of attached `ScriptObject` behaviors

```java
// Creating a GameObject
GameObject player = new GameObject(100, 200, "Player");

// Adding it to the active scene
Main.activeScene.Add_GameObjects(player);

// Or as a child of another object
GameObject parent = Main.activeScene.findGameObject("ParentObject");
Main.activeScene.Add_GameObjects(player, parent);
```

### ScriptObject Lifecycle

`ScriptObject` is the interface all behaviors must implement. It defines five execution phases that run in a fixed order each frame:

```
EarlyUpdate → FixedUpdate → Update → LateUpdate → Render (sorted)
```

| Phase | Default Priority | Purpose |
|---|---|---|
| `EarlyUpdate` | 0 | Input polling, camera setup, register colliders |
| `FixedUpdate` | 0 | Physics & collision (movement via `moveAndCollide()`, overlap queries) |
| `Update` | 0 | Main gameplay logic (reactions to physics state) |
| `LateUpdate` | 0 | Camera follow, UI updates, post-movement logic |
| `Render` | 0 | Custom drawing via `Graphics2D` |

```java
public class MyScript implements ScriptObject {

    @Override
    public void EarlyUpdate(GameObject parent) {
        // Runs first each frame
    }

    @Override
    public void Update(GameObject parent) {
        // Main gameplay logic
        int x = parent.getGameObject_XPos();
        parent.setGameObject_XPos(x + 1);
    }

    @Override
    public void LateUpdate(GameObject parent) {
        // Camera follow, UI
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // Physics
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        g2.setColor(Color.GREEN);
        g2.drawString("Hello", parent.getGameObject_XPos(), parent.getGameObject_YPos());
    }
}
```

### Execution & Render Order

Override `getExecutionOrder()` and `getRenderOrder()` to control when scripts run:

```java
@Override
public int getExecutionOrder() { return -10; }  // Runs before most scripts

@Override
public int getRenderOrder() { return 5; }        // Renders after most scripts
```

Lower values execute/render first. Negative values are earlier, positive are later. Scripts with equal order maintain insertion order (stable sort).

### Component Lookup API

These methods are available on every `GameObject`:

| Method | Returns | Description |
|---|---|---|
| `GetComponent(Class<T>)` | `T` or `null` | Find a single component by type |
| `GetComponents(Class<T>)` | `ArrayList<T>` | Find all components of a type |
| `getGameObjectScripts()` | `ArrayList<ScriptObject>` | All scripts attached |

```java
// Get a single collider
UIColliderComponent col = parent.GetComponent(UIColliderComponent.class);

// Get all scripts of any type
ArrayList<ScriptObject> all = parent.GetComponents(ScriptObject.class);

// Get all renderable shapes
ArrayList<UIShapeComponent> shapes = parent.GetComponents(UIShapeComponent.class);
```

### Static Find Helpers

These static methods on `GameObject` mirror Unity's API:

```java
// Find any object in the scene by name
GameObject coin = GameObject.Find("Coin 1");

// Find an object and get a component on it in one call
UILabelComponent label = GameObject.FindComponent("Score Display", UILabelComponent.class);

// Runtime reflection variant (class name from string)
ScriptObject comp = GameObject.findComponent("Player", "userScripts.MyScript");
```

### SendMessage

Broadcast a method call to all scripts on a GameObject:

```java
parent.SendMessage("OnCollect", score, "gold");
// Calls OnCollect(int, String) on every attached script (silent if missing)
```

### Script Attachment

Scripts are attached via `Add_Script()`. Native components (in the `components` package) enforce uniqueness — only one instance per component type per GameObject:

```java
player.Add_Script(new UILabelComponent());     // OK
player.Add_Script(new UILabelComponent());     // Blocked — already attached
player.Add_Script(new UIShapeComponent());     // OK — different type
```

User scripts (`userScripts.*`) can be attached multiple times to the same object.

---

## 3. Editor Workflow

### The Viewport Tabs

The central area has three tabs:

1. **Scene Editor** — `EditorPanel` with camera, grid, and gizmo controls
2. **Game Preview** — `GamePanel` with the runtime game loop
3. **Console** — `ConsolePanel` with compiler output and debug logs

### ObjectPanel (Left Panel)

The hierarchy tree displays all GameObjects in a parent-child tree structure.

**Actions:**
 - Left-click — select an object (shows in inspector)
 - Right-click — context menu with:
  - Create New GameObject (prompts for name)
  - Duplicate (Ctrl+D)
  - Copy (Ctrl+C) / Cut (Ctrl+X)
  - Paste as Child (Ctrl+V) / Paste as Sibling (Ctrl+Shift+V)
  - Delete Selected Object (Delete key or right-click)
  - Clear Selection
 - Double-click scene file in the bottom FileSystemPanel loads it

### PropertiesWindowPanel (Right Panel — Inspector)

The reflection-driven inspector shows:

1. **Base Properties** — Name, Position X/Y, Render Layer (Z-index)
2. **Attached Scripts List** — all scripts on the selected object
3. **Component Properties** — dynamic fields for the selected script

**Editing Fields:**
- Change any public field — values commit on Enter or focus loss
- Hex color fields use `#RRGGBB` format (e.g., `#FF0000` for red)
- Layer field controls Z-index (higher = rendered in front)
- Double-click a script name in the list to open it in your system's default IDE

**Adding Components:**
 - Add Component — attach native engine components (UIShape, UILabel, UIButton, UIChatBox, UICollider, Sprite, Animation, Tilemap, Light, ParticleEffect, CameraFollow, MusicPlayer, SFXPlayer, FollowParentTransform)
 - Add User Script — create a new script from template or pick an existing `.java` file
 - Remove — detach the selected script

> **Network Sync:** For any script on a GameObject with a `NetworkIdentity`, the inspector shows checkboxes to enable/disable `syncOverrides` — i.e., whether that script's public fields are serialized and broadcast by the server (`server-authoritative`) or only exist locally (`client-local`).

### EditorPanel (Center — Scene Editor)

The visual workspace with:

 - Infinite Background Grid — 40px spacing for alignment
 - Camera Controls:
  - Middle-mouse drag to pan
  - Scroll wheel to zoom (0.2×–5.0× range)
 - Selection Gizmos (when an object is selected):
  - **Green arrow** — drag Y axis (vertical movement)
  - **Red arrow** — drag X axis (horizontal movement)
  - **White box** — free 2D movement
- Objects render as blue squares with their name above them
- All attached script `Render()` calls are drawn in layer order

### ConsolePanel

Captures compiler output and runtime messages. Use the static API from any code:

```java
ConsolePanel.writeLine("Player scored!");    // Append with newline
ConsolePanel.write("Loading...");            // Append without newline
ConsolePanel.clear();                        // Clear all text
```

The console auto-clears each time Play Mode is entered.

Engine and component code logs through `EngineLog.info("...")` instead. In the editor those lines appear in the console; in a standalone game or on a server they go to standard output. Use `EngineLog` in scripts that should also log outside the editor.

---

## 4. Native UI & Physics Components

### UIShapeComponent

Renders a colored shape at the GameObject's position.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `width` | `int` | 50 | Shape width |
| `height` | `int` | 50 | Shape height |
| `offsetX` | `int` | 0 | Horizontal offset |
| `offsetY` | `int` | 0 | Vertical offset |
| `hexColor` | `String` | `#FF0000` | Fill color (hex) |
| `isOval` | `boolean` | false | `true`=oval, `false`=rectangle |

### UILabelComponent

Displays text with a typewriter animation effect in Play Mode.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `targetText` | `String` | `"Hello Engine!"` | The full text to display |
| `fontSize` | `int` | 16 | Font size |
| `offsetX` | `int` | 0 | Horizontal offset |
| `offsetY` | `int` | 0 | Vertical offset |
| `fontName` | `String` | `"Monospaced"` | Font family name |
| `hexColor` | `String` | `#FFFF00` | Text color (hex) |

**Runtime field:** `text` (transient) — holds the current animated text.

### UIButtonComponent

Interactive button with hover/press states and click callbacks.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `text` | `String` | `"Click Me"` | Button label |
| `width` | `int` | 120 | Button width |
| `height` | `int` | 40 | Button height |
| `offsetX` | `int` | 0 | Horizontal offset |
| `offsetY` | `int` | 0 | Vertical offset |
| `bgHexColor` | `String` | `#444444` | Background color (hex) |
| `textHexColor` | `String` | `#FFFFFF` | Text color (hex) |
| `fontSize` | `int` | 14 | Font size |

**Runtime fields:** `isHovered` (transient), `isPressed` (transient).

The `onClick()` method is called when the button is pressed. Override it or extend the component for custom behavior.

### UIChatBoxComponent

Scrollable text box with word wrapping and typewriter effect.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `fullText` | `String` | `"Welcome..."` | The full chat message |
| `width` | `int` | 250 | Box width |
| `height` | `int` | 100 | Box height |
| `offsetX` | `int` | 0 | Horizontal offset |
| `offsetY` | `int` | 0 | Vertical offset |
| `padding` | `int` | 15 | Internal padding |
| `bgHexColor` | `String` | `#000080` | Background color (hex) |
| `textHexColor` | `String` | `#FFFFFF` | Text color (hex) |
| `fontSize` | `int` | 14 | Font size |

**Runtime field:** `currentText` (transient) — animated text buffer.

### UIColliderComponent

Defines a rectangular collision boundary for AABB overlap detection.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `width` | `int` | 50 | Collider width |
| `height` | `int` | 50 | Collider height |
| `offsetX` | `int` | 0 | Horizontal offset |
| `offsetY` | `int` | 0 | Vertical offset |
| `showDebug` | `boolean` | true | Draw debug outline in Play Mode |

**Public API:**

```java
// Get the world-space bounding box
BoundingBox box = collider.getBoundingBox(parent);

// Check overlap with another object's collider
boolean hit = collider.isOverlapping(parent, otherObject);

// Check if a point is inside the collider
boolean inside = collider.containsPoint(parent, mouseX, mouseY);
```

### SpriteComponent

Renders a textured sprite at the GameObject's position.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `texturePath` | `String` | `""` | Path to the texture file (relative to `assets/textures/`) |
| `width` | `int` | 50 | Render width |
| `height` | `int` | 50 | Render height |
| `offsetX` | `int` | 0 | Horizontal offset |
| `offsetY` | `int` | 0 | Vertical offset |
| `opacity` | `float` | 1.0 | Alpha (0.0–1.0) |

Rendering routes through `ScriptObject.drawQuad(...)`. During a frame, the renderer opens a sprite batch around each script's `Render`, so the quad is queued in that thread's `SpriteBatcher` and drawn, in the order it was queued, when the script's `Render` returns. Outside a batch, `drawQuad` draws the image directly.

### AnimationComponent

Frame-based sprite animation from a texture atlas / sprite sheet.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `texturePath` | `String` | `""` | Sprite sheet texture path |
| `frameWidth` / `frameHeight` | `int` | 32 | Single frame size in pixels |
| `frameCount` | `int` | 1 | Number of frames in the strip |
| `fps` | `float` | 10 | Playback speed |
| `loop` | `boolean` | true | Loop the animation |

Supports named `AnimationClip` definitions and inspector-driven clip management via `AnimationComponentInspector`.

### TilemapComponent

Renders a layered tilemap (`TilemapLayeredData`) at the GameObject's position.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `tilemapData` | `TilemapLayeredData` | — | The layered tilemap to render |
| `tileSize` | `int` | 32 | Pixel size of a single tile |
| `opacity` | `float` | 1.0 | Alpha (0.0–1.0) |

Tilemaps are created and edited in the `TilemapEditorDialog` and saved as `_scene.json`-referenced tilemap data.

### LightComponent

A point light source consumed by the engine's `LightSystem`.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `radius` | `float` | 100 | Light radius in world units |
| `intensity` | `float` | 1.0 | Brightness multiplier |
| `colorHex` | `String` | `#FFFFFF` | Light color (hex) |
| `shadowCasting` | `boolean` | true | Casts shadows onto geometry |

### ParticleEffectComponent

Configurable particle effects driven by `ParticleEmitter` / `ParticleSimulator`.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `config` | `ParticleConfig` | — | Shape, color, size, velocity, lifetime, emission rate |
| `playing` | `boolean` | true | Auto-start on scene load |
| `loop` | `boolean` | true | Loop emission |
| `maxParticles` | `int` | 200 | Particle cap |

The particle thread only runs while particles are waiting to spawn or live particles are inside the camera view; otherwise it sleeps and uses no CPU. With `emitOnUpdate`, an emitter whose particles couldn't reach the view (its speed × lifetime, plus gravity, around the camera) doesn't emit.

### PlayerSpawner

Marks where the player starts. Add it to an empty object and place that object in the scene. The spawner needs a **player definition**, which can come from either of two places:

- **A prefab.** Set `playerPrefab`, using the **Browse...** button next to it in the inspector.
- **Its child object.** Leave `playerPrefab` blank and make the player object the spawner's first child. It is an ordinary object that you edit in the inspector, and it is saved inside the scene file, so no prefab file is needed. To set this up in one step, right-click the player in the hierarchy and choose **Make Player Spawner** (Ctrl+Z undoes it).

When both are set, the prefab wins. A prefab that can't be loaded falls back to the child.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `playerPrefab` | `String` | `""` | Prefab to create the player from. A file name means a file in `assets/prefabs/`; otherwise it is a full path. Blank uses the spawner's first child |
| `movePlacedPlayer` | `boolean` | true | Move a player that is already placed in the scene to this spawner |

- **Play (local).** When play starts, the spawner's child is taken out of the scene, so it is never updated or drawn. If the scene has no player, a copy of the definition becomes the player at the spawner. The copy keeps the definition's name, so scripts that look for `"Player"` find it. A placed player is moved to the first spawner instead. Without any spawner, the scene plays as placed.
- **Multiplayer.** The server builds joining players from the same definition and gives them the spawners' positions in turn, sending each client its spawn point. A client with no placed player spawns its own copy there. Without spawners, players start where the scene's player was placed, or at `GameConfig.DEFAULT_SPAWN_X`/`Y`. For multiplayer, the player should have a `NetworkIdentity` with `isLocalPlayer` on (one is added if it's missing).
- **Saving a prefab.** Select any object and choose **Edit > Save as Prefab...** (also in the hierarchy's right-click menu). A save dialog opens in `assets/prefabs/`, lists only `*.prefab.json` files, and suggests the object's name. Typing `Hero` or `Hero.json` saves `Hero.prefab.json`. Export copies `assets/prefabs/` into the game.
- The spawner draws a small green marker in the Scene Editor only, labelled "Spawn (no player)" when it has neither a prefab nor a child.

### CameraFollowComponent

Smoothly tracks a target GameObject for the active camera.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `target` | `GameObject` | — | The object to follow |
| `smoothness` | `float` | 5.0 | Lerp smoothing factor |
| `offsetX` / `offsetY` | `float` | 0 | Camera offset relative to target |

### MusicPlayerComponent / SFXPlayerComponent

Audio components wrapping the engine's `AudioManager`.

| Component | Purpose | Key Fields |
|---|---|---|
| `MusicPlayerComponent` | Looping background music | `audioPath`, `volume`, `fadeInSeconds` |
| `SFXPlayerComponent` | One-shot sound effects | `audioPath`, `volume`, `spatial` |

### FollowParentTransform

Forces a child GameObject to inherit its parent's position/transform each frame (used for rigid attachment of visual children).

### BoundingBox (Geometry Class)

Pure value object for AABB calculations:

```java
BoundingBox box = new BoundingBox(10, 20, 50, 30);
box.overlaps(otherBox);          // Intersection test
box.containsPoint(25, 35);       // Point containment
box.movedBy(5, -10);             // Creates shifted copy (immutable)
box.getRight();                  // x + width
box.getBottom();                 // y + height
```

---

## 5. Writing & Attaching Custom Scripts

### Creating a New Script

1. Right-click in the ObjectPanel → **Create New GameObject**
2. Select the new object → In the Inspector, click **Add User Script**
3. Choose **"Create New Script"** and enter a class name
4. The engine generates a boilerplate `.java` file in `src/userScripts/`
5. Double-click the script name in the inspector list to open it in your IDE

### Boilerplate Template

Every new script starts with this structure:

```java
package userScripts;

import engine.GameObject;
import engine.ScriptObject;
import java.awt.Graphics2D;

public class MyScript implements ScriptObject {

    // Public fields appear in the inspector automatically!
    public float speed = 5.0f;

    @Override
    public int getExecutionOrder() { return 0; }
    @Override
    public int getRenderOrder() { return 0; }

    @Override
    public void EarlyUpdate(GameObject parent) { }
    @Override
    public void Update(GameObject parent) { }
    @Override
    public void LateUpdate(GameObject parent) { }
    @Override
    public void FixedUpdate(GameObject parent) { }
    @Override
    public void Render(Graphics2D g2, GameObject parent) { }
}
```

### Inspector Fields

Any `public` non-transient, non-static, non-final field automatically appears in the Inspector. Supported types:

- `int` / `Integer`
- `float` / `Float`
- `double` / `Double`
- `boolean` / `Boolean`
- `String`
- `GameObject` (dropdown of all objects in scene)
- `ScriptObject` subtypes (dropdown of all matching components in scene)

Mark fields as `transient` to exclude them from both serialization and the inspector:

```java
public transient boolean isJumping = false;  // Runtime only — hidden from inspector
```

Two annotations from the `engine` package change how a field is edited:

```java
@InspectorOptions({"TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT"})
public String anchor = "TOP_LEFT";      // Dropdown of these values

@InspectorRange(min = 0f, max = 3f, step = 0.01f)
public float hudScale = 1f;             // Slider from 0 to 3
```

### Optional Script Interfaces

A script can implement these `engine` interfaces to hook into the engine without the editor or server knowing about it:

| Interface | What it does |
|---|---|
| `ScreenSpaceRenderer` | `renderScreenSpace(scene, g2, viewX, viewY, viewW, viewH)` draws in screen space after the scene and lighting, for a HUD. It runs for scripts on active objects, in the editor and standalone. |
| `PlayStopListener` | `onPlayStopped()` runs when Stop is pressed in the editor, so a script can clear static state. |
| `engine.net.ServerReplicated` | Marker. The server copies scripts with it from the scene's player template onto each player that joins. |

A script can also override `debugState()` to return a short text, such as `"Health[current=80/100]"`, that the server prints for entities with debug logging on.

### Real-World Reference: CoinCollector

The `CoinCollector` demo script (`src/userScripts/CoinCollector.java`) demonstrates the full scripting API. Here's how it works:

```java
public class CoinCollector implements ScriptObject {

    // Inspector-visible fields
    public int speed = 5;
    public int score = 0;
    public String collectedMessage = "Coin Collected!";
    public UILabelComponent scoreLabel;   // Reference to another object's label

    @Override
    public void Update(GameObject parent) {
        // 1. Get self-components
        UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);

        // 2. Movement with collision checking (X then Y)
        InputManager input = InputManager.getCurrent();
        int dx = 0, dy = 0;
        if (input.isKeyDown(KeyEvent.VK_LEFT) || input.isKeyDown(KeyEvent.VK_A)) dx = -speed;
        if (input.isKeyDown(KeyEvent.VK_RIGHT) || input.isKeyDown(KeyEvent.VK_D)) dx = speed;
        if (input.isKeyDown(KeyEvent.VK_UP) || input.isKeyDown(KeyEvent.VK_W)) dy = -speed;
        if (input.isKeyDown(KeyEvent.VK_DOWN) || input.isKeyDown(KeyEvent.VK_S)) dy = speed;

        // Try X movement, revert if blocked
        int origX = parent.getGameObject_XPos();
        int origY = parent.getGameObject_YPos();
        parent.setGameObject_XPos(origX + dx);
        for (GameObject other : Main.activeScene.GetGameObjects()) {
            if (other == parent) continue;
            if (collider.isOverlapping(parent, other)) {
                if (other.Get_GameObjectName().startsWith("Coin ")) {
                    collectCoin(other);   // Collect on overlap
                }
                parent.setGameObject_XPos(origX); // Block X
            }
        }
        // Same for Y movement...
    }

    private void collectCoin(GameObject coin) {
        coin.setGameObject_XPos(MathUtils.randomRangeInt(100, 600));
        coin.setGameObject_YPos(MathUtils.randomRangeInt(80, 450));
        score++;
        if (scoreLabel != null) scoreLabel.targetText = "Score: " + score;
        ConsolePanel.writeLine(collectedMessage + " → Score is now " + score);
    }

    @Override
    public int getExecutionOrder() { return -10; }   // Runs early
    @Override
    public int getRenderOrder() { return 5; }         // Renders on top
}
```

### Key Patterns from CoinCollector

1. **Component retrieval** — `parent.GetComponent(UIColliderComponent.class)`
2. **Scene object lookup** — `GameObject.Find("Coin 1")`
3. **Cross-object component access** — `GameObject.FindComponent("Score Display", UILabelComponent.class)`
4. **Collision detection** — `collider.isOverlapping(parent, other)`
5. **Console logging** — `ConsolePanel.writeLine("message")`
6. **Random utilities** — `MathUtils.randomRangeInt(min, max)`
7. **Input polling** — `InputManager.getCurrent().isKeyDown(KeyEvent.VK_LEFT)`
8. **Public field references** — `public UILabelComponent scoreLabel;` — set in the inspector

### Attaching an Existing Script

When you click **Add User Script** → **"Add Existing Script"**, the engine:
1. Compiles the selected `.java` file via `javax.tools.JavaCompiler`
2. Loads the resulting `.class` using a dedicated `URLClassLoader`
3. Instantiates the script and attaches it to the selected GameObject
4. Refreshes the Inspector to show any public fields

---

## 6. Scene Management

### Scene Structure

A `Scene` contains:
- A list of root `GameObjects` (each with children forming a hierarchy)
- A `name` (derived from the filename)
- A `filePath` (where it was saved/loaded)
- A `dirty` flag (unsaved changes)
- Registered `SceneListener` instances (for UI sync)

### Saving a Scene

```java
// Via menu: File → Save Scene (Ctrl+S) or Save Scene As...
Main.activeScene.saveScene("scenes/my_scene.json");

// The engine automatically:
// 1. Appends "_scene.json" if missing
// 2. Resolves the scene name from the filename
// 3. Serializes all GameObjects, scripts, and hierarchy to JSON
// 4. Clears the dirty flag
```

### Loading a Scene

```java
// Via menu: File → Open Scene (Ctrl+O)
// Or double-click a _scene.json file in the FileSystemPanel
Scene loadedScene = Scene.loadScene("scenes/my_scene.json");
Main.activeScene = loadedScene;

// The loading process:
// 1. Deserializes the JSON back into Scene + GameObject instances
// 2. Calls restoreParents() to re-link parent-child pointers
// 3. Calls resolveScriptCrossReferences() to fix detached script references
// 4. Clears undo/redo history
// 5. Refreshes the hierarchy tree and inspector
// 6. Marks the editor panel for re-sort
```

### JSON Serialization with ScriptObjectAdapter

The engine uses Gson with a custom `ScriptObjectAdapter` that:

1. **Serializes** each script with its class name so it can be reconstructed:
   ```json
   {
     "className": "components.UIShapeComponent",
     "data": {
       "width": 50,
       "height": 50,
       "hexColor": "#FF0000",
       "isOval": false
     }
   }
   ```

2. **Deserializes** using a custom `ScriptClassLoader` that:
   - Bypasses the JVM's application class loader for script packages (`userScripts.*`)
   - Reads fresh `.class` files from disk every time
   - Enables hot-reloading of user scripts without restarting the engine

3. **Transient fields** are excluded from JSON. Use this for runtime-only data:
   ```java
   public transient String currentText = "";
   public transient boolean isPressed = false;
   ```

### Dirty Flag & Unsaved Changes

```java
Main.activeScene.isDirty();       // Check for unsaved changes
Main.activeScene.markDirty();     // Mark as modified
Main.activeScene.clearDirty();    // Clear after save
```

The engine checks for unsaved changes when:
- Closing the application
- Entering Play Mode
- Opening a new scene

### Scene Listener

Register a listener to react to changes. `onHierarchyChanged` fires when objects are added, removed or moved in the tree; `onSceneChanged` (optional) fires on `markDirty()` and when the selection changes. The editor uses `EditorSceneListener`, which refreshes the hierarchy and repaints the scene view. The scene view has no repaint timer, so it only redraws on these events, on input, and on game frames during play.

```java
Main.activeScene.addListener(new SceneListener() {
    @Override
    public void onHierarchyChanged() {
        objpl.RefreshList();           // Update tree
        editorPanel.markDirty();       // Rebuild flat list and repaint
    }

    @Override
    public void onSceneChanged() {
        editorPanel.repaint();         // A property or the selection changed
    }
});
```

---

## 7. Play Mode Workflow

### Entering Play Mode

Press the **▶ Play** button in the toolbar:

1. **Check for unsaved changes** — prompts to save if dirty
2. **Create backup** — `PlaySnapshot` writes a copy of the scene to `play_backup_scene.json` (the scene's own file is not touched, so edits you chose not to save stay unsaved)
3. **Compile all scripts** — runs `javac` on every `.java` file in `src/userScripts/` and `src/playerScripts/`
4. **Reload the scene** — deserializes the backup, injecting freshly compiled classes
5. **Discard old classloaders** — prevents Metaspace leaks (both `URLClassLoader` and `ScriptObjectAdapter.ScriptClassLoader` are refreshed)
6. **Switch to Game Preview tab** — viewport shows the runtime rendering
7. **Place the player** — a `PlayerSpawner` creates or moves the player (see PlayerSpawner)
8. **Start the game loop** — a dedicated thread runs at ~60 FPS

### Saving and Stopping

- **Ctrl+S while playing** does not save: the scene in the editor is the running game, so a message asks you to press Stop first. Changes made while playing are not kept.
- **⏹ Stop** gives back the scene as it was when Play was pressed, with unsaved edits still marked unsaved, even if the game switched to other scenes.

### The Game Loop

The game loop runs on a separate thread (not the EDT) using `System.nanoTime()` delta timing:

```
while (running) {                        // GameLoop.runLoop
    delta += (now - lastTime) / NS_PER_TICK;
    while (delta >= 1) {                 // catch up on owed 1/60 s ticks
        GameLoopRunner.tick(dt, ...);    // SceneUpdater + timers + shake + SFX
        delta--;
    }
    repaint();                           // GamePanel draws on the Swing EDT
    pacer.awaitNextFrame(lastTime, NS_PER_TICK);  // sleep until the next frame
}
```

**Frame pacing** is a project setting: **File → Preferences → Frame Pacing**. It is saved as `framePacing` in `settings.properties`, and export copies that file, so the exported game uses the same choice.

| Choice | What it does |
|---|---|
| `parkNanos (tick rate)` (default) | Parks the loop thread with `LockSupport.parkNanos` until the next 60 Hz tick. Early wake-ups park again; it never spins. |
| `VSync (display rate)` | Calls `Toolkit.sync()` and parks until the next display refresh, so frames match the screen's refresh rate (60 Hz if it can't be read). Game ticks stay at 60 Hz. Java2D can't wait for the display's vertical blank directly, so this follows the refresh rate rather than the exact blank. |

The setting takes effect the next time Play starts.

During each tick, the engine:
1. Clears the collision system and finds the scene's `TilemapComponent`
2. Runs `EarlyUpdate` on every object in the hierarchy (colliders register here)
3. Runs `FixedUpdate → Update → LateUpdate` in one combined recursive pass
3. During `Repaint`, scripts are sorted by render layer (Z-index) then by `getRenderOrder()`, and `Render()` is called on each

### Pausing & Stopping

 - ⏸ Pause — freezes the game: no updates run, timers and particles hold, and the last frame stays on screen. The button changes to **▶ Resume** and the toolbar turns yellow. Resume continues exactly where the game stopped, with all script state intact. Stop works while paused.
 - ⏹ Stop — stops the game loop and **reloads the original scene** from disk, discarding any runtime changes

### Hot-Reloading

The engine supports hot-reloading of script changes made during development:

1. Edit a script file in an external IDE
2. Save the file
3. Click **Play** — the engine recompiles all scripts and loads fresh classes
4. The new behavior takes effect immediately

The `ScriptObjectAdapter.ScriptClassLoader` forces the JVM to read `.class` files from disk on every deserialization, ensuring stale cached classes are never used.

### Compilation Output

All compiler messages appear in the **Console** tab:

```
Compiling all scripts...
OK: CoinCollector.java
OK: SampleScript.java
Compilation finished.
```

On failure, error details are displayed:

```
FAILED: BrokenScript.java
src/userScripts/BrokenScript.java:12: error: ';' expected
    public int speed = 5
                          ^
1 error
```

---

## 8. Best Practices & Common Patterns

### Command Pattern (Undo/Redo)

All editor operations that modify scene state should use the Command pattern for undo/redo support:

```java
// Each command stores enough state to reverse itself
CommandManager.getInstance().executeCommand(
    new MoveObjectCommand(obj, oldX, oldY, newX, newY));
CommandManager.getInstance().executeCommand(
    new RenameObjectCommand(obj, "OldName", "NewName"));
CommandManager.getInstance().executeCommand(
    new ChangeLayerCommand(obj, oldLayer, newLayer));

// Undo/Redo
CommandManager.getInstance().undo();   // Ctrl+Z
CommandManager.getInstance().redo();   // Ctrl+Y
CommandManager.getInstance().clear();  // On scene load
```

The redo stack is cleared whenever a new command is executed (creating a new branch in history).

### Collision Handling

Always separate X and Y movement to allow sliding along walls:

```java
UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
if (collider == null) return;

int origX = parent.getGameObject_XPos();
int origY = parent.getGameObject_YPos();

// Try X movement
parent.setGameObject_XPos(origX + dx);
for (GameObject other : Main.activeScene.GetGameObjects()) {
    if (other == parent) continue;
    if (collider.isOverlapping(parent, other)) {
        parent.setGameObject_XPos(origX); // Revert X
        break;
    }
}

// Try Y movement
parent.setGameObject_YPos(origY + dy);
for (GameObject other : Main.activeScene.GetGameObjects()) {
    if (other == parent) continue;
    if (collider.isOverlapping(parent, other)) {
        parent.setGameObject_YPos(origY); // Revert Y
        break;
    }
}
```

### Naming Conventions

 - GameObjects — use descriptive names like `Player`, `Coin 1`, `Score Display`
 - Script files — PascalCase, matching the class name (`CoinCollector.java`)
 - Component fields — camelCase (`hexColor`, `fontSize`, `isOval`)
 - Scene files — must end with `_scene.json` to be recognized by the file browser

### Performance Tips

1. **Cache `GetComponent` results** — calling it every frame is fine (it's a linear scan), but store the reference if you use it multiple times per frame
2. **Minimize `GameObject.Find` calls** — it traverses the entire hierarchy. Cache results when objects persist:
   ```java
   private GameObject cachedCoin = null;
   // Call Find once, then reuse
   if (cachedCoin == null) cachedCoin = GameObject.Find("Coin 1");
   ```
3. **Use render layers wisely** — objects are sorted by layer each frame when any layer changes. Changing layers frequently triggers re-sorts
4. **Transient for runtime state** — mark fields `transient` to reduce JSON file size and prevent serialization of derived values
5. **Directory-specific scripts** — `ScriptCompiler.compileAll()` compiles `src/userScripts/` and `src/playerScripts/`, and the `ScriptClassLoader` loads both packages fresh from `bin/`, so scripts in either folder hot-reload

### Script Organization

```
src/userScripts/
├── SampleScript.java          // Basic template & collision-aware movement
├── CoinCollector.java         // Coin collection demo (movement, collision, score)
├── PlayerController.java      // Full player controller (sprint, health, enemies)
├── EnemyAI.java               // Patrol + chase AI with A* pathfinding
├── HealthSystem.java          // Reusable health & damage via SendMessage (networked)
├── BulletController.java      // ObjectPool projectile with lifetime + collision
├── MenuController.java        // Pause/main menu with UIButtonComponent
├── SceneSwitcher.java         // Level transitions (collision-triggered scene loading)
└── DayNightCycle.java         // Network-synced day/night cycle (GLOBAL_STATE)
```

### Common Gotchas

| Issue | Cause | Fix |
|---|---|---|
| Component not found | Script runs before collider is attached | Check for `null` from `GetComponent()` |
| GameObject not found | Typo in name or object doesn't exist | Check `GameObject.Find()` returns non-null |
| Undo/redo corruption | Exception during command execution | `CommandManager` auto-clears both stacks on failure |
| ClassCastException at runtime | Stale class loader cached old bytecode | Reload class loader before deserializing (automatic in Play Mode) |
| Inspector field not showing | Field is `private`, `static`, `final`, or `transient` | Make it `public` and non-transient |
| Duplicate name warning | Name already exists in scene | Engine auto-appends `[index]` suffix |
| Script won't compile | JDK not available | Ensure engine runs on JDK 17+, not a JRE |

---

> **Ready to build?** Start by creating a new GameObject, attach a `UIShapeComponent` to give it a visual, then write a custom script to add behavior. Use the `CoinCollector.java` demo as a reference for movement, collision, and cross-object communication. For complete game patterns (health, AI, menus, scene switching), see the example scripts listed in §8's Script Organization table.

### Example Scripts Quick Reference

Each script in `src/userScripts/` demonstrates specific game patterns. Here is what each one teaches:

| Script | Patterns Demonstrated |
|--------|----------------------|
| `SampleScript.java` | Basic script template, collision-aware movement |
| `CoinCollector.java` | Component lookup, `GameObject.Find()`, collision detection, score tracking, `ScreenShake`, `ConsolePanel` |
| `PlayerController.java` | WASD/arrow movement with separate X/Y collision, sprint modifier, enemy contact damage via `SendMessage`, `TimerManager.delay()` |
| `EnemyAI.java` | Patrol waypoints, chase mode with detection radius, A* pathfinding (`Pathfinding`), contact damage over time, visual state indicators |
| `HealthSystem.java` | Reusable health component via `SendMessage` (`TakeDamage`, `Heal`), invincibility frames, health bar rendering, death callback |
| `BulletController.java` | Projectile movement, `ObjectPool` workflow, lifetime-based auto-return, collision damage to tagged targets, out-of-bounds cleanup |
| `MenuController.java` | `UIButtonComponent` click callbacks, `UILabelComponent` animation, pause state management, Escape key toggle, overlay rendering |
| `SceneSwitcher.java` | `Scene.loadScene()` / `saveScene()`, collision-triggered level transitions, auto-save before switching, portal visual effect |
| `DayNightCycle.java` | Networked global state (`GLOBAL_STATE` broadcast), server-authoritative time sync, `writeSyncData()`/`readSyncData()` override pattern |

**Getting Started Flow:**

1. **Player movement** → `PlayerController.java` + `CoinCollector.java`
2. **Enemy AI** → `EnemyAI.java` + `HealthSystem.java` (attached to enemies)
3. **Combat** → `BulletController.java` with an `ObjectPool<GameObject>`
4. **UI and menus** → `MenuController.java` with `UIButtonComponent`
5. **Level progression** → `SceneSwitcher.java` at exit points

---

## 9. Built-in Engine Utilities

The engine ships with ready-to-use utility systems in the `engine` package that can be called from any script without boilerplate.

### 9.1 EasingFunctions — 25 Interpolation Curves

`EasingFunctions` provides static methods for common easing curves. Each takes a normalized time `t` in [0, 1] and returns the eased value.

**Categories:**

| Category | Functions |
|---|---|
| Quadratic | `easeInQuad`, `easeOutQuad`, `easeInOutQuad` |
| Cubic | `easeInCubic`, `easeOutCubic`, `easeInOutCubic` |
| Quartic | `easeInQuart`, `easeOutQuart` |
| Quintic | `easeInQuint`, `easeOutQuint` |
| Sine | `easeInSine`, `easeOutSine`, `easeInOutSine` |
| Exponential | `easeInExpo`, `easeOutExpo` |
| Bounce | `easeInBounce`, `easeOutBounce`, `easeInOutBounce` |
| Elastic | `easeInElastic`, `easeOutElastic`, `easeInOutElastic` |
| Back (overshoot) | `easeInBack`, `easeOutBack`, `easeInOutBack` |

**Usage:**

```java
float t = 0.5f;
float eased = EasingFunctions.easeOutBounce(t);
float x = MathUtils.lerp(0f, 100f, eased);
```

### 9.2 ScreenShake — Camera Shake Effect

`ScreenShake` applies a decaying random offset to the scene camera. Call it from any script to add impact feedback.

**API:**

| Method | Description |
|---|---|
| `shake(float intensity, float duration)` | Trigger a shake. If one is already active, the stronger intensity wins and duration extends. |
| `stop()` | Immediately cancels any active shake |
| `isShaking()` | Returns true while shake is active |

**Usage in a script:**

```java
// Trigger a shake with 5px intensity lasting 0.3 seconds
ScreenShake.shake(5.0f, 0.3f);
```

**Integration:** The shake offset is automatically applied to both the Scene Editor and Game Preview viewports. No additional setup is needed.

### 9.3 TimerManager — Timer & Coroutine System

`TimerManager` schedules delayed or repeating callbacks that execute on the game thread. Timers are thread-safe and cancelled automatically when the game stops.

**API:**

| Method | Returns | Description |
|---|---|---|
| `delay(float seconds, Runnable callback)` | `int` handle | One-shot timer after `seconds` |
| `repeat(float interval, Runnable callback)` | `int` handle | Repeating timer every `interval` |
| `cancel(int handle)` | — | Cancel a timer by handle |
| `cancelAll()` | — | Cancel all pending timers |
| `activeCount()` | `int` | Number of active timers |

**Usage:**

```java
// One-shot: print "Boom!" after 1.5 seconds
TimerManager.delay(1.5f, () -> ConsolePanel.writeLine("Boom!"));

// Repeating: respawn enemy every 0.5 seconds
int handle = TimerManager.repeat(0.5f, () -> enemy.respawn());

// Cancel the repeating timer later
TimerManager.cancel(handle);
```

### 9.4 ObjectPool — Generic GameObject Pooling

`ObjectPool<T>` reuses GameObjects to avoid allocation overhead. Objects are deactivated when returned and reactivated on request.

**API:**

| Method | Returns | Description |
|---|---|---|
| `ObjectPool(Supplier<T> factory, int capacity)` | — | Create pool with pre-allocated objects |
| `ObjectPool(Supplier<T> factory)` | — | Create pool without pre-allocation |
| `request()` | `T` | Get an active object (creates one if pool is empty) |
| `returnObject(T obj)` | — | Deactivate and return to pool |
| `availableCount()` | `int` | Number of idle objects in pool |
| `preAllocateMore(int count)` | — | Add more objects to the pool |
| `clear()` | — | Discard all pooled objects |

**Usage:**

```java
// Create a pool of Bullet objects (Bullet must extend GameObject)
ObjectPool<Bullet> bulletPool = new ObjectPool<>(Bullet::new, 10);

// Request a bullet
Bullet b = bulletPool.request();
b.setGameObject_XPos(playerX);
b.setGameObject_YPos(playerY);

// When the bullet is done:
bulletPool.returnObject(b);

// Check pool status
int available = bulletPool.availableCount();
```

### 9.5 Pathfinding — Grid-Based A* Pathfinding

`Pathfinding` finds a path on a 2D boolean grid (true = walkable, false = blocked) using the A* algorithm with Manhattan heuristic and 4-directional movement.

**API:**

| Method | Returns | Description |
|---|---|---|
| `findPath(int sx, int sy, int ex, int ey, boolean[][] grid)` | `List<Point>` | Grid-cell path from start to end |
| `findPath(GameObject start, GameObject end, boolean[][] grid, int cellSize)` | `List<Point>` | World-space path between two GameObjects |

**`Pathfinding.Point`** inner class — holds `int x, y` with proper `equals()`, `hashCode()`, and `toString()`.

**Usage:**

```java
// Build a walkability grid (true = walkable)
boolean[][] grid = new boolean[20][15];
// ... fill grid ...

// Find a path in grid-cell coordinates
List<Pathfinding.Point> path = Pathfinding.findPath(1, 1, 18, 13, grid);
for (Pathfinding.Point p : path) {
    // Move toward each waypoint
    ConsolePanel.writeLine("Step: " + p);
}

// Or find a path between two GameObjects (converts world pos → grid cells)
List<Pathfinding.Point> worldPath = Pathfinding.findPath(player, target, grid, 40);
```

### GameObject.active Property

The `active` field on `GameObject` (`boolean`, default `true`) is used by `ObjectPool` to enable/disable objects. When an object is returned to a pool, it is deactivated via `setActive(false)`. When requested, it is reactivated via `setActive(true)`.

```java
obj.setActive(false);   // Mark as inactive (pooled)
obj.isActive();         // Check if active
```
