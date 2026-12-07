# Rimach Engine: Development Log

## Project Overview
**Rimach Engine** is a custom-built game engine written in Java. Since 2026-12 its 1.0 focus is text-based, story-driven RPGs that give the player more control than a terminal; the Last Light showcase and the networking code live on their own branches. The primary design philosophy is a **modular editor shell** that strictly separates the engine's core mathematical and logical systems from the visual user interface.

## Core Architecture
The engine utilizes a **Component-Based Architecture** driven by a master game loop.

*   **The Interface (`ScriptObject`):** Defines a "contract" for all custom behaviors. Any class implementing `ScriptObject` must contain an `Update()` method, standardizing all behaviors.
*   **The Entity (`GameObject`):** The central container for scene logic and hierarchy. Holds integer grid coordinates, a unique `Name`, and maintains an array of attached scripts. Features a recursive parent-child node system utilizing an array of children and a parent pointer.
*   **Scene Management (`Scene.java`):** Maintains the root list of `GameObjects` and handles recursive searches (e.g., `findGameObject()`). Automatically appends indexing if a duplicate GameObject name is detected.

---

## Technical Milestones & Fixes

### 1. JSON Serialization & Scene Graph Reconstruction
*   **The Problem:** Saving parent-child objects to JSON caused infinite recursion (StackOverflow) because the parent references the child, and the child references the parent.
*   **The Fix:** Marked the `parent` pointer as `transient` so Gson ignores it during saving.
*   **The Restoration:** Implemented `restoreParents()` during the load phase to recursively traverse the loaded tree and re-link all child-to-parent pointers in memory.

### 2. Runtime Compilation & Reflection Inspector
*   **Dynamic Loading:** Integrated `javax.tools.JavaCompiler` to compile user scripts from `.java` to `.class` without restarting the engine.
*   **UI Script Management:** Upgraded the `PropertiesWindowPanel` to visually add, view, and remove scripts via a graphical UI. 
*   **Reflection:** The Inspector now scans user scripts via reflection to automatically generate variable input fields.
*   **OS Integration Hook:** Added a mouse listener shortcut where double-clicking any attached script in the inspector automatically opens it in the operating system's default IDE or text editor.

### 3. Robust UI Architecture & Re-entrancy Guards
*   **Event Cascade Prevention:** Added an `isApplying` boolean mutex lock to the Inspector. This prevents `NullPointerExceptions` caused when a modal dialog steals focus and triggers a secondary `focusLost` event mid-execution.
*   **Smart Renaming:** The Inspector utilizes `findGameObject()` to automatically resolve duplicate names, throwing a warning instead of breaking tree logic.
*   **Clean Deselection:** Clicking empty space in the `ObjectPanel` accurately calculates pixel paths to wipe the active selection.

### 4. 2D Visual Rendering Pipeline & Recursive Hierarchy Fixes
*   **Camera System:** Implemented full panning, zooming, and background grid rendering in the `EditorPanel` using an `AffineTransform` state.
*   **[RESOLVED] Deep Component Traversal:** Refactored `updateEachObject()` and the rendering loops to recursively process the entire hierarchy using `flattenHierarchy()` arrays. Child objects now successfully execute their updates and draw relative to their render layers.
*   **Render Layers (Z-Index):** Exposed a dedicated render layer integer in the inspector to cleanly sort visual components before drawing them to the screen.

### 5. Engine Console & Compilation Error Visibility
*   **The Problem:** Compilation errors from `compileAllScripts()` were silently written to `System.err`, invisible to users working inside the graphical editor.
* **The Fix:** Created `ConsolePanel.java` — a singleton panel with a monospaced, scrollable text area that captures compiler output and displays it in a dedicated " Console" tab within the viewport.
*   **Clear on Play:** The console automatically clears each time the Play button is pressed, ensuring fresh output per run.
*   **Separation of Concerns:** The console is an independent component with a static API (`writeLine`, `write`, `clear`), reusable for any future logging or debug output.

