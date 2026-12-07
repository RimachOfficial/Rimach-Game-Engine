# Rimach Engine Architecture

A map of how the engine is put together: what each system does, how the systems connect, which files hold them, and what happens in the five main flows.

> 192 Java files · ~51,400 lines · Java 17, Swing/Java2D, Gson.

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

---

## The big picture

There are two entry points:

- **`main.Main`** opens the Swing editor.
- **`main.StandalonePlayer`** runs a scene without the editor. It can run as a single player, as a dedicated server (`--server`), or as a networked client (`--connect`).

The core runtime lives in `src/engine`, built-in components in `src/components`, and the editor in `src/main`. The engine and components never refer to editor classes. The editor plugs in through small hooks instead: it sends `EngineLog` lines to its console, keeps volumes and asset folders in `EngineSettings`, and reports the selected viewport tab through `EditorHooks`. Without the editor, `EngineLog` prints to standard output and `EditorHooks.isEditorActive()` is false.

Both entry points use the same runtime. `GameLoopRunner` ticks `SceneUpdater` at 60 Hz, and `SceneRenderer` draws the scene. Scripts reach shared systems such as collision, the active scene and networking through the static `EngineContext`, so they behave the same in the editor and in an exported game.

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

- `getExecutionOrder()` sorts the scripts on one object for update, and `getRenderOrder()` sorts them for drawing. Lower values go first, and ties keep the order the scripts were added.
- Across objects, the render layer decides draw order.
- Public fields serve three systems at once. They become inspector controls (`DynamicFieldPanel`), they are written to scene JSON (Gson), and they are sent over the network (`SyncSerializer`). A field marked `transient` or `static` is skipped by all three.
- Two annotations shape a field's inspector control. `@InspectorOptions({"A", "B"})` on a `String` field shows a dropdown, and `@InspectorRange(min, max, step)` on a number shows a slider.
- A script can override `debugState()` to return a short text that the server prints for debug-enabled entities.

Scripts find each other with `GetComponent(Class)`, `GameObject.Find(name)`, `GameObject.FindComponent(name, type)` and `SendMessage(method, args)`. `SendMessage` calls the named method by reflection.

---

## Systems and their files

All paths are under `src/`.

| System | What it does | Key files |
|---|---|---|
| Loop | Fixed 60 Hz timestep that catches up on missed ticks and can profile tick times. Between frames the thread sleeps through a `FramePacer`, chosen per project (see below). | `engine/GameLoop`, `engine/GameLoopRunner`, `engine/FpsTracker`, `engine/timing/*` |
| Update | Clears collision and finds the tilemap. Then it runs `EarlyUpdate` on every object, followed by one combined pass for the other three phases. | `engine/SceneUpdater`, `GameObject.runCombinedPhases` |
| Rendering | Applies the camera and screen shake, sorts objects by render layer and calls each script's `Render`, on several threads when the frame is large enough. Particles and lighting are drawn on top in screen space. | `engine/SceneRenderer`, `engine/ParallelRenderer`, `engine/SpriteBatcher`, `engine/Camera`, `engine/TextureManager`, `engine/GameView` (fits the picture into the window), `main/GamePanel.paintComponent` |
| Collision | AABB colliders on a spatial hash grid. The grid is rebuilt every frame from colliders that register in `EarlyUpdate`. Handles tilemaps, triggers and move-and-slide. | `engine/CollisionSystem`, `engine/collision/*`, `components/UIColliderComponent` |
| Lighting | Point lights with flicker and shadow casting over an ambient darkness level. A game script can drive that level, as the day/night cycle (`DayNightCycle`) does. | `engine/LightSystem`, `components/LightComponent` |
| Particles | Simulated on a background thread into snapshots, then drawn as one pixel buffer per frame. The thread waits on a condition until there is work: particles to spawn, or live particles inside the view. Emitters whose particles can't reach the camera view don't emit. | `engine/ParticleEmitter`, `engine/particles/*`, `components/ParticleEffectComponent` |
| Spawning | `PlayerSpawner` objects place the player when play starts. If the scene has none, the player is created from the spawner's prefab, or else from the spawner's child object. The server spawns joining players at the spawners in turn. | `components/PlayerSpawner`, `engine/SpawnPoint`, `engine/PlayerSpawning`, `engine/scene/Prefab`, `engine/commands/MakePlayerSpawnerCommand`, `main/PrefabFileChooser` |
| Audio | WAV music and SFX with volume settings. SFX requests are queued and played once per tick. | `engine/AudioManager`, `components/MusicPlayerComponent`, `components/SFXPlayerComponent` |
| Tilemaps | Layered tilemaps with per-layer tile size and tileset slicing, edited in a dedicated dialog. | `components/TilemapComponent`, `engine/TilemapLayeredData`, `main/TilemapEditorDialog` |
| Animation | Frame-based sprite clips sliced from sprite sheets. | `components/AnimationComponent`, `components/SpriteComponent`, `main/SpriteSheetEditorDialog` |
| AI helpers | Grid A* pathfinding, plus flow fields for many enemies chasing one target. | `engine/Pathfinding`, `engine/pathfinding/*` |
| Utilities | Timers, easing curves, screen shake, object pooling and math helpers. | `engine/TimerManager`, `engine/EasingFunctions`, `engine/ScreenShake`, `engine/ObjectPool`, `engine/math/*` |
| Level changes | A script asks for another scene, or a restart of the current one, and the game loop swaps it in between two frames. | `engine/SceneLoader`, `engine/PlayStartListener` |
| Persistence | Saves scenes as JSON through Gson. Each script is stored with its class name, and references between components are reconnected after loading. | `engine/scene/SceneSerializer`, `engine/ScriptObjectAdapter`, `engine/scene/CrossReferenceResolver`, `engine/assets/AssetDatabase` |
| Editor | Hierarchy, inspector, scene view with gizmos, file browser, console, undo/redo and export. The scene view has no repaint timer: it repaints when the scene reports a change (`SceneListener.onSceneChanged`, through `main/EditorSceneListener`), on input, and on each game frame during play. | `main/Main`, `main/EditorPanel`, `main/ObjectPanel`, `main/PropertiesWindowPanel`, `main/inspector/*`, `engine/commands/*`, `main/ExportDialog` |
| Networking | UDP client and server with 20 Hz snapshots, field-level component sync and interpolated remote players. | `engine/net/*` |
| Testing | A hand-written test runner (about 1,650 checks in 26 test classes) and a performance benchmark. | `testScripts/TestRunner`, `testScripts/PerformanceBenchmark` |

