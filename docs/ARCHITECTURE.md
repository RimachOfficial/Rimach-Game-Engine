# Rimach Engine Architecture

A map of how the engine is put together: what each system does, how the systems connect, which files hold them, and what actually happens in the five flows that matter most. It is written for someone who knows what the engine is for but has not read every line.

This map describes the code as it is, including the places where it differs from the original design. Those are listed in [Known issues](#known-issues).

> Snapshot: `main` at `1b8c0cb` · 155 Java files · ~40,800 lines · Java 17, Swing/Java2D, Gson.

---

## Contents

1. [The big picture](#the-big-picture)
2. [The object model](#the-object-model)
3. [Systems and their files](#systems-and-their-files)
4. [Flow: one frame](#flow-one-frame)
5. [Flow: scene save and load](#flow-scene-save-and-load)
6. [Flow: script hot-reload](#flow-script-hot-reload)
7. [Flow: editor to Play and back](#flow-editor-to-play-and-back)
8. [Flow: network sync](#flow-network-sync)
9. [Known issues](#known-issues)
10. [Where to start reading](#where-to-start-reading)

---

## The big picture

There are two entry points:

- **`main.Main`** opens the Swing editor.
- **`main.StandalonePlayer`** runs a scene without the editor. It can run as a single player, as a dedicated server (`--server`), or as a networked client (`--connect`).

Both use the same runtime. `GameLoopRunner` ticks `SceneUpdater` at 60 Hz, and `SceneRenderer` draws the scene. Scripts reach shared systems such as collision, the active scene and networking through the static `EngineContext`, so they behave the same in the editor and in an exported game.

```mermaid
flowchart TB
  subgraph Launch["Entry points (src/main)"]
    Editor["main.Main<br/>Swing editor"]
    Player["StandalonePlayer<br/>solo / --server / --connect"]
  end
  subgraph EditorUI["Editor UI (src/main)"]
    GP["GamePanel<br/>Play, Pause, Stop, Net buttons"]
    EP["EditorPanel + ObjectPanel<br/>+ PropertiesWindowPanel"]
    Tools["Tilemap, SpriteSheet,<br/>Asset, Export dialogs"]
    SC["inspector/ScriptCompiler"]
    CMD["engine/commands<br/>undo / redo"]
  end
  subgraph Runtime["Runtime core (src/engine)"]
    GLR["GameLoopRunner + GameLoop<br/>fixed 60 Hz"]
    SU["SceneUpdater"]
    SR["SceneRenderer"]
    CTX["EngineContext<br/>static service locator"]
  end
  subgraph Model["Scene model"]
    Scene["Scene"] --> GO["GameObject"] --> SO["ScriptObject<br/>components + user scripts"]
  end
  subgraph Systems["Engine systems"]
    Col["CollisionSystem<br/>+ SpatialGrid"]
    Light["LightSystem"]
    Part["ParticleEmitter<br/>(own thread)"]
    Audio["AudioManager"]
    Misc["Camera, TimerManager,<br/>ScreenShake, Pathfinding"]
  end
  subgraph Persist["Persistence"]
    SS["SceneSerializer"]
    SOA["ScriptObjectAdapter<br/>Gson + hot-reload loader"]
    CRR["CrossReferenceResolver"]
  end
  subgraph Net["Networking (engine/net)"]
    Srv["ServerNetworkManager"]
    Cli["ClientNetworkManager"]
    PB["PacketBuffer + SyncSerializer"]
  end
  Editor --> GP & EP & Tools
  EP --> CMD
  GP --> SC
  GP --> GLR
  Player --> GLR
  Player --> Srv
  Player --> Cli
  GLR --> SU --> Scene
  GLR --> SR --> Scene
  SR --> Light & Part
  SO --> CTX
  CTX --> Col & Srv & Cli
  SU --> Col
  SS --> SOA --> SO
  SS --> CRR
  SC --> SOA
  Srv & Cli --> PB --> SO
```

---

## The object model

Everything in a scene is a `GameObject`. Each one has an integer position, a render layer, an active flag, a list of children and a list of `ScriptObject`s. There is no separate "component" type. The built-in components in `src/components` and the game scripts in `src/userScripts` both implement `ScriptObject`, and the engine treats them identically.

Each tick, a script runs four update phases, and then it renders:

```
EarlyUpdate → FixedUpdate → Update → LateUpdate → Render(g2)
```

- `getExecutionOrder()` sorts the scripts on one object for update, and `getRenderOrder()` sorts them for drawing.
- Across objects, the render layer decides draw order.
- Public fields serve three systems at once. They become inspector controls (`DynamicFieldPanel`), they are written to scene JSON (Gson), and they are sent over the network (`SyncSerializer`). A field marked `transient` or `static` is skipped by all three.

Scripts find each other with `GetComponent(Class)`, `GameObject.Find(name)`, `GameObject.FindComponent(name, type)` and `SendMessage(method, args)`. `SendMessage` calls the named method by reflection.

---

## Systems and their files

All paths are under `src/`.

| System | What it does | Key files |
|---|---|---|
| Loop | Fixed 60 Hz timestep that catches up on missed ticks, paces frames by sleeping and then spinning, and can profile tick times. | `engine/GameLoop`, `engine/GameLoopRunner`, `engine/FpsTracker` |
| Update | Clears collision and finds the tilemap. Then it runs `EarlyUpdate` on every object, followed by one combined pass for the other three phases. | `engine/SceneUpdater`, `GameObject.runCombinedPhases` |
| Rendering | Applies the camera and screen shake, sorts objects by render layer and calls each script's `Render`. Particles and lighting are drawn on top in screen space. | `engine/SceneRenderer`, `engine/Camera`, `engine/TextureManager`, `main/GamePanel.paintComponent` |
| Collision | AABB colliders on a spatial hash grid. The grid is rebuilt every frame from colliders that register in `EarlyUpdate`. Handles tilemaps, triggers and move-and-slide. | `engine/CollisionSystem`, `engine/collision/*`, `components/UIColliderComponent` |
| Lighting | Point lights with flicker and shadow casting over an ambient darkness level. The day/night cycle drives that level. | `engine/LightSystem`, `components/LightComponent`, `engine/ITimeProvider` |
| Particles | Simulated on a background thread into snapshots, then drawn as one pixel buffer per frame. | `engine/ParticleEmitter`, `engine/particles/*`, `components/ParticleEffectComponent` |
| Audio | WAV music and SFX with volume settings. SFX requests are queued and played once per tick. | `engine/AudioManager`, `components/MusicPlayerComponent`, `components/SFXPlayerComponent` |
| Tilemaps | Layered tilemaps with per-layer tile size and tileset slicing, edited in a dedicated dialog. | `components/TilemapComponent`, `engine/TilemapLayeredData`, `main/TilemapEditorDialog` |
| Animation | Frame-based sprite clips sliced from sprite sheets. | `components/AnimationComponent`, `components/SpriteComponent`, `main/SpriteSheetEditorDialog` |
| AI helpers | Grid A* pathfinding, plus flow fields for many enemies chasing one target. | `engine/Pathfinding`, `engine/pathfinding/*` |
| Utilities | Timers, easing curves, screen shake, object pooling and math helpers. | `engine/TimerManager`, `engine/EasingFunctions`, `engine/ScreenShake`, `engine/ObjectPool`, `engine/math/*` |
| Persistence | Saves scenes as JSON through Gson. Each script is stored with its class name, and references between components are reconnected after loading. | `engine/scene/SceneSerializer`, `engine/ScriptObjectAdapter`, `engine/scene/CrossReferenceResolver`, `engine/assets/AssetDatabase` |
| Editor | Hierarchy, inspector, scene view with gizmos, file browser, console, undo/redo and export. | `main/Main`, `main/EditorPanel`, `main/ObjectPanel`, `main/PropertiesWindowPanel`, `main/inspector/*`, `engine/commands/*`, `main/ExportDialog` |
| Networking | UDP client and server with 20 Hz snapshots, field-level component sync and interpolated remote players. | `engine/net/*` |
| Testing | A hand-written test runner (about 1,060 checks in 15 test classes) and a performance benchmark. | `testScripts/TestRunner`, `testScripts/PerformanceBenchmark` |

`ParallelDispatcher`, `ParallelRenderer` and `SpriteBatcher` are in the source tree, but only `PerformanceBenchmark` calls them. See [Known issues](#known-issues).

---

## Flow: one frame

`GameLoop.runLoop` runs on its own thread. It adds up the elapsed time, runs as many 1/60 s ticks as are due, and then asks Swing to repaint once.

```mermaid
sequenceDiagram
  participant L as GameLoop thread
  participant R as GameLoopRunner.tick
  participant U as SceneUpdater
  participant S as Swing EDT (GamePanel)
  loop while delta >= 1 tick
    L->>R: onTick(1/60 s)
    R->>R: EngineContext.setDeltaSec, InputManager.setCurrent, camera.update
    R->>U: updateFrame(collision, scene)
    U->>U: collision.clear, find TilemapComponent
    U->>U: EarlyUpdate on all objects (colliders register)
    U->>U: FixedUpdate + Update + LateUpdate (one recursive pass)
    R->>R: TimerManager, ScreenShake, AudioManager.processPendingSFX
  end
  L->>S: repaint()
  S->>S: SceneRenderer.renderScene into a fixed-size buffer
  S->>S: LightSystem.render, then scale the buffer to the panel
  L->>L: sleep, then spin until the next tick
```

Rendering runs on the Swing thread, while the next update may already be running on the loop thread. Nothing locks the scene between the two threads.

---

## Flow: scene save and load

A scene file is one `Scene` serialized by Gson. Each script is stored as `{"className": "…", "data": {…public fields…}}`, and each color as a `#AARRGGBB` string.

1. **Save.** `Scene.saveScene` calls `SceneSerializer.saveScene`, which runs Gson configured by `ScriptObjectAdapter.createGson` and then clears the scene's dirty flag.
2. **Load, step 1.** Gson rebuilds the object tree. For each script record, `ScriptObjectAdapter` loads the class by name. Classes in `userScripts.*` come from the fresh `.class` files in `bin/`, and all other classes come from the normal classpath.
3. **Step 2.** `restoreParents()` links each child back to its parent, because the JSON only stores children.
4. **Step 3.** `CrossReferenceResolver` repairs fields that point at another component, such as `UILabelComponent scoreLabel`. Gson creates detached copies of those, and the resolver replaces them with the real instances from the scene.
5. **Step 4.** The cached flat list of objects is cleared so that it is rebuilt on first use.

Scenes are stored as `scenes/*_scene.json`. That pattern is in `.gitignore`, so a fresh clone contains no scenes.

---

## Flow: script hot-reload

Hot-reload compiles the scripts, saves the scene and loads it again. Classes are never swapped inside objects that are already running.

```mermaid
flowchart LR
  A["Edit src/userScripts/*.java<br/>in your IDE"] --> B["Press Play"]
  B --> C["ScriptCompiler.compileAll<br/>javax.tools javac → bin/"]
  C -->|all compiled| D["reloadClassLoader<br/>new URLClassLoader +<br/>new ScriptObjectAdapter loader"]
  C -->|any failed| E["Errors in Console tab<br/>old classes stay"]
  D --> F["Reload play_backup_scene.json<br/>objects rebuilt with new classes"]
```

Two class loaders are involved:

- `ScriptCompiler` keeps a `URLClassLoader` over `bin/`. The inspector's "Add script" action uses it.
- `ScriptObjectAdapter.ScriptClassLoader` overrides `loadClass`, so classes in `userScripts.*` and `playerScripts.*` always come from disk instead of the parent loader.

Only one instance of each loader exists at a time, which keeps Metaspace from leaking. Because objects are rebuilt from JSON, a script keeps its state across a reload only if that state is in public fields.

---

## Flow: editor to Play and back

1. **Play** (the `GamePanel` button handler). If the scene has unsaved changes, the editor asks whether to save. It then saves a backup to `play_backup_scene.json`, compiles the scripts, loads the backup as the active scene and reattaches the hierarchy listener.
2. `GamePanel.startGame` calls `GameLoopRunner.start`. That starts the particle thread and the loop, switches to the Game Preview tab and turns the toolbar red.
3. **Stop** calls `GamePanel.stopGame` and then reloads the scene file from disk. Runtime changes are discarded, and the editor returns to the Scene Editor tab. `stopGame` also disconnects any in-editor network client and calls `userScripts.EnemyAI.clearAll()` by reflection.
4. **Pause** also calls `stopGame`, so the loop ends and the Stop button is disabled. See [Known issues](#known-issues).

---

## Flow: network sync

The server is a headless `StandalonePlayer --server` that runs its own 20 Hz loop. Clients run the normal 60 Hz loop and send a packet every frame. On both sides, a listener thread only decodes packets into a `ConcurrentLinkedQueue`, and the game thread empties that queue. Only the game thread touches the scene.

```mermaid
sequenceDiagram
  participant C as Client (60 Hz)
  participant S as Server (20 Hz)
  C->>S: JOIN_REQ
  S-->>C: JOIN_ACK (netId)
  loop every client frame
    C->>S: CLIENT_INPUT (netId, x, y, keys, mouse)
  end
  loop every server tick
    S->>S: drop timed-out clients, spawn new players
    S->>S: applyClientInputs (sets x, y as sent)
    S->>S: run scripts (SceneUpdater)
    S-->>C: WORLD_SNAPSHOT (netId, x, y per entity, with tick seq)
    S-->>C: COMPONENT_STATE_BATCH (public fields per synced script)
    S-->>C: GLOBAL_STATE (day/night time)
  end
  C->>C: NetworkTransform lerps between snapshots
  C->>C: remote proxies get fields via readSyncData
```

- **Which side runs a script.** `NetworkIdentity.syncOverrides` marks each script class in one of two ways:
  - **Server-authoritative** (the default): the script runs on the server. Clients keep it as a remote proxy, which still renders but skips its update phases.
  - **Client-local**, such as UI and effects: the server removes the script when it loads the scene, and again every 200 ticks.
- **Field sync.** `SyncSerializer` writes each eligible public field as its type, name and value, so field order can change without breaking the stream. Scripts with complex fields override `writeSyncData` and `readSyncData`.
- **New players.** When a snapshot contains an unknown netId, the client asks `RemotePlayerFactory` to build a proxy object for it.
- **Trust.** The server accepts the x and y each client sends and rounds them to whole pixels. `NETWORK_ANALYSIS_REPORT.md` lists this among its open items.

---

## Known issues

These are the places where the code differs from the intended design, or from what earlier docs said. Each one is recorded here so it can be fixed deliberately.

- **The parallel pipeline and sprite batcher are not used during play.** Only `PerformanceBenchmark` calls `ParallelDispatcher`, `ParallelRenderer` and `SpriteBatcher`. Real frames go through the single-threaded `SceneUpdater` and `SceneRenderer`. `ScriptObject.drawQuad` checks `SpriteBatcher.isBatching()`, which is false during play, so it draws each image directly.
- **`engine/` depends on the editor.** These files import editor classes from `main/`:
  - `TextureManager`, `AudioManager` and `TilemapComponent` import `main.SettingsManager`.
  - `TextureManager` and `SceneQuery` import `main.ConsolePanel`.
  - `CutCommand` and `PasteCommand` import `main.Main`.
  - `UILabelComponent` and `UIChatBoxComponent` import `main.Main`, `main.EditorHooks` and `main.TextDisplay`.

  As a result, the engine can't yet be built or used without the editor classes.
- **The editor and server depend on the bundled survival game.** `GamePanel` calls `userScripts.SurvivalHUDScript.renderScreenSpace` directly and clears `userScripts.EnemyAI` by reflection when play stops. `ServerNetworkManager` reads an `aiState` field by reflection. A project without these scripts doesn't compile until the `SurvivalHUDScript` call is removed.
- **Pause ends the session.** Pause calls the same `stopGame()` as Stop and disables the Stop button. Pressing Play again saves the current runtime state as the backup, recompiles the scripts and reloads the scene. Anything that isn't in public fields, such as timers, particles and private script state, is reset.
- **Hot-reload compiles only `src/userScripts`.** The class loader also accepts `playerScripts.*`, but `ScriptCompiler.compileAll` never compiles that folder.
- **Rendering and updates run on different threads without a lock.** A script that adds or removes objects during an update can conflict with a frame that is being drawn at the same moment.
- **The server trusts client positions and rounds them.** See the open items in `NETWORK_ANALYSIS_REPORT.md`.
- **Seven tests need files that aren't in the repository.** These tests expect a writable `scenes/` folder and sample assets, such as `playerSpriteSheet.png` and `layered_tilemap_20x15.json`, that `.gitignore` excludes. On a fresh clone, 1,057 of 1,064 checks pass.
- **There is a stray file.** `src/engine/DebugOver` is a byte-for-byte copy of `DebugOverlay.java`.

---

## Where to start reading

If you only have an hour, read these in order:

1. `engine/ScriptObject.java`: the contract every script follows.
2. `engine/GameObject.java`: hierarchy, update phases and component lookup.
3. `engine/GameLoopRunner.java` and `engine/SceneUpdater.java`: what one tick does.
4. `engine/SceneRenderer.java`: what one frame draws.
5. `main/GamePanel.java`, from the Play button handler down to `paintComponent`: how the editor drives everything.
6. `engine/ScriptObjectAdapter.java`: save, load and hot-reload in one file.
7. `userScripts/PlayerController.java`: a small, real script that ties it all together.