### 6. Native 2D Box Collider Component
*   **The Problem:** The engine had no collision detection system — `MathUtils` only provided point-to-point distance checks, with no AABB or spatial overlap support.
*   **The Solution:** Two new classes:
    *   `BoundingBox.java` (engine package): A pure geometry value object representing an axis-aligned rectangle. Provides `overlaps()`, `containsPoint()`, and `movedBy()` methods with no dependencies on game components.
    *   `UIColliderComponent.java` (components package): A `ScriptObject` with configurable `width` and `height` fields, debug rendering (semi-transparent green outline), and a public API for overlap queries (`isOverlapping()`, `containsPoint()`).
*   **Usage:** User scripts can call `parent.GetComponent(UIColliderComponent.class)` and use `isOverlapping(parent, otherObject)` to detect collisions.

### 7. Undo/Redo System (Command Pattern)
*   **The Problem:** All editor actions (move, rename, delete, layer change) were irreversible — there was no way to recover from mistakes without reloading the scene.
*   **The Solution:** Implemented the **Command Design Pattern** with a dedicated `CommandManager` singleton:
    *   **`Command` Interface:** Defines `execute()`, `undo()`, and `getDescription()`.
    *   **`CommandManager`:** Maintains two stacks (undo and redo), each capped at 100 entries. Provides `executeCommand()`, `undo()`, `redo()` with synchronized thread safety.
    *   **10 Concrete Commands:** `AddObjectCommand`, `DeleteObjectCommand`, `MoveObjectCommand`, `RenameObjectCommand`, `ChangeLayerCommand`, `ChangePropertyCommand`, `DuplicateObjectCommand`, `CutCommand`, `PasteCommand`.
    *   **Global Shortcuts:** Ctrl+Z (Undo), Ctrl+Y (Redo) via `KeyboardFocusManager` key event dispatcher.
    *   **Logging:** The manager exposes a `CommandLogCallback` wired to `ConsolePanel.writeLine()` for visible feedback on each undo/redo.
*   **Edge Cases:** Failed undo/redo operations clear both stacks to prevent corruption. Delete objects store full JSON snapshots for faithful restoration.

### 8. Enhanced ScriptObject Lifecycle
*   **The Problem:** The original `ScriptObject` interface only had a single `Update()` method. There was no support for ordering, rendering, or lifecycle phases.
*   **The Solution:** Extended the interface with a full Unity-inspired lifecycle:
    *   **4 Execution Phases** (in order, stable-sorted by `getExecutionOrder()`):
        1. `EarlyUpdate(GameObject)` — input polling, camera pre-updates
        2. `Update(GameObject)` — main gameplay logic
        3. `LateUpdate(GameObject)` — camera follow, UI positioning
        4. `FixedUpdate(GameObject)` — physics (called once per frame, can move to fixed timestep later)
    *   **`Render(Graphics2D, GameObject)`** — custom drawing, sorted by `getRenderOrder()`
    *   **Default Methods:** All phases except `Update()` have empty default implementations, so existing scripts require zero changes.
    *   **Stable Sorting:** Scripts with equal priority maintain insertion order via `Comparator.comparingInt(...)`.
*   **New APIs on GameObject:**
    *   `GetComponents<T>(Class<T>)` — returns an `ArrayList` of all matching scripts (plural).
    *   `SendMessage(methodName, args...)` — reflection-based messaging to all attached scripts, silently skipping methods that don't exist.
*   **New Static Helpers on GameObject:**
    *   `GameObject.Find(name)` — Unity-style global lookup in `Main.activeScene`.
    *   `GameObject.FindComponent(name, type)` — find an object by name and retrieve a specific component.
    *   `GameObject.findComponent(name, className)` — reflection-based variant for runtime-determined class names.

