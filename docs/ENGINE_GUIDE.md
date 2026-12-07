# Rimach Engine Guide

A comprehensive guide to building games with the **Rimach Game Engine**, a Java engine and editor for text-based, story-driven RPGs. Story text, choices and menus sit on top of a full 2D scene, so the player has more control than in a terminal game.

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
10. [Story Games](#10-story-games)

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
│   ├── EngineContext.java   # Static service locator (collision, scene, delta time)
│   ├── GameLoop.java        # Reusable fixed 60 Hz timestep loop + tick profiling
│   ├── GameLoopRunner.java  # GameLoop lifecycle wiring
│   ├── InputManager.java    # Keyboard/mouse polling singleton
│   ├── MathUtils.java       # Lerp, clamp, distance, random utilities
│   ├── EasingFunctions.java # 24 easing curves (quad, bounce, elastic, etc.)
│   ├── ScreenShake.java     # Camera shake with decaying offset
│   ├── TimerManager.java    # Timer/coroutine system (delay, repeat, cancel)
│   ├── ObjectPool.java      # Generic object pool with pre-allocation
│   ├── Pathfinding.java     # Grid-based A* pathfinding
│   ├── CollisionSystem.java # Central AABB collision + spatial partitioning
│   ├── LightSystem.java     # 2D lighting & shadow polygons
│   ├── AudioManager.java    # Music/SFX playback + volume controls
│   ├── Camera.java          # View transform, zoom, camera follow
│   ├── ParticleEmitter.java # High-performance particle bursts
│   ├── SpriteBatcher.java   # Per-thread sprite batching for drawQuad
│   ├── TextureManager.java  # Texture loading/caching
│   ├── SceneRenderer.java   # Layered render pipeline
│   ├── SceneUpdater.java    # Ordered update pipeline
│   ├── SceneLoader.java     # Level changes and restarts during play
│   ├── GameView.java        # Fits the game into any window size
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
│   └── commands/            # Undo/Redo command pattern (10 commands)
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
│       ├── PasteCommand.java
│       └── MakePlayerSpawnerCommand.java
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
│   ├── PlayerSpawner.java        # Where the player starts
│   └── FollowParentTransform.java # Child transform inheritance
├── main/                # Editor panels, Swing UI & launchers
│   ├── Main.java               # Editor entry point
│   ├── StandalonePlayer.java   # Standalone runtime (exported games)
│   ├── GamePanel.java          # In-editor game loop
│   ├── EditorPanel.java        # Camera, grid, gizmos
│   ├── ObjectPanel.java        # Hierarchy tree
│   ├── PropertiesWindowPanel.java  # Reflection inspector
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
    ├── SampleScript.java          // Basic template & collision-aware movement
    └── CoinCollector.java         // Coin collection demo (movement, collision, score)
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

Key static references are available for quick access. The `Main` ones only work in the editor, so in game scripts use `EngineContext.getActiveScene()` instead:

| Field | Type | Purpose |
|---|---|---|
| `EngineContext.getActiveScene()` | `Scene` | The scene being played, in the editor and in exported games |
| `Main.activeScene` | `Scene` | The scene open in the editor |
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
Scene scene = EngineContext.getActiveScene();
scene.Add_GameObjects(player);

// Or as a child of another object
GameObject parent = GameObject.Find("ParentObject");
scene.Add_GameObjects(player, parent);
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

Override `getExecutionOrder()` and `getRenderOrder()` to control the order of the scripts on one object:

```java
@Override
public int getExecutionOrder() { return -10; }  // Runs before the object's other scripts

@Override
public int getRenderOrder() { return 5; }        // Draws on top of the object's other scripts
```

Lower values execute/render first. Negative values are earlier, positive are later. Scripts with equal order keep the order they were added. The order between different objects follows the hierarchy for updates and the render layer for drawing.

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
 - Add Component — attach native engine components (UIShape, UILabel, UIButton, UIChatBox, UICollider, Sprite, Animation, Tilemap, Light, ParticleEffect, CameraFollow, MusicPlayer, SFXPlayer, FollowParentTransform, PlayerTag)
 - Add User Script — create a new script from template or pick an existing `.java` file
 - Remove — detach the selected script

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

Engine and component code logs through `EngineLog.info("...")` instead. In the editor those lines appear in the console; in a standalone game they go to standard output. Use `EngineLog` in scripts that should also log outside the editor.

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
| `screenSpace` | `boolean` | false | Stay in place on the screen instead of in the world |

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
| `screenSpace` | `boolean` | false | Stay in place on the screen instead of in the world |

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
| `screenSpace` | `boolean` | false | Stay in place on the screen instead of in the world |

**Runtime fields:** `isHovered` (transient), `isPressed` (transient).

To react to clicks, add a listener with `button.addClickListener(() -> ...)` and remove it with `removeClickListener`, or check `button.wasClicked()` in `Update`.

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
| `screenSpace` | `boolean` | false | Stay in place on the screen instead of in the world |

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
| `isTrigger` | `boolean` | false | Detect overlaps without blocking movement |
| `shouldApplyForShadows` | `boolean` | true | Cast shadows from lights |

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
| `width` / `height` | `int` | 32 | Drawn size |
| `sourceX` / `sourceY` | `int` | 0 | Top-left corner of the part of the texture to draw |
| `sourceWidth` / `sourceHeight` | `int` | -1 | Size of that part (-1 = the whole texture) |
| `pivotX` / `pivotY` | `int` | 0 | Point the sprite is placed and turned around |
| `scale` | `float` | 1.0 | Size multiplier |
| `rotation` | `float` | 0 | Clockwise rotation in degrees |
| `flipX` / `flipY` | `boolean` | false | Mirror the sprite |
| `visible` | `boolean` | true | Draw the sprite |

Rendering routes through `ScriptObject.drawQuad(...)`. During a frame, the renderer opens a sprite batch around each script's `Render`, so the quad is queued in that thread's `SpriteBatcher` and drawn, in the order it was queued, when the script's `Render` returns. Outside a batch, `drawQuad` draws the image directly.

### AnimationComponent

Plays frame-based clips on the object's `SpriteComponent`.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `clips` | list | empty | The object's animation clips, edited in the inspector |
| `currentClip` | `String` | `""` | Name of the clip to play |
| `playing` | `boolean` | true | Play or hold the current frame |
| `defaultFrameDuration` | `float` | 0.1 | Seconds per frame for new clips |

From a script, switch clips with `play("Walk")`.

### TilemapComponent

Renders a layered tilemap at the GameObject's position.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `tilemapFilePath` | `String` | `""` | The tilemap file |
| `scale` | `float` | 1.0 | Size multiplier |
| `visible` | `boolean` | true | Draw the tilemap |
| `cacheChunks` | `boolean` | true | Keep drawn parts of the map in memory, which makes large maps faster |

Tilemaps are created and edited in the `TilemapEditorDialog`.

### LightComponent

A point light source consumed by the engine's `LightSystem`.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `radius` | `float` | 200 | Light radius in world units |
| `intensity` | `float` | 1.0 | Brightness multiplier |
| `color` | `Color` | white | Light color |
| `castShadows` | `boolean` | true | Colliders block the light |
| `flicker` | `boolean` | false | Flicker like a fire |
| `flickerSpeed` | `float` | 5 | How fast it flickers |
| `flickerAmount` | `float` | 0.1 | How strongly it flickers |

### ParticleEffectComponent

Configurable particle effects driven by `ParticleEmitter` / `ParticleSimulator`.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `emitOnUpdate` | `boolean` | false | Emit all the time while playing |
| `particlesPerSecond` | `float` | 20 | Particles per second with `emitOnUpdate` |
| `burstCount` | `int` | 5 | Particles in one burst |
| `shape` | `String` | `CIRCLE` | Particle shape |
| `lifetimeMin` / `lifetimeMax` | `float` | 0.5 / 1.5 | Seconds a particle lives |
| `speedMin` / `speedMax` | `float` | 20 / 80 | Starting speed |
| `gravity` | `float` | 0 | Downward pull |
| `startSize` / `endSize` | `float` | 4 / 1 | Size at the start and end of its life |
| `startColor` / `endColor` | `Color` |  | Color at the start and end of its life |
| `fadeOut` | `boolean` | true | Fade away at the end |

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

- **Play.** When play starts, the spawner's child is taken out of the scene, so it is never updated or drawn. If the scene has no player, a copy of the definition becomes the player at the spawner. The copy keeps the definition's name, so scripts that look for `"Player"` find it. A placed player, the object with a `PlayerTag` component, is moved to the first spawner instead. Without any spawner, the scene plays as placed.
- **Saving a prefab.** Select any object and choose **Edit > Save as Prefab...** (also in the hierarchy's right-click menu). A save dialog opens in `assets/prefabs/`, lists only `*.prefab.json` files, and suggests the object's name. Typing `Hero` or `Hero.json` saves `Hero.prefab.json`. Export copies `assets/prefabs/` into the game.
- The spawner draws a small green marker in the Scene Editor only, labelled "Spawn (no player)" when it has neither a prefab nor a child.

### CameraFollowComponent

Makes the camera follow the object it is attached to.

| Public Field | Type | Default | Description |
|---|---|---|---|
| `followX` / `followY` | `boolean` | true | Follow on this axis |
| `offsetX` / `offsetY` | `float` | 0 | Camera offset from the object |
| `snapOnStart` | `boolean` | true | Start on the object instead of moving to it |
| `smoothSpeed` | `float` | 0 | How quickly the camera follows (0 = the camera's own speed) |
| `zoom` | `float` | 0 | Zoom while following (0 = the camera's own zoom) |
| `boundsX` / `boundsY` | `int` | 0 | Top-left corner of the area the view stays inside |
| `boundsWidth` / `boundsHeight` | `int` | 0 | Size of that area (0 = no limit) |

### MusicPlayerComponent / SFXPlayerComponent

Audio components wrapping the engine's `AudioManager`.

| Component | Purpose | Key Fields |
|---|---|---|
| `MusicPlayerComponent` | Looping background music | `musicPath`, `loop`, `fadeDuration`, `playOnStart` |
| `SFXPlayerComponent` | One-shot sound effects | `sfxPath`, `volume`; set `trigger = true` from a script to play it |

### FollowParentTransform

Forces a child GameObject to inherit its parent's position/transform each frame (used for rigid attachment of visual children). `offsetX` and `offsetY` set its place next to the parent.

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
- `Color` (color picker)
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

A script can implement these `engine` interfaces to hook into the engine without the editor knowing about it:

| Interface | What it does |
|---|---|
| `ScreenSpaceRenderer` | `renderScreenSpace(scene, g2, viewX, viewY, viewW, viewH)` draws in screen space after the scene and lighting, for a HUD. It runs for scripts on active objects, in the editor and standalone. |
| `PlayStartListener` | `onPlayStarted(scene)` runs when the script's scene starts playing: on Play, or when a scene is loaded during play. |
| `PlayStopListener` | `onPlayStopped()` runs when Stop is pressed in the editor, so a script can clear static state. |
| `SceneLoadListener` | `onSceneLoaded(scene)` runs for every script in a scene loaded during play, kept objects included, before its first frame. |
| `ITimeProvider` | `getTime()` / `setTime(t)` make the script the scene's game clock, such as a day/night or story clock. The inspector shows a time slider for it, and `ScriptHooks.getGlobalTime`/`setGlobalTime` read and set it. |

A script can also override `debugState()` to return a short text, such as `"Health[current=80/100]"`, for debug logs.

### Real-World Reference: CoinCollector

The `CoinCollector` demo script (`src/userScripts/CoinCollector.java`) demonstrates the full scripting API. Shortened, it works like this:

```java
public class CoinCollector implements ScriptObject {

    // Inspector-visible fields
    public int speed = 5;
    public int score = 0;
    public String collectedMessage = "Coin Collected!";
    public UILabelComponent scoreLabel;   // Reference to another object's label

    @Override
    public void FixedUpdate(GameObject parent) {
        InputManager input = InputManager.getCurrent();
        CollisionSystem cs = EngineContext.getCollisionSystem();
        if (input == null || cs == null) return;

        // 1. Read the keys
        int dx = 0, dy = 0;
        if (input.isKeyDown(KeyEvent.VK_LEFT) || input.isKeyDown(KeyEvent.VK_A)) dx = -speed;
        if (input.isKeyDown(KeyEvent.VK_RIGHT) || input.isKeyDown(KeyEvent.VK_D)) dx = speed;
        if (input.isKeyDown(KeyEvent.VK_UP) || input.isKeyDown(KeyEvent.VK_W)) dy = -speed;
        if (input.isKeyDown(KeyEvent.VK_DOWN) || input.isKeyDown(KeyEvent.VK_S)) dy = speed;

        // 2. Move, stopping at walls
        if (dx != 0 || dy != 0) cs.moveAndCollide(parent, dx, dy);

        // 3. Collect the coins it touches
        for (GameObject other : cs.getOverlapping(parent)) {
            if (other.Get_GameObjectName().startsWith("Coin ")) collectCoin(other);
        }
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
4. **Movement and overlaps** — `CollisionSystem.moveAndCollide(...)` and `getOverlapping(...)`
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

The samples that use `Main.activeScene` in this section are for editor code.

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
// 3. Calls CrossReferenceResolver.resolve() to reconnect references between scripts
// 4. Clears undo/redo history
// 5. Refreshes the hierarchy tree and inspector
// 6. Marks the editor panel for re-sort
```

To change levels from a game script, use `SceneLoader`. It swaps the scene in after the current frame and works in the editor and in exported games:

```java
SceneLoader.requestLoad("scenes/level2_scene.json");  // Next level
SceneLoader.requestReload();                          // Restart this level
```

#### Keeping objects across scene loads

An object marked **Keep on Load** survives every scene load during play, like Unity's `DontDestroyOnLoad`. Tick the box in the inspector, or call it from a script:

```java
SceneLoader.keepOnLoad(gameObject);   // top-level objects only; children come along
```

This is how a story's World, story log and input box stay alive while the player walks from room scene to room scene. It also suits a music player or a HUD. When a scene loads:

- Kept objects are moved into the new scene as the same objects, with their children and script state.
- If the new scene has its own top-level keep-on-load object with the same name, that copy is dropped and the kept one stays. Put the same hub prefab in every room scene, and each room can be played on its own in the editor while a real playthrough keeps a single hub.
- Kept scripts are not told play stopped or started again. To react to the new scene, implement `SceneLoadListener.onSceneLoaded(scene)`.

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
4. During `Repaint`, scripts are sorted by render layer (Z-index) then by `getRenderOrder()`, and `Render()` is called on each

### Pausing & Stopping

 - ⏸ Pause — freezes the game: no updates run, timers and particles hold, and the last frame stays on screen. The button changes to **▶ Resume** and the toolbar turns yellow. Resume continues exactly where the game stopped, with all script state intact. Stop works while paused.
 - ⏹ Stop — stops the game and brings back the scene as it was when Play was pressed, including edits you hadn't saved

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

Move objects with the collision system in `FixedUpdate`. It stops them at walls and lets them slide along:

```java
@Override
public void FixedUpdate(GameObject parent) {
    CollisionSystem collision = EngineContext.getCollisionSystem();
    if (collision == null) return;

    collision.moveAndCollide(parent, dx, dy);

    // React to what the object touches, such as triggers and pickups
    for (GameObject other : collision.getOverlapping(parent)) {
        if (other.Get_GameObjectName().startsWith("Coin ")) collect(other);
    }
}
```

The object needs a `UIColliderComponent`.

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
└── CoinCollector.java         // Coin collection demo (movement, collision, score)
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

> **Ready to build?** Start by creating a new GameObject, attach a `UIShapeComponent` to give it a visual, then write a custom script to add behavior. Use the `CoinCollector.java` demo as a reference for movement, collision, and cross-object communication.

### Example Scripts Quick Reference

The engine ships two starter scripts in `src/userScripts/`:

| Script | Patterns Demonstrated |
|--------|----------------------|
| `SampleScript.java` | Basic script template, collision-aware movement |
| `CoinCollector.java` | Component lookup, `GameObject.Find()`, collision detection, score tracking, `ScreenShake`, `ConsolePanel` |

For complete game patterns (player controller, enemy AI, health, inventory, menus, day and night, scene switching), see the scripts of the Last Light showcase on the `last-light-showcase` branch.

---

## 9. Built-in Engine Utilities

The engine ships with ready-to-use utility systems in the `engine` package that can be called from any script without boilerplate.

### 9.1 EasingFunctions — 24 Interpolation Curves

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

---

## 10. Story Games

The pieces for text-based, story-driven RPGs. Each one works on its own, so a game uses only what it needs. The Macbeth adventure in [samples/macbeth](../samples/macbeth/README.md) uses all of them; run it with `./samples/macbeth/play.sh`.

### Save Games (GameSave)

`engine.save.GameSave` saves the state of game objects from your scripts. It is the player's save game, separate from the scene files the editor writes.

```java
// The player typed a name and confirmed it
GameSave.save("name", player);        // saves the field "name" of the player's script

// A game manager, when the game opens
if (GameSave.hasSave(player)) {
    GameSave.load(player);            // writes every saved field back into the player's scripts
}
```

| Call | What it does |
|---|---|
| `save("field", obj)` | Saves one field from the first script on `obj` that has it. Returns `false` if none has. |
| `save(obj)` | Saves every field of every script on `obj`. |
| `load(obj)` | Writes the saved values back. Returns `false` if nothing is saved for `obj`. |
| `hasSave(obj)` | Whether anything is saved for `obj`. |
| `delete(obj)` | Forgets `obj`'s save. |
| `useSlot("slot2")` | Switches save slot (default `save`). |
| `flush()` | Waits until every save is on disk, for example before quitting. |

- Objects are matched by name, and fields by script class and field name, so a freshly loaded scene can load its objects back.
- Any non-static, non-transient field can be saved, as long as Gson can write and read its type: strings, numbers, booleans, lists, maps and simple classes of those. Mark runtime-only fields `transient`.
- A script that needs to rebuild something after a load implements `engine.save.LoadListener` (`onLoaded()`).
- Each slot is one JSON file, `saves/<slot>.json` in the game's folder. It is read once, on first use. Every save hands the write to one background thread that sleeps until there is something to write; the file is written to a temp file and renamed, so a crash never leaves half a save. A file that can't be read is treated as an empty slot.

### Typed Input (UITextInputComponent)

A one-line text box the player types into. Printable keys insert at the caret; Backspace, Delete, Left, Right, Home and End edit (held keys repeat); Up and Down bring back earlier lines; Enter submits; Tab takes the top suggestion.

```java
UITextInputComponent box = obj.GetComponent(UITextInputComponent.class);
box.addSubmitListener(line -> story.narrate("You said: " + line));
```

On its own it is a plain text field, for questions like "What is your name?". Give it an `engine.story.InputAssist` (a `CommandProcessor` does this itself) and it lists suggestions under the box, shows the rest of the top suggestion in grey after the caret, and colours each word by its `WordKind`: green for a verb, blue for an object the verb understands, red for a word the game doesn't know. Turn `focused` off while something else needs the keyboard.

The input manager collects what the box needs once per frame, like key presses: `textEvents()` (characters and key presses with auto-repeat, in order), `typedText()`, `editKeys()` and `wheelRotation()` for the mouse wheel. Tab is delivered to the game instead of moving focus between Swing components.

### Story Log (UIStoryLogComponent)

Shows the story so far: what the game said and what the player typed. Write to it through its `StoryLog`:

```java
StoryLog story = logObject.GetComponent(UIStoryLogComponent.class).log();
story.narrate("You are in a dark cave.\nIn the middle, there is a cauldron boiling.");
story.player("go north");   // a command processor does this for typed commands
```

- Line breaks and blank lines are kept, so verse comes out as written; long words are broken to fit. The player's lines get a `> ` prompt and their own colour, and entries are separated by a blank line.
- New narration types out at `typeCharsPerSecond` (a click shows it at once); the player's lines appear at once. Typing is worked out in the frames that are drawn anyway, with no timer thread.
- The mouse wheel and Page Up / Page Down scroll back. While you read older text, new text doesn't move the view, and a "more" marker shows there is newer text below.
- `history` is a plain field, so `GameSave.save("history", logObject)` and `GameSave.load(logObject)` save and restore the whole story. `limit` (default 500) caps how many entries are kept.

`engine.story.StoryLog` holds the entries and tells `StoryLogListener`s about new ones; `engine.story.LogLayout` wraps them into lines. Neither draws anything, so other UI can show the same story.

### Commands (CommandProcessor, CommandButton)

A `CommandProcessor` holds a game's commands and is the one way to run them. A line typed in a `UITextInputComponent` and a click on a `CommandButton` both end up in `submit(line)`, which writes the player's line to the story log and runs the command or replies why it can't.

A command is a class:

```java
public class Pray implements Command {
    public String name() { return "pray"; }
    public List<String> verbs() { return List.of("pray", "kneel"); }
    public void execute(ParsedCommand cmd, CommandContext ctx) {
        ctx.say("The witches cackle at your prayer.");
    }
}

CommandProcessor commands = hub.GetComponent(CommandProcessor.class);
commands.register(new Pray());
commands.vocabulary().addSynonyms("toe", "frog", "toe of frog");   // object synonyms
commands.addShortcut("n", "go north");                              // a whole line standing for another
commands.addCommandListener(cmd -> score.onCommand(cmd));            // game rules hear what ran
```

- A command that needs an object returns `takesObject() == true` and lists the objects that fit **right now** in `objects(context)` (only exits that exist, only items lying here). The parser uses that list to accept the object, and the input box uses it for suggestions and colours.
- Case and extra spaces don't matter. Object words go through the vocabulary, so "frog", "toe" and "toe of frog" can be one object.
- Replies when a line doesn't run: `I don't understand that.` (unknown verb), `Take what?` (missing object; override `missingObjectReply`, e.g. `Go where?`), `I don't know what "xyzzy" is.` (unknown word) and `You can't take that.` (known but doesn't fit now; override `unfitObjectReply`).
- When play starts or a scene loads, the processor helps every input box in the scene: verbs complete from their first letters, objects after the verb, and words are coloured (verb, object that fits, unknown). A word still being typed that could become a known word stays plain.
- `ask(question, answer)` asks the player something. The question goes into the story, and the next line entered goes to `answer` as typed instead of running as a command (no suggestions or colours meanwhile). An answer can ask the next question, which is how a name prompt with a confirmation is built:

```java
commands.ask("What is thy name, mortal?", name ->
    commands.ask("Thou art " + name + "? (yes/no)", yes -> {
        if (yes.toLowerCase().startsWith("y")) {
            profile.name = name;
            GameSave.save("name", player);
        }
    }));
```

- `CommandButton` sits next to a `UIButtonComponent` and runs its `command` text on a click, as if typed. With `hideWhenUnavailable` the button hides while `canRun(command)` is false, so an exit button only shows in rooms that have that exit. It re-checks when the processor reports a change (after each command and each scene load, or `notifyChanged()`), never per frame.

### Rooms and the World (WorldComponent, RoomComponent)

For a text adventure, **rooms are scenes** and a `WorldComponent` is the hub that links them.

**Set up a hub object** marked Keep on Load, with a `WorldComponent`, a `CommandProcessor`, a `UIStoryLogComponent` and, as its children, a `UITextInputComponent` and any `CommandButton`s. Put the same hub (as a prefab) in every room scene: during a playthrough the kept hub wins and the copy is dropped, and you can still press Play on any single room in the editor.

**Each room scene** has an object with a `RoomComponent`:

| Field | Meaning |
|---|---|
| `roomName` | The room's name, as the World and other rooms' exits call it |
| `north`, `south`, `east`, `west` | The room each exit leads to; empty means no corridor. A one-way corridor is an exit on one side only. |
| `description` | Shown every time the room is described |
| `firstVisitText` | Added on the first visit |
| `laterVisitText` | Added on later visits and on LOOK |

**The World's rooms and items** are lists, set from a setup script (the inspector doesn't edit lists yet) or in the scene JSON:

```java
WorldComponent world = hub.GetComponent(WorldComponent.class);
world.addRoom("cave", "scenes/macbeth/room1_scene.json");
world.startRoom = "cave";
world.addItem("eye", "an eye of newt", "There is a poster of Newt on the wall.", "georgia", "eye of newt", "newt");
```

An item shows its `roomText` while it lies in a room, or its `initialText` (if set) until it is first picked up, like Inform's "initial appearance": the eye is part of a poster until you take it, and just an eye lying on the floor after you drop it. `isMoved(item)` tells whether it has been picked up.

When play starts in a room scene, the player is in that room; in a scene without a room, the World loads `startRoom`. Walking through an exit asks `SceneLoader` for the next room's scene; when it arrives, the World describes it (description, then first-visit or later text, then what lies here) and tells `WorldListener`s.

The World gives the command processor: `go`/`move`/`walk` + `north`/`south`/`east`/`west` (and `n`, `s`, `e`, `w`, `north`... on their own), `look`/`l`, `take`/`get`, `drop` and `inventory`/`inv`/`i`. Their replies include `You can't go that way.`, `You don't see that here.`, `You aren't carrying that.` and `You are carrying nothing.` Suggestions follow the room: "go " offers only this room's exits, "take " only what lies here.

| Runtime API | |
|---|---|
| `currentRoom()`, `goTo(room)`, `move(direction)`, `isVisited(room)` | Where the player is and walking |
| `itemsIn(room)`, `inventory()`, `take(item)`, `drop(item)` | Items |
| `set(key, value)`, `getString`, `getInt`, `getBool` | Game variables (flags, counters, names) |
| `describeCurrentRoom()`, `say(text)` | Telling the story |
| `addWorldListener(...)` | `roomEntered(room, firstVisit)`, `itemTaken(item)`, `itemDropped(item, room)` |

**Text that depends on the game state** comes from scripts that implement `components.RoomDescriber`: each one in the playing scene gets the description and returns the text to use, for example adding "The poster is defaced." once `world.getBool("poster_defaced")`.

**Game rules** (score, winning, a boss appearing) are scripts that listen to the World and the command processor. Because they react to events, the same pattern can fire a `ParticleEffectComponent` burst or a sound at the moment something happens.

**Saving the game:** the World keeps its state in plain fields (`currentRoom`, `itemPlaces`, `visited`, `variables`), so `GameSave.save(hub)` saves the whole hub, story log included, and `GameSave.load(hub)` restores it and walks back into the saved room.