Updates run on the game loop thread. Rendering runs on the Swing thread and uses `ParallelRenderer`:

- The objects, already sorted by render layer, are split in order into one consecutive chunk per thread. Each thread draws its chunk into its own transparent image with the same camera transform, and the images are then stacked in chunk order. The result is the same picture a single thread would draw, and each script's `Render` runs once per frame.
- The most threads used is the number of CPU cores, capped at 4, which matches the four fast cores of a typical phone or handheld. Frames with fewer than 50 objects always use one thread.
- Threads only pay off when scripts do real drawing work per object; for cheap objects, clearing and stacking the chunk images costs more than it saves. So when play starts, and when another scene is loaded during play, `ParallelRenderer` calibrates once: it draws the scene off screen 6 times with one thread and 6 times with the maximum (after 2 warm-up frames each, and within 300 ms), and keeps the faster. Threads must win by more than 10%. Nothing is measured while frames are drawn. A game can call `ParallelRenderer.recalibrate()` to calibrate again, for example after spawning many objects. `ParallelRenderer.setThreadCount(n)` fixes the count instead and skips calibration (0 or 1 draws on one thread).
- Every script's `Render` is wrapped in a sprite batch from the current thread's `SpriteBatcher`, so `ScriptObject.drawQuad` calls are batched and drawn in the order they were queued.
- Because scripts on different threads can draw at the same time, code they share while drawing must be thread-safe. `TextureManager`, `SpriteBatcher` and `LightSystem` are.

`ParallelDispatcher` runs the update phases on several threads. It is opt-in, and `PerformanceBenchmark` uses it to measure throughput.

### No polling

Nothing in the engine busy-waits or re-checks on a timer. Threads either do work or sleep until an event or a deadline:

- **Frame pacing.** `GameLoop` waits through a `FramePacer`, chosen in **File → Preferences → Frame Pacing** and stored as `framePacing` in `settings.properties`, which export copies into the game:
  - `PARK_NANOS` (`ParkNanosPacer`): parks the thread with `LockSupport.parkNanos` until the next 60 Hz tick is due. If the OS wakes it early, it parks again for what is left. It never spins.
  - `VSYNC` (`VSyncPacer`): calls `Toolkit.sync()` and parks until the next display refresh, so frames are drawn at the display's rate (read from the screen, 60 Hz if unknown). Ticks stay at 60 Hz. Java2D has no call that blocks until the display's vertical blank, so this matches the refresh rate rather than locking to the blank itself.