### 9. Input Manager & Screen Shake
*   **The Problem:** Keyboard and mouse input was scattered across panels with no centralized polling API for game scripts. There was also no visual feedback system for impacts or explosions.
*   **The Solutions:**
    *   **`InputManager`** — A centralized listener implementing `KeyListener`, `MouseListener`, and `MouseMotionListener`. Maintains `HashSet`-based pressed key/button state and tracks mouse position. Uses a `static volatile current` instance pattern so game scripts can poll input from any context via `InputManager.getCurrent()`.
    *   **`ScreenShake`** — A static utility that accumulates a decaying random offset. `shake(intensity, duration)` triggers the effect, `update(deltaSec)` decays it each frame, and `getOffsetX()`/`getOffsetY()` feed into the render pipeline. Integrated into both `EditorPanel` and `GamePanel` via `AffineTransform` translation.
*   **Integration:** `GamePanel` sets `InputManager.setCurrent(this.inputManager)` before each script update loop, ensuring the correct panel's input state is active during gameplay.

### 10. Math Utilities, Easing Functions & Pathfinding
*   **The Problem:** The engine lacked a comprehensive math library — only basic distance checks existed. Animations required manual interpolation, and there was no navigation system.
*   **The Solutions:**
    *   **`MathUtils`:** Static class providing `lerp()`, `clamp()`/`clamp01()`, `remap()`, `distance()` (point-point and GameObject-overloaded), `randomRange()`/`randomRangeInt()` with a reusable `Random` instance.
    *   **`EasingFunctions`:** 30+ easing curves across 9 categories: **Quadratic**, **Cubic**, **Quartic**, **Quintic**, **Sine**, **Exponential**, **Elastic** (overshoots), **Bounce** (simulated physics), and **Back** (overshoots with configurable constant). All accept a normalized `t` in [0,1] and return the eased value.
    *   **`Pathfinding`:** Grid-based **A\*** implementation with Manhattan heuristic and 4-directional movement. `findPath(startX, startY, endX, endY, boolean[][] grid)` returns an ordered list of `Point` waypoints (or empty list if blocked). A convenience overload accepts two `GameObject`s and a `cellSize` for world-space pathfinding.
*   **Usage Example:** `float easedX = MathUtils.lerp(0f, 100f, EasingFunctions.easeOutBounce(t));`

### 11. Timer Manager (Delayed & Repeating Callbacks)
*   **The Problem:** Scripts needing delayed or timed actions had to manage their own `Thread` or `Timer` objects, creating complexity and thread-safety risks.
*   **The Solution:** Created `TimerManager` — a lightweight coroutine system processed on the game thread:
    *   **`delay(seconds, callback)`** — one-shot timer returning an integer handle.
    *   **`repeat(seconds, callback)`** — repeating timer returning an integer handle.
    *   **`cancel(handle)`** — cancels a pending timer safely.
    *   **`cancelAll()`** — clears all timers (called automatically on game stop).
    *   **Thread Safety:** Uses `ConcurrentLinkedQueue` so timers can be added/cancelled from any thread. All callbacks fire on the game thread via `TimerManager.update(deltaSec)` called from the main game loop.
*   **Error Handling:** Exceptions thrown by callbacks are caught and logged individually without breaking the timer loop.

### 12. Object Pooling System
*   **The Problem:** Frequently spawned/destroyed GameObjects (bullets, particles, collectibles) caused allocation pressure and GC pauses.
*   **The Solution:** Created `ObjectPool<T extends GameObject>` — a generic, reusable object pool:
    *   **Factory Pattern:** Constructor accepts a `Supplier<T>` for creating new instances and an optional `initialCapacity` for pre-allocation.
    *   **`request()`** — retrieves an inactive object (or creates one if the pool is empty) and sets it active.
    *   **`returnObject(obj)`** — deactivates and returns an object to the pool.
    *   **`availableCount()`** — query how many objects are ready.
    *   **`preAllocateMore(count)`** — top up the pool at any time.
    *   **`clear()`** — discard all pooled objects.
*   **Usage Example:** `ObjectPool<Bullet> bulletPool = new ObjectPool<>(Bullet::new, 20);`

### 13. Enhanced Scene Management & Dirty Tracking
*   **The Problem:** The original `Scene` had no way to track unsaved changes, no listener system for UI updates, and no cross-reference resolution for deserialized scripts.
*   **The Solutions:**
    *   **Dirty Flag:** `isDirty()` / `markDirty()` / `clearDirty()` — methods for unsaved-changes tracking. The close handler and Play button both prompt to save if dirty.
    *   **Scene Listeners:** `SceneListener` interface with `onHierarchyChanged()`. The `ObjectPanel` and `EditorPanel` register listeners to auto-refresh the tree and repaint.
    *   **`clearListeners()`:** Removes all listeners (called when hot-reloading the scene) to prevent duplicate callback registrations.
    *   **Render Layer Dirty Optimization:** `GameObject` has a `renderLayerDirty` flag. The `EditorPanel` only rebuilds and sorts its flat render list when at least one object's layer has changed.
    *   **Cross-Reference Resolution:** `resolveScriptCrossReferences()` — post-deserialization step that scans all script fields for `ScriptObject`-typed references (e.g. `UILabelComponent scoreLabel`). Detached copies produced by Gson are matched to real component instances by comparing public field values across all scene objects.

### 14. Clipboard, Duplicate & Edit Menu
*   **The Problem:** The editor had no copy/cut/paste or duplication workflow — users had to manually recreate objects.
*   **The Solution:** Full clipboard system integrated with the Command Pattern:
    *   **Clipboard Storage:** `Main.clipboardJson` (serialized JSON), `Main.clipboardObject` (reference), `Main.clipboardIsCut` (cut vs copy flag).
    *   **Copy (Ctrl+C):** Serializes the selected object to JSON.
    *   **Cut (Ctrl+X):** Uses `CutCommand` — serializes, stores in clipboard, removes from scene, undoable.
    *   **Paste as Child (Ctrl+V):** Uses `PasteCommand` — deserializes at +50/+50 offset, adds as child of selected object.
    *   **Paste as Sibling (Ctrl+Shift+V):** Uses `PasteCommand` — adds at same hierarchy level as selected object.
    *   **Duplicate (Ctrl+D):** Uses `DuplicateObjectCommand` — deep copy via Gson with automatic positional offset (+50,+50) and intelligent name resolution (appends " (Copy)" and "[N]" as needed).
    *   **Edit Menu:** Full menu bar entries with accelerator keys for all operations.
    *   **ObjectPanel Context Menu:** Right-click on the tree provides Create, Delete, Duplicate, Copy, Cut, Paste, and Clear Selection options.

### 15. Settings Manager & Preferences Dialog
*   **The Problem:** Window size, UI scale, and font size were hardcoded — users couldn't customize the editor layout.
*   **The Solution:** Created `SettingsManager` with persistent preferences:
    *   **Properties File:** `settings.properties` stores window width/height, global scale multiplier, base font size, and maximize flag.
    *   **`loadSettings()`:** Called on startup; falls back to defaults (1280×720, 1.0 scale, 12pt font) if no file exists.
    *   **`saveSettings()`:** Called on window close and whenever settings are applied.
    *   **`applySettings()`:** Updates all static fields, auto-saves, and propagates changes to the JFrame (including optional auto-scale that fits the base resolution to the screen while respecting the custom multiplier).
    *   **Recursive Font Scaling:** Traverses the entire component tree and applies a scaled `FontUIResource` to all Swing components via `UIManager` defaults.
    *   **Preferences Dialog:** Accessible from File → Preferences, provides fields for width, height, UI scale, font size, and a "Maximize & Auto-scale" checkbox.
    *   **Close Behavior:** Window closing triggers a save confirmation dialog if the scene has unsaved changes, then persists settings before exiting.

### 16. Script Cross-Reference Resolution
*   **The Problem:** When a user script has a `ScriptObject`-typed field (e.g. `public UILabelComponent scoreLabel;`), Gson serializes it as nested JSON during save. On load, Gson creates a **detached copy** — the field points to a new object with matching data, rather than the actual component instance in the scene. This breaks runtime references.
*   **The Fix:** Implemented `Scene.resolveScriptCrossReferences()`, called automatically after every scene load:
    1. Scans every `ScriptObject` on every `GameObject` in the scene.
    2. For each `ScriptObject`-typed field, retrieves the detached copy's class and field values.
    3. Searches the entire scene hierarchy for a real component whose public (non-transient) field values match the detached copy.
    4. Replaces the detached reference with the real component instance via `field.set()`.