- **Server loop.** Parks with a `ParkNanosPacer` between 20 Hz ticks. Objects added at run time are stripped of client-only scripts once, after the tick in which the scene reports them.
- **Particles.** Wait on a condition while there is nothing to simulate (see the table above).
- **Network connect.** `ClientNetworkManager.connect` waits on a future that the listener thread completes when `JOIN_ACK` arrives.
- **Editor.** Repaints on scene events only.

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
    R->>R: take the scene lock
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
  L->>L: FramePacer.awaitNextFrame (park until the next frame)
```

Ticks and frames share one lock, `EngineContext.getSceneLock()`. `GameLoopRunner.tick` and `SceneRenderer.renderScene` each hold it, as does the server's tick, so a frame never sees a half-updated scene and scripts never change the scene while it is being drawn.

---

## Flow: scene save and load

A scene file is one `Scene` serialized by Gson. Each script is stored as `{"className": "…", "data": {…public fields…}}`, and each color as a `#AARRGGBB` string.

1. **Save.** `Scene.saveScene` names the scene after its file and calls `SceneSerializer.saveScene`, which runs Gson configured by `ScriptObjectAdapter.createGson` and then clears the scene's dirty flag. A field that points at another component is also written as that component's location (`"refs": {"startButton": "0/2#1"}`: object indexes from the root down, then the component's index on its object), collected by `ComponentReferences`.
2. **Load, step 1.** Gson rebuilds the object tree. For each script record, `ScriptObjectAdapter` loads the class by name. Classes in `userScripts.*` come from the fresh `.class` files in `bin/`, and all other classes come from the normal classpath.
3. **Step 2.** `restoreParents()` links each child back to its parent, because the JSON only stores children.
4. **Step 3.** `CrossReferenceResolver` repairs fields that point at another component, such as `UILabelComponent scoreLabel`. Gson creates detached copies of those, and the resolver replaces them with the real instances from the scene: the component at the saved location, or, for files saved before locations were written, the first component whose fields match.
5. **Step 4.** The cached flat list of objects is cleared so that it is rebuilt on first use.

Scenes are stored as `scenes/*_scene.json`. That pattern is in `.gitignore`, so your own scenes stay out of the repository. A fresh clone has no scenes; the Last Light showcase and its scenes are on the `last-light-showcase` branch.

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

Press Play compiles every `.java` file in `src/userScripts` and `src/playerScripts`. Two class loaders are involved:

- `ScriptCompiler` keeps a `URLClassLoader` over `bin/`. The inspector's "Add script" action uses it.
- `ScriptObjectAdapter.ScriptClassLoader` overrides `loadClass`, so classes in `userScripts.*` and `playerScripts.*` always come from disk instead of the parent loader.

Only one instance of each loader exists at a time, which keeps Metaspace from leaking. Because objects are rebuilt from JSON, a script keeps its state across a reload only if that state is in public fields.

---

## Flow: editor to Play and back

1. **Play** (the `GamePanel` button handler). If the scene has unsaved changes, the editor asks whether to save. `PlaySnapshot` then saves a backup to `play_backup_scene.json`, compiles the scripts, loads the backup as the active scene and reattaches the hierarchy listener.
2. `GamePanel.startGame` calls `GameLoopRunner.start`. That places the player with `PlayerSpawning.prepareLocalPlay` (see below), starts the particle thread and the loop, switches to the Game Preview tab and turns the toolbar red.
   - Each spawner's child object (its player definition) is taken out of the scene. If the scene has a `PlayerSpawner` and no player, the player is a copy of the spawner's prefab, or else of that child, placed at the spawner. If a player is placed, it is moved to the first spawner (unless the spawner's `movePlacedPlayer` is off). Without a spawner, the scene plays as placed.
3. **During play**, `GamePanel` draws the scene, then the lighting, then every active script that implements `ScreenSpaceRenderer` (through `ScriptHooks.renderScreenSpace`), such as a HUD.
4. **Stop** calls `GamePanel.stopGame` and then brings back the scene as it was when Play was pressed, from the backup, including edits that weren't saved yet. Runtime changes are discarded, and the editor returns to the Scene Editor tab. `stopGame` also disconnects any in-editor network client and calls `onPlayStopped()` on every script in the scene that implements `PlayStopListener`, so scripts can clear static state.
5. **Pause** freezes the game in place: no ticks run, particles stop and timers hold, while frames keep drawing. The button changes to **Resume** and the toolbar turns yellow. Resume continues from exactly where the game stopped, with all script state intact and no catch-up ticks. Stop works while paused too.

---

## Flow: network sync

The server is a headless `StandalonePlayer --server` that runs its own 20 Hz loop. Clients run the normal 60 Hz loop and send a packet every frame. On both sides, a listener thread only decodes packets into a `ConcurrentLinkedQueue`, and the game thread empties that queue. Only the game thread touches the scene.

```mermaid
sequenceDiagram
  participant C as Client (60 Hz)
  participant S as Server (20 Hz)
  C->>S: JOIN_REQ (resent up to 3 times within the join timeout)
  S-->>C: JOIN_ACK (netId, spawn x, y)
  loop every client frame
    C->>S: CLIENT_INPUT (netId, x, y, keys, mouse)
  end
  loop every server tick
    S->>S: drop timed-out clients, spawn new players from the template
    S->>S: applyInputs (moves each player, limited to its maximum speed)
    S->>S: run scripts (SceneUpdater)
    S-->>C: WORLD_SNAPSHOT (netId, x, y per entity, with tick seq)
    S-->>C: COMPONENT_STATE_BATCH (public fields per synced script)
    S-->>C: GLOBAL_STATE (day/night time)
  end
  C->>C: NetworkTransform lerps between snapshots
  C->>C: remote proxies get fields via readSyncData
  C->>C: clock scripts get the day/night time via ITimeProvider.setTime
```

- **Which side runs a script.** `NetworkIdentity.syncOverrides` marks each script class in one of two ways:
  - **Server-authoritative** (the default): the script runs on the server. Clients keep it as a remote proxy, which still renders but skips its update phases.
  - **Client-local**, such as UI and effects: the server removes the script when it loads the scene, and from objects added later, after the tick in which they are added.
- **Field sync.** `SyncSerializer` writes each eligible public field as its type, name and value, so field order can change without breaking the stream. Scripts with complex fields override `writeSyncData` and `readSyncData`.
- **Day/night time.** A clock script, such as a day/night or story clock, implements `ITimeProvider`. The server sends the time of the first one it finds in the scene, and clients set theirs to it, so every player sees the same time of day.
- **New players.** When a snapshot contains an unknown netId, the client asks `RemotePlayerFactory` to build a proxy object for it.
- **Connecting.** `connect()` sends `JOIN_REQ` and blocks on a `CompletableFuture` that the listener thread completes when `JOIN_ACK` arrives. The request is resent up to 3 times within the join timeout (3 s, `setJoinTimeoutMs`) in case a UDP packet is lost. If no answer comes, `connect()` closes the socket and returns false.
- **Spawn points.** The server reads the scene's `PlayerSpawner` positions once and hands them out in turn (player 1 at the first, player 2 at the second, and so on, wrapping around). Without spawners, players start where the scene's player was placed, and otherwise at `GameConfig.DEFAULT_SPAWN_X`/`Y`. The `JOIN_ACK` carries the spawn point, and the client moves its player there (`ClientNetworkManager.placeLocalPlayer`). Older 5-byte acks without a spawn point still work.
- **Spawning players.** When the server loads the scene, it keeps the object whose `NetworkIdentity` has `isLocalPlayer` set as the player template. Spawner child objects are taken out of the scene first, so they are not mistaken for a placed player. If the scene has no placed player, the template is the first spawner's player definition (its prefab, or else its child). Each new client gets a player built from it: the template's scripts that implement `ServerReplicated` (such as a collider or health) are copied onto the new player. If those copies include no collider, the player gets a 50 by 50 one so server-side logic can still detect it. A factory set with `EngineContext.setServerSideComponentFactory` runs last and can add more.
- **Player movement.** Clients send the position they want. `MovementValidator` limits each move to the distance the player can cover at `GameConfig.MAX_PLAYER_SPEED`, with a margin from `PLAYER_SPEED_TOLERANCE`, so a client cannot teleport. The server keeps each player's exact position as floats and sends those in snapshots. The `GameObject` gets the rounded value, since its positions are integers.
- **Debug logging.** For entities whose `NetworkIdentity.showDebug` is on, the server logs the position each tick, plus the `debugState()` text of each attached script.