*   **Result:** Cross-references between user scripts survive save/load cycles transparently. The `CoinCollector` demo script's `scoreLabel` field, for instance, correctly re-links to the `UILabelComponent` on the score display object after scene reload.

### 17. Example Scripts & Learning Resources
*   **The Problem:** The engine only had two demo scripts (`CoinCollector`, `SampleScript`). Users had no examples for AI, health/damage, projectiles, menus, or scene transitions — making the learning curve steep.
*   **The Solution:** Created six new well-documented `userScripts` examples, each demonstrating a common game pattern:
    *   **`PlayerController.java`** — Full player movement (WASD/arrows) with separate X/Y collision resolution, sprint modifier (Shift key), and enemy contact damage via `SendMessage("TakeDamage", n)`.
    *   **`EnemyAI.java`** — Patrol waypoints, chase mode with detection radius, dynamic A* pathfinding grid (`Pathfinding`), and contact damage over time.
    *   **`HealthSystem.java`** — Reusable health component controlled via `SendMessage`: `TakeDamage(int)`, `Heal(int)`, `isAlive()`. Features invincibility frames with visual flash effect and a health bar rendered above the parent object.
    *   **`BulletController.java`** — Projectile with `ObjectPool` integration. Moves in a fixed direction, auto-returns to pool after lifetime expiry or collision, and deals damage to tagged targets.
    *   **`MenuController.java`** — Main menu / pause menu demo using `UIButtonComponent` and `UILabelComponent`. Escape key toggle, Start/Resume/Quit state machine, overlay rendering.
    *   **`SceneSwitcher.java`** — Level transition via collision trigger or programmatic call. Auto-saves the current scene, loads a new scene via `Scene.loadScene()`, and refreshes editor panels.
*   **Documentation:** Updated `ENGINE_GUIDE.md` with:
    *   Updated Package Layout tree listing all 8 user scripts.
    *   "Example Scripts Quick Reference" table mapping each script to its patterns.
    *   "Getting Started Flow" — a 5-step recommended learning path.

### 18. Native Components Expansion (Sprites, Animation, Tilemaps, Audio, Particles)
*   **The Problem:** The component library only covered UI primitives and colliders — there was no way to render textures, animate sprites, play audio, or emit particles without writing custom scripts.
*   **The Solution:** Added nine new native components:
    *   **`SpriteComponent`** — Textured sprite rendering routed through `ScriptObject.drawQuad()` so it transparently benefits from the `SpriteBatcher`.
    *   **`AnimationComponent`** — Frame-based sprite animation from texture strips with named `AnimationClip` definitions, managed via `AnimationComponentInspector`.
    *   **`TilemapComponent`** — Layered tilemap rendering (`TilemapLayeredData`) created and edited in the new `TilemapEditorDialog`.
    *   **`LightComponent`** — Point light source consumed by the engine's `LightSystem` with radius, intensity, color, and shadow casting.
    *   **`ParticleEffectComponent`** — Configurable particle effects driven by `ParticleEmitter`/`ParticleSimulator`.
    *   **`CameraFollowComponent`** — Smooth camera tracking of a target GameObject.
    *   **`MusicPlayerComponent`** — Looping background music via `AudioManager`.
    *   **`SFXPlayerComponent`** — One-shot sound effects via `AudioManager`.
    *   **`FollowParentTransform`** — Child transform inheritance for rigid visual attachment.

### 19. Central Collision & Physics System
*   **The Problem:** Collision detection was script-driven (`UIColliderComponent.isOverlapping()` scanning the scene per frame) — O(N²) with no spatial partitioning, no movement resolution, and no tilemap support.
*   **The Solution:** Built a dedicated `CollisionSystem` plus a `collision/` sub-package:
    *   **`CollisionSystem`** — Central registry of colliders, overlap queries, and `moveAndCollide()`-style movement with axis-separated resolution.
    *   **`SpatialGrid`** — Spatial hash partitioning to eliminate O(N²) broad-phase scans.
    *   **`MovementResolver`** — Sliding collision resolution (X then Y separate passes).
    *   **`TilemapCollider`** — Collision against tilemap layers.
*   **Integration:** `EngineContext` exposes the collision system as a static singleton, so engine code, components, and user scripts resolve it without GUI coupling.

### 20. Client-Server Networking (UDP)
*   **The Problem:** The engine was single-player only — no way to run shared worlds across machines.
*   **The Solution:** Implemented a full client-server networking layer over raw UDP in `src/engine/net/`:
    *   **Authoritative server model** — `ServerNetworkManager` runs physics/scripts, collects networked entities, and broadcasts world snapshots at a fixed 20 Hz tick.
    *   **Trusted-client movement** — clients send `CLIENT_INPUT` packets (position + input state) applied directly on server-side GameObjects.
    *   **`PacketBuffer`** — Binary protocol with typed reads/writes and packet type constants (`JOIN_REQ`, `JOIN_ACK`, `CLIENT_INPUT`, `WORLD_SNAPSHOT`, `GLOBAL_STATE`, `COMPONENT_STATE`, `COMPONENT_STATE_BATCH`).
    *   **`SyncSerializer`** — Reflection-based auto-sync of public primitive/String/Color fields, with script-level `writeSyncData()`/`readSyncData()` overrides for complex fields.
    *   **`NetworkIdentity`** — Attach to a GameObject and list script class names in `syncOverrides` to network their state; `server-authoritative` flag decides server vs client ownership.
    *   **Remote proxy pattern** — server-authoritative components are kept on clients but skipped for logic (`shouldSkipOnClient()`), so visual components still render.
    *   **`NetworkTransform`** — Snapshot buffering + lerp interpolation for smooth remote rendering.
    *   **`EngineContext`** exposes `ClientNetworkManager`/`ServerNetworkManager` and a `serverSideComponentFactory` so the server never hardcodes user-script references.
*   **Launchers:** `StandalonePlayer` supports `--server` (dedicated headless host) and `--connect addr` (client) modes; `run_server.sh` / `run_client.sh` scripts launch both.

### 21. Networking Audit & Bug-Fix Phase (Phase 1)
*   **The Problem:** An architecture audit of the networking code (the report and fixes now live on the `networking` branch) identified 4 critical-to-medium bugs in the networking layer.
*   **The Fixes (documented in `FIXES.md`):**
    *   **Fix #1 (CRITICAL)** — `SyncSerializer.skipValue()` int/float fallthrough desynchronized the deserialization stream on missing fields; split into separate case blocks.
    *   **Fix #2 (HIGH)** — Server used roots-only `GetGameObjects()` in 4 locations, hiding nested entities from broadcasts/cleanup; replaced with `getAllGameObjectsFlat()`.
    *   **Fix #3 (HIGH)** — Per-component UDP datagrams (O(N×S×C)) replaced with a single `COMPONENT_STATE_BATCH` datagram per tick via `PacketBuffer`.
    *   **Fix #4 (MEDIUM)** — Missing snapshot sequence numbers allowed stale UDP snapshots to overwrite newer state; clients now reject out-of-order ticks.
*   **Result:** All 1075 tests pass, wire format remains backward-compatible.

### 22. High-Performance Pathfinding, Particles & Lighting
*   **The Problem:** `Pathfinding` (A*) and ad-hoc particle code were functional but not suitable for larger scenes; there was no 2D lighting.
*   **The Solutions:**
    *   **`AStarSolver`** — high-performance A* implementation separate from the simple `Pathfinding` helper.
    *   **`FlowField`** — flow-field pathfinding for many-agents scenarios with directional `Dir` enum.
    *   **`particles/` sub-package** — `ParticleSimulator`, `ParticleRenderer`, `ParticleSnapshot` (for network/interpolation), and `ParticleShape` enum; `ParticleEmitter` provides burst/loop emission APIs.
    *   **`LightSystem`** — 2D lighting with point lights and shadow polygon construction (`buildShadowPolygons`).
    *   **`SpriteBatcher`** — texture quad batching to reduce draw calls; `ScriptObject.drawQuad()` routes through the active batcher transparently.
    *   **`TextureManager`** — texture loading/caching with `TextureEntry.dispose()` lifecycle management.

### 23. Shared Game Loop, Parallel Execution & Editor Asset Tools
*   **The Problem:** `GamePanel` (editor preview) and `StandalonePlayer` (runtime/network) duplicated game-loop logic; the editor had no tilemap/sprite-sheet authoring tools.
*   **The Solutions:**
    *   **`GameLoop`** — reusable fixed 60 Hz loop owning timing, FPS tracking, and a rolling profiling window (min/avg/max tick ms, slow-tick warnings). Used by both `GamePanel` and `StandalonePlayer`.
    *   **`GameLoopRunner`** — lifecycle wiring around `GameLoop`.
    *   **`EngineContext`** — static service locator (`initialize()`, `getDeltaSec()`, `getCollisionSystem()`, network accessors, `serverSideComponentFactory`) decoupling scripts from `Main`.
    *   **`ParallelDispatcher` / `ParallelRenderer`** — multi-threaded update/render workloads with phase-based actions.
    *   **`TilemapEditorDialog`** — layered tilemap authoring with layer sync and tile-range painting.
    *   **`SpriteSheetEditorDialog`** — sprite-sheet slicing with named `SlicingConfig`s and `FrameRect` selection.
    *   **`DebugOverlay` / `FpsTracker`** — runtime diagnostics.
*   **Simultaneously**, the `ScriptObject` lifecycle was refined to its current form: **EarlyUpdate → FixedUpdate → Update → LateUpdate → Render**, with all collision/physics mandated in `FixedUpdate` for deterministic ordering.

### 24. Scene Serialization Enhancement & More Example Scripts
*   **Scene utilities** — added `scene/` sub-package: `SceneSerializer`, `CrossReferenceResolver`, `NameResolver`, `HierarchyUtils`, `SceneQuery` to centralize the growing scene logic.
*   **`DayNightCycle.java`** — network-synced day/night system demonstrating `GLOBAL_STATE` sync across clients.
*   **`HealthSystem`** — extended with `writeSyncData()`/`readSyncData()` overrides, demonstrating custom network serialization of complex fields.
*   **`EnemyAI`** — now a full `State` enum (IDLE/PATROL/CHASE/etc.) state machine.
*   **`ExportDialog` + `ExportValidator`** — game export wizard with validation for shipping builds.
*   **Test suite growth** — from the original single test class to 14+ test classes (`TestEngine`, `TestCollision`, `TestSerialization`, `TestCommands`, `TestComponents`, `TestLightSystem`, `TestPathfinding`, `TestTimers`, `TestUserScripts`, `TestAudio`, `TestEasing`, `TestSceneUtils`, `TestMain`, `TestRunner`) plus `PerformanceBenchmark`.

### 25. Networking Taken Out of 1.0
*   **The Problem:** The 1.0 engine is for text-based, story-driven RPGs, which are single-player. The client-server layer still shaped every script: `ScriptObject` carried `writeSyncData()`/`readSyncData()`, `GameObject` checked each script against its `NetworkIdentity` every frame, and game managers had to ask `EngineContext` whether they were the server before changing story state.
*   **The Solution:** Removed `engine/net`, `GameConfig`, the `--server`/`--connect` modes of `StandalonePlayer`, the editor's server and client buttons, `run_server.sh`/`run_client.sh`, and the networking reports. A script is now simply the authority over the state it changes. A player placed by hand is marked with the new `PlayerTag` component instead of `NetworkIdentity.isLocalPlayer`. `TestSinglePlayerCore` keeps the core free of networking.
*   **Kept for later:** the full networking code is on the `networking` branch. If multiplayer returns, it should come back as an opt-in module built on events (choices and story events) rather than 20 Hz world snapshots.

### 26. Story Games: Typed Commands, Story Log, World and Save Games
*   **The Problem:** Main still couldn't make a story game like a classic text adventure. The player couldn't type, the story box forgot everything it said, there was no model of rooms, items or variables, a scene load threw away the story's UI and state, and a game couldn't save the player's progress.
*   **The Solution:** Decoupled pieces, each with its own tests: **Keep on Load** (Unity's `DontDestroyOnLoad`), **`GameSave`** (`save("name", player)`, `load(player)`, `hasSave(player)`, one JSON file per slot, written by a sleeping writer thread), **`UITextInputComponent`** (typed line with history, Tab completion, colour-coded words), **`UIStoryLogComponent`** (narrator and player lines, typed out, scrollback, saved through `GameSave`), **`CommandProcessor`** and **`CommandButton`** (one command path for typing and clicking, synonyms, shortcuts, suggestions, `ask` for questions), and **`WorldComponent`** + **`RoomComponent`** (rooms are scenes; the kept World keeps items, visits and variables and gives go, look, take, drop and inventory).
*   **The Proof:** the Macbeth adventure sample (`samples/macbeth`), ten rooms from a classic programming assignment, played through by `TestMacbethSample`.

---

## Resolved Limitations

The following items from the original backlog have been addressed:

1. ~~**Blind Script Failures:** The runtime compiler silently fails on syntax compilation errors; users must monitor external system terminals to notice if user script builds break.~~ → **Resolved in Milestone 5:** Compiler output is now captured and displayed in the in-editor Console tab.

2. ~~**Missing Physics/Collision Context:** While `MathUtils` offers linear calculations and scalar vector distance checks, the engine lacks native AABB or spatial collider components out of the box.~~ → **Resolved in Milestone 6:** `BoundingBox` and `UIColliderComponent` provide full AABB collision detection.

3. ~~**Irreversible Editor Actions:** Deleting, moving, or renaming objects had no undo capability.~~ → **Resolved in Milestone 7:** The Command Pattern system with 10 concrete commands provides full undo/redo across all editor operations.

4. ~~**No Script Lifecycle Ordering:** All scripts ran in arbitrary order with no render phase, making coordinated behavior (e.g. camera follow after movement) impossible without fragile workarounds.~~ → **Resolved in Milestone 8:** The enhanced `ScriptObject` interface provides 4 ordered execution phases, separate render phase, and priority-based sorting.

5. ~~**No Centralized Input System:** Game scripts had no way to poll keyboard or mouse state, limiting interactive gameplay to Swing event handlers.~~ → **Resolved in Milestone 9:** `InputManager` provides static key/mouse state polling accessible from any script.

6. ~~**Missing Animation & Navigation Tools:** Developers had to write custom interpolation and pathfinding logic for every project.~~ → **Resolved in Milestone 10:** `EasingFunctions` (30+ curves), `Pathfinding` (A\*), and expanded `MathUtils` provide complete math/navigation support.

7. ~~**No Timer/Coroutine System:** Delayed actions required manual threading or `javax.swing.Timer` management.~~ → **Resolved in Milestone 11:** `TimerManager` provides thread-safe delayed and repeating callbacks processed on the game thread.

8. ~~**No Object Pooling:** Frequently spawned/destroyed GameObjects caused GC pressure.~~ → **Resolved in Milestone 12:** `ObjectPool<T>` provides generic reusable object allocation with pre-allocation support.

9. ~~**No Copy/Cut/Paste/Duplicate Workflow:** Users had to recreate objects from scratch for every variation.~~ → **Resolved in Milestone 14:** Full clipboard system with undoable cut, copy, paste (as child/sibling), and duplicate commands.

10. ~~**No Persistent Settings:** Window size and UI scale reset on every launch.~~ → **Resolved in Milestone 15:** `SettingsManager` with auto-save/load and a preferences dialog.