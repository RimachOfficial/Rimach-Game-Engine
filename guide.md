# Day-Night Zombie Survival — Implementation Guide

This guide documents every technical step used to build the survival game on the existing engine.
It assumes zero engine-core changes — everything is `userScripts/` + `scenes/` + `src/testScripts/` work,
built on the networking pipeline in `src/engine/net/`.

---

## 1. How the network pipeline works (mental model)

```
SERVER (headless, 20 Hz tick)                        CLIENT (60 FPS)
──────────────────────────────                       ─────────────────────────────
ServerNetworkManager.serverTick():
  0. removeTimedOutClients(scene)
  1. processPendingSpawns(scene)      ── JOIN_ACK ──▶ assignedNetId
  2. applyClientInputs(scene)   ◀──── CLIENT_INPUT ── sendClientInput(x,y,keyMask,...)
  3. sceneUpdater.run()  ← runs ALL synced scripts
     (EnemyAI, NightManager, HealthSystem...)
  4. gatherNetworkedObjects(scene) — one netId → GameObject cache
  5. broadcast WORLD_SNAPSHOT  ─────▶ positions (tick, netId, x, y) → NetworkTransform lerp
  6. broadcast COMPONENT_STATE_BATCH ─▶ writeSyncData() fields → readSyncData()
  7. broadcast GLOBAL_STATE (day/night float) ─▶ ITimeProvider.setTime() on clients (NightManager)
```

### Authority model

- **Synced script** (`syncOverrides: true`, or absent) — server-authoritative. Runs on the
  **server** headless tick. On clients it is kept as a **remote proxy**: present so it can
  receive `COMPONENT_STATE` packets, but its `Update`/`FixedUpdate`/`EarlyUpdate`/`LateUpdate`
  are **skipped** by the engine loops. The decision is made at runtime by
  `NetworkIdentity.shouldSkipOnClient(go, script)`:
  ```java
  // engine.net.NetworkIdentity
  // On the server: skip only client-local (synced=false) components.
  // On a client: skip synced components of non-local-player entities (remote proxies),
  //              but never engine.net.* infrastructure and never UIColliderComponent.
  public static boolean shouldSkipOnClient(GameObject go, ScriptObject script) { ... }
  ```
- **Client-local script** (`syncOverrides: false`) — runs only on the local machine (HUD,
  input, pure visuals). On the **server** they are physically removed at load time by
  `NetworkIdentity.stripClientLocalComponents(go)` / `ServerNetworkManager.stripUnsyncedComponentsFromScene(scene)`.
- **Per-component control** lives entirely in each `NetworkIdentity.syncOverrides` map (key = fully-qualified
  class name, value = synced?). Missing entries default to **synced=true**; `engine.net.*` infrastructure is
  always kept on both sides.

### Reference examples

| Concern | Open this file |
|---|---|
| Server-authoritative gameplay script (runs on server, state auto-synced) | `src/userScripts/EnemyAI.java` |
| Client-local input script (reads `InputManager`, marked `syncOverrides: false`) | `src/userScripts/PlayerController.java` |
| Server packet pipeline | `src/engine/net/ServerNetworkManager.java` (`serverTick`) |
| Client packet pipeline | `src/engine/net/ClientNetworkManager.java` |
| Sync flag decision + remote-proxy skip | `src/engine/net/NetworkIdentity.java` |
| Snapshot interpolation | `src/engine/net/NetworkTransform.java` |
| Wire format (packet types, batch encoding) | `src/engine/net/PacketBuffer.java` |
| Auto-serialization of public fields | `src/engine/net/SyncSerializer.java` |
| Remote player cloning | `src/engine/net/RemotePlayerFactory.java` |

---

## 2. Golden rules for new scripts

| Rule | Why |
|---|---|
| All physics/overlap queries go in `FixedUpdate()` | Engine guarantees EarlyUpdate(colliders) → FixedUpdate(move+overlap) → Update(reactions) |
| Player discovery uses `EngineContext.getServerNetwork() != null` → scan `ClientPlayer_*`; else `GameObject.Find(playerObjectName)` | Exact `EnemyAI.FixedUpdate` pattern |
| `public` non-transient fields of `int/float/double/boolean/long/short/byte/String/Color/int[]/float[]/boolean[]` auto-sync | `SyncSerializer` handles them — mark runtime-only state `transient` |
| Runtime-changing state that must reach clients → override `writeSyncData/readSyncData` | `HealthSystem` / `InventorySystem` pattern |
| Managers/spawners are **pre-placed in the scene JSON** with `netId >= 1000` + `syncOverrides: { "<Class>": true }` | `PacketBuffer.THRESHOLD_PREASSIGNED = 1000`; they exist on both sides from load |
| Never reference `InputManager` inside a synced script | Input only exists on clients — `PlayerController` is client-local (`syncOverrides: false`) |
| Never hardcode `userScripts.*` class references in engine code | Use reflection / `EngineContext.getServerSideComponentFactory()` instead |
| On the server, strip client-local components after scene load | `ServerNetworkManager.stripUnsyncedComponentsFromScene(scene)` — the player template (netId=0, isLocalPlayer=true) is removed entirely |

### The warm-up block every synced script copies from `EnemyAI.FixedUpdate`

```java
@Override public void FixedUpdate(GameObject parent) {
    boolean server = EngineContext.getServerNetwork() != null
            || EngineContext.getClientNetwork() == null;   // standalone is authority too
    if (!server) return;   // networked client — read synced fields only

    // player discovery
    List<GameObject> players = new ArrayList<>();
    if (EngineContext.getServerNetwork() != null) {
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            if (go.Get_GameObjectName().startsWith("ClientPlayer_")) players.add(go);
        }
    } else {
        GameObject p = GameObject.Find(playerObjectName);
        if (p != null) players.add(p);
    }

    // movement through the collision system
    engine.CollisionSystem cs = EngineContext.getCollisionSystem();
    if (cs != null) cs.moveAndCollide(parent, dx, dy);
}
```

---

## 3. The three sync patterns (copy these exactly)

### Pattern A — server-authoritative gameplay script (EnemyAI style)

Attached to a pre-placed GameObject (`netId >= 1000`) or a pooled entity. Runs on the server;
public fields are auto-broadcast to clients via `COMPONENT_STATE_BATCH`:

```java
public class NightManager implements ScriptObject {
    // Auto-synced primitives — clients render these directly:
    public int currentNight = 1;
    public int waveBudget = 20;
    public int fuelLeft = 100;
    public int ammoLeft = 50;
    public int phase = PHASE_DAY;
    public float timeLeft = 900f;
    public boolean isNight = false;

    private transient boolean initialized = false;   // runtime-only, NOT synced
    private transient List<GameObject> poolZombies = new ArrayList<>();

    @Override public void FixedUpdate(GameObject parent) {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;   // phase machine is server-authoritative
        // ... phase transitions, spawning, fuel/ammo consumption ...
    }
    @Override public int getExecutionOrder() { return -10; } // before EnemyAI so spawns exist
}
```

### Pattern B — runtime-only state via custom sync (HealthSystem / InventorySystem style)

When a field set is too complex for `SyncSerializer` (arrays, maps), override `writeSyncData`/`readSyncData`.
**Do NOT call `super`** — inspector constants must never be overwritten by `COMPONENT_STATE` packets:

```java
public class InventorySystem implements ScriptObject {
    public int capacity = 6;               // inspector constant — NOT in custom sync
    public String[] items = new String[6]; // runtime contents — custom-synced
    public int[] quantities = new int[6];

    @Override public void writeSyncData(engine.net.PacketBuffer buf) {
        // NOTE: intentionally do NOT call super — inspector constants stay protected.
        buf.writeInt(items.length);
        for (String s : items) buf.writeString(s == null ? "" : s);
        for (int q : quantities) buf.writeInt(q);
    }
    @Override public void readSyncData(engine.net.PacketBuffer buf) {
        int n = buf.readInt();
        items = new String[n];
        quantities = new int[n];
        for (int i = 0; i < n; i++) items[i] = buf.readString();
        for (int i = 0; i < n; i++) quantities[i] = buf.readInt();
    }
}
```
> ⚠️ `readString()` returns `""`, never `null` — always compare with `"".equals(...)`.

### Pattern C — client-local HUD (SurvivalHUDScript style)

Marked `syncOverrides: { "userScripts.SurvivalHUDScript": false }` so it is stripped from the server.
Reads other scripts' **synced fields** by class name + reflection (classloader-agnostic — scenes
loaded via `ScriptObjectAdapter` load `userScripts.*` classes child-first from `bin/`, so
`GetComponent(X.class)` can silently return `null`; matching by `getName()` and reading fields
reflectively is immune):

```java
private static ScriptObject findScript(Scene scene, String className) {
    for (GameObject go : scene.getAllGameObjectsFlat())
        for (ScriptObject s : go.getGameObjectScripts())
            if (s != null && className.equals(s.getClass().getName())) return s;
    return null;
}
// then: int phase = getInt(nm, "phase"); float timeLeft = getFloat(nm, "timeLeft");
```

Rendered in **panel pixel space** after the letterboxed buffer blit (`renderScreenSpace(Scene, Graphics2D, viewX, viewY, viewW, viewH)`), so text stays sharp. Size it in design pixels scaled by `viewH / EngineSettings.designHeight`, so it keeps its size next to the rest of the game at every window size.

**Resolution:** the game is laid out in its design resolution (`EngineSettings.designWidth` x `designHeight`, 768 x 432). The camera always sees that many world pixels at zoom 1, screen UI is placed in those pixels, and the mouse reports them. The render resolution in Preferences only changes sharpness. `engine.GameView` does the fitting for both the editor's Game Preview and the standalone player, and works it out again only when the window is resized.

---

## 4. File-by-file implementation order (current state)

### STEP 1 — `src/userScripts/TriggerZone.java` ✅ DONE
Smallest primitive; everything else depends on it.
- `public float radius = 40f; public String zoneId = ""; public String action = "pickup"; public boolean active = true;`
- **Server/standalone authority** in `FixedUpdate` (EnemyAI player-discovery pattern).
- On overlap → `p.SendMessage("OnTrigger", zoneId)`.
- **Manager forward:** `public String notifyManagerObject = "";` — when non-empty, the zone ALSO
  sends `mgr.SendMessage("OnZoneTrigger", zoneId, p)` so a named manager (e.g. `"RespawnManager"`,
  `"ExtractionManager"`, `"NukeManager"`) receives the exact triggering player. This is the
  primary wiring mechanism across the whole mode.
- `active` is synced so clients hide the highlight.

### STEP 2 — `src/userScripts/LootDrop.java` ✅ DONE
Server-authoritative loot building (Pattern B for the `looted` flag).
- TriggerZone `notifyManagerObject` → `OnZoneTrigger(zoneId, player)` → grants
  `itemId × quantity` to `player.GetComponent(InventorySystem)` once, then `looted = true` (synced).
- Location identity preserved: Pharmacy/MedTent → `medicine`, Armory → `ammo`, Warehouse → `food`,
  FuelDepot → `battery` (each building gives ONE resource — strategic planning stays intact).

### STEP 3 — `src/userScripts/InventorySystem.java` ✅ DONE
Pattern B component on the **player template** so `RemotePlayerFactory.cloneLocalComponents`
copies it to remote representations.
- `public int capacity = 6;` + `items[]` / `quantities[]` (custom-synced, empty slot = `""`).
- API: `canAdd`, `add`, `remove`, `countOf`, `clear` (death penalty), `SendMessage("AddItem", ...)` wrapper.

### STEP 4 — `src/userScripts/NightManager.java` ✅ DONE
The phase machine + horde manager (Pattern A). Pre-placed manager `netId = 1000`, synced.
- **Phases:** `DAY → WARNING → NIGHT → RECOVERY → (next DAY…)`. Constants `PHASE_DAY/WARNING/NIGHT/RECOVERY`
  (0–3) mirrored in the HUD. Configurable `dayLength / warningLength / nightLength / recoveryLength`
  (scene JSON shrinks them for playtests).
- **Spawn pool design (no new network code):** the scene pre-places `ZombiePool_01..50` off-map
  (`x=-9999`) each with `NetworkIdentity (netId 1001..1050)` + `EnemyAI` + `HealthSystem` +
  `NetworkTransform`. On `startNight()` the server revives and repositions pool zombies at random
  `ZombieSpawn_*` points; dead zombies are swept back to the hidden corner each night tick.
- **Escalation:** `waveBudget = 20 + currentNight * 10`; `fuelPerNight` / `ammoPerNight` are
  consumed from manager-level `fuelLeft` / `ammoLeft` (clients read them for the HUD).
- **Dawn respawns:** at dawn it calls `RespawnManager.onDawn()` so spirits auto-return without item
  cost (design: "dead players return at dawn, they lose carried equipment").
- Calls `EnemyAI.clearAll()` each night so stale flow-fields/registries don't leak across scenes.

### STEP 5 — `src/userScripts/DayNightCycle.java` ✅ DONE
Client-local visual driver (`syncOverrides: false`). Reads `NightManager.phase/timeLeft` and maps to
`LightSystem.setAmbientLevel(...)` — full daylight, sunset gradient, near-pitch-black night, dawn gradient.

### STEP 6 — `src/userScripts/EnemyAI.java` ✅ DONE (shared with every pool zombie)
Server-authoritative zombie AI (Pattern A). See sections 1–3.
- Shared `FlowField` chase — O(1) per enemy, O(grid) total; recomputed on a timer or when any
  player changes grid cell. `clearAll()` resets the static registry on scene reload.
- State machine IDLE → WANDER → CHASE; public `aiState` auto-synced so remote clients render CHASE/RED etc.
- Separation via static `allZombies` list; movement through `CollisionSystem.moveAndCollide`.
- Contact damage via `CollisionSystem.getOverlapping(parent)` → `p.SendMessage("TakeDamage", contactDamage)`.
- **Variants are pure scene-JSON stat-diffs** (speed/detection/damage/health/color) — no new AI class:
  walker (yellow), runner (orange), brute (red), spitter (magenta, long detection).

### STEP 7 — `src/userScripts/HealthSystem.java` ✅ DONE
Pattern B. `writeSyncData/readSyncData` transmit only `currentHealth` + `isDead`.
- `TakeDamage(int)` (invincibility frames + `OnDeath`), `Heal(int)`, `Revive()` (pool reset),
  `isAlive()`, `isDead` polled by `RespawnManager` (its death callback is private).

### STEP 8 — `src/userScripts/UpgradePoint.java` ✅ DONE
Fixed base upgrade (Pattern A for `repaired`). TriggerZone of action `"upgrade"` →
`OnZoneTrigger(zoneId, player)` → validate `InventorySystem` has `costMaterials` (and `costMedicine`/`costFood` if set),
consume them, set `repaired = true` (synced → all clients see the visual state).

### STEP 9 — `src/userScripts/RespawnManager.java` ✅ DONE (Mechanic N2 — Devil sacrifice)
Pre-placed manager `netId = 1100`, synced. Polls `HealthSystem.isDead` on every `ClientPlayer_*`.
- **Spirits:** on death the player's inventory is cleared (`inv.clear()` — death penalty) and they
  are marked a spirit. **No auto-respawn timer.**
- **Altar sacrifice:** the `altar_zone` TriggerZone forwards `OnZoneTrigger("altar", player)` to the
  manager. A living player (or the spirit's body) with enough items pays
  `sacrificeCostMedicine` + `sacrificeCostFood`, the oldest spirit is revived at full health
  and teleported to `spawnX/spawnY`.
- **Dawn fallback:** `onDawn()` (called by NightManager) auto-revives spirits with no item cost
  when `respawnAtDawn = true` — early deaths never create permanent spectators.
- **Permanent death:** when `permanentDeath = true` (set by `ExtractionManager` on first board and
  by the military-base scene JSON), no respawn path exists.

### STEP 10 — `src/userScripts/StoryManager.java` ✅ DONE
Pre-placed synced manager. `questStage` / `activeObjective` auto-synced → HUD renders the objective.
- Stage list (the flare discovery chain): `0 Find the radio → 1 Reach the crashed team → 2 Light the flare → 3 Call for extraction`.
- `zoneRadio` / `zoneCrashedTeam` / `zoneFlare` map story TriggerZones to stages.
- **Stage 3 flips `ExtractionManager.extractionActive = true`** — the helipad opens only after the flare chain.

### STEP 11 — `src/userScripts/ExtractionManager.java` ✅ DONE
Pre-placed synced manager. Helipad TriggerZone forwards `OnZoneTrigger("helipad", player)`.
- **One-at-a-time boarding:** `boardSeconds` per player; while boarding they cannot fight (HUD shows
  `boardingName` + countdown). Death interrupts boarding. Oldest non-boarder boards first.
- **Threshold:** win requires `ceil(totalPlayers * extractionThreshold)` (default 0.5) boarded.
  On threshold `OnExtractionComplete("win")` fires; `onExtractionFailed()` fires loss.
- **Permanent death** flips `RespawnManager.permanentDeath = true` on first board.

### STEP 12 — `src/userScripts/SurvivalExitPad.java` ✅ DONE
Story-gated transition to the military base. TriggerZone `exit_pad` → only loads
`scenes/militarybase_scene.json` once `StoryManager.questStage >= requiredStage` (3).
Honors an attached `SceneSwitcher.targetScenePath`; otherwise loads `targetScenePath` directly via
`Scene.loadScene` + `EngineContext.initialize` (server-authoritative).

### STEP 13 — `src/userScripts/NukeManager.java` ✅ DONE (Mechanic N1 — launch codes + final stand)
Pre-placed military-base manager, synced.
- **Launch codes:** 3 loot-table TriggerZones (`loot_code_a/b/c`) forward to the manager;
  `registerCode` advances `launchCodeStage` **forward-only** (1 → 2 → 3). At 3 → `codesFound = true`
  so the failsafe is *available* (not yet used).
- **Final wave:** `startFinalWave()` (called by the military-base scene via `autoStartFinalWave`)
  starts the survival timer `finalWaveTimeLeft`; surviving it fires `OnFullVictory`.
- **Pyrrhic path:** `armFailsafe()` + `detonate()` → `OnPyrrhic` (denial ending, never "GG").
- **Total defeat:** `onTotalDefeat()` (codes never found / nobody detonates) → `OnTotalDefeat`.
- While the countdown spools, `waveBudget` escalates toward `maxWave` via `bonusWavePerSecond`
  (horde swells as the missile arms).

### STEP 14 — `scenes/survival_scene.json` + `scenes/militarybase_scene.json` ✅ DONE
Both authored by hand. Scene files are gitignored, so these two are not in the repository. Object set:
```
survival_scene (80 GOs):
  Player template      → PlayerController (client-local), InventorySystem, HealthSystem,
                         UIColliderComponent, CameraFollowComponent, LightComponent, NetworkIdentity(netId 0, local)
  Tilemaps             → TilemapComponent "survival.json"
  NightManager         → netId 1000, synced + DayNightCycle (client-local)
  RespawnManager       → netId 1100, synced (altar)
  StoryManager         → netId 1101, synced
  ExtractionManager    → netId 1102, synced
  SurvivalExitPad      → netId 1103, synced
  UpgradePoint ×6      → netIds 1201..1206 (north/south/east/west/ne/sw)
  Loot buildings ×5    → netIds 1301..1305 (Pharmacy/Armory/Warehouse/MedTent/FuelDepot) + UILabel signs
  Story zones ×3       → radio / crashed_team / flare
  helipad / altar / exit_pad zones
  ZombieSpawn_1..4, ZombiePool_01..50 → netIds 1001..1050 (4 variants), off-map hidden
  SafeZone_Sign, Altar_Sign, HUD (SurvivalHUDScript, client-local)

militarybase_scene (68 GOs):
  Same managers, NukeManager (netId 1100), StoryManager starts stage 3,
  RespawnManager permanentDeath=true, respawnAtDawn=false,
  CodeRoom_A/B/C (netIds 1301..1303) → loot_code_a/b/c,
  helipad/altar/flare zones, ZombieSpawn_1..4, ZombiePool_01..50 (harder stat diffs),
  Nuke_Sign + HUD
```

### STEP 15 — Later additions and remaining work

**Built:**

- **Daytime risk:** sparse walkers rove the map by day, and dormant zombies wake when a player comes close (`NightManager`).
- **Night escalation:** spawns move closer each night, and runners, brutes and spitters unlock on set nights.
- **Hunting outside at night:** the horde comes for players away from the base.
- **Flare:** lighting it at night starts the largest horde, with a countdown.
- **Exit gate:** `SurvivalExitPad` checks the extraction threshold, and too few boarded players means the loss ending.
- **Detonator:** `NukeManager` reacts to a TriggerZone with `detonatorZoneId`.
- **Spitters** attack from range (`rangedDamage`, `attackRange` on `EnemyAI`).
- **Upgrades** open gates, turn on floodlights, refill ammo and fuel and hurt zombies, and wear out over the nights.
- **Materials** are the fifth resource, spent at `UpgradePoint`s.
- **Noise:** gunfire draws nearby zombies.

**Still to do:**

1. **Base-breached detection** — nothing calls `NukeManager.onBaseBreached()` yet, so a team that dies in the final wave gets no ending.
2. **Endgame polish** — helicopter complications, a staged final wave instead of one timer, and extracted players carried over as defenders of the military base.

---

## 5. Scene JSON wiring reference

`NetworkIdentity.syncOverrides` is the **only** place you configure per-component authority:

```json
{
  "className": "engine.net.NetworkIdentity",
  "data": {
    "netId": 1000,
    "isLocalPlayer": false,
    "syncOverrides": {
      "userScripts.NightManager": true,
      "userScripts.DayNightCycle": false,
      "userScripts.EnemyAI": true,
      "userScripts.HealthSystem": true,
      "userScripts.PlayerController": false,
      "userScripts.SurvivalHUDScript": false
    }
  }
}
```

- `true` (or absent) = server-authoritative → runs on the server headless tick; kept on clients
  as remote proxies (`NetworkIdentity.shouldSkipOnClient` skips their lifecycle).
- `false` = client-local → **stripped from the server** at load (`stripClientLocalComponents`),
  runs only on the local machine.
- Scripts must be declared as `"className": "userScripts.<ClassName>"` and exist in `src/userScripts/`
  so `ScriptCompiler` (runtime `javax.tools`) can load them.

### Pool zombie wiring (the spawn-pool pattern)

```
ZombiePool_01  (x=-9999, y=-9999)
  NetworkIdentity   { netId: 1001, syncOverrides: {
      "userScripts.EnemyAI": true, "userScripts.HealthSystem": true,
      "components.UIShapeComponent": false, "components.UIColliderComponent": true } }
  EnemyAI           { wanderSpeed, chaseSpeed, detectionRange, contactDamage, ... }
  HealthSystem      { maxHealth, currentHealth }
  NetworkTransform  { tickRate: 20, maxHistorySize: 10 }
  UIShapeComponent  { hexColor per variant }
  UIColliderComponent
```
NightManager (server) teleports them into the map at night-start; `WORLD_SNAPSHOT` propagates
positions, `COMPONENT_STATE_BATCH` propagates `HealthSystem` + `EnemyAI.aiState`.

---

## 6. Test discipline (run `./test.sh`, NOT `./build.sh`)

Tests live in `src/testScripts/TestUserScripts.java`. All currently ✅ DONE and passing.

| Test | What it verifies |
|---|---|
| `testTriggerZone_Overlap` | zone fires `OnTrigger` within radius, not outside |
| `testInventory_Capacity` | cannot exceed `capacity` |
| `testInventory_SyncRoundTrip` | `writeSyncData` → fresh `PacketBuffer` → `readSyncData` reproduces items/quantities |
| `testNightManager_Phases` | day→night→day transitions and budget escalation |
| `testRespawn_Flow` | player `isDead` → timer → reposition + heal |
| `testUpgradePoint_Consumes` | materials removed from inventory, `repaired=true` |
| `testStoryManager_Stages` | questStage advances through objectives |
| `testExtraction_OneAtATime` | second player waits for first |
| `testLootDrop_GrantsOnce` | loot building grants `itemId × quantity` exactly once |
| `testNukeManager_CodesAndCountdown` | code zones advance `launchCodeStage`, countdown ticks, waveBudget escalates |
| `testSurvivalExitPad_StoryGate` | exit pad locked until StoryManager stage 3 |

Network round-trip harness pattern (used by `TestUserScripts`):
```java
ClientNetworkManager client = new ClientNetworkManager();
EngineContext.setClientNetwork(client);
// ... run sceneUpdater ...
// assert server state → buffered COMPONENT_STATE decodes to expected fields
```

---

## 7. Milestones

1. **M1** — TriggerZone + LootDrop + InventorySystem + tests. ✅ DONE
2. **M2** — NightManager + spawn pool scene (50 zombies, 4 variants) + tests. ✅ DONE
3. **M3** — UpgradePoint + RespawnManager (Devil sacrifice altar) + tests. ✅ DONE
4. **M4** — StoryManager (flare chain) + ExtractionManager + SurvivalExitPad + tests. ✅ DONE
5. **M5** — `survival_scene.json` complete + `PerformanceBenchmark` sanity (horde ≤ 200). ✅ DONE
6. **M6** — `militarybase_scene.json` + NukeManager (launch codes / final wave) + tests. ✅ DONE

Later milestones (see STEP 15 above):

7. **M7** — Daytime spawns (sparse walkers + dormant building zombies) + night escalation
   hook (per-night spawn distance + type budget). ✅ DONE
8. **M8** — Outside-at-night hunting (density spike on exposed players). ✅ DONE
9. **M9** — Wire the endings (flare→horde+countdown, 50% threshold gates military base vs
   operational loss, detonator zone). ✅ DONE except base-breached detection
10. **M10** — Spitter ranged attack + upgrade gameplay effects (gate/floodlights/ammo station). ✅ DONE
11. **M11** — 5th resource type (`materials`) + hardware store + noise/alert (gunfire aggro). ✅ DONE
12. **M12** — Endgame polish (helicopter complications, staged final wave, defender carry-over). ⬜ TODO

Run `./test.sh` after each milestone, and `PerformanceBenchmark` before committing to horde
counts above ~200 (the shared `FlowField` is O(1)/zombie, but verify).

---

## 8. Key files to reference while implementing

| Need | Open |
|---|---|
| Server-authoritative script shape | `src/userScripts/EnemyAI.java` |
| Client-local input script | `src/userScripts/PlayerController.java` (reads `InputManager`, `moveAndCollide`) |
| Custom sync override pattern | `src/userScripts/HealthSystem.java`, `src/userScripts/InventorySystem.java` |
| Sync-flag / remote-proxy decision | `src/engine/net/NetworkIdentity.java` (`syncOverrides`, `shouldSkipOnClient`, `isComponentSynced`) |
| Snapshot interpolation | `src/engine/net/NetworkTransform.java` |
| Wire format | `src/engine/net/PacketBuffer.java` (packet types, `COMPONENT_STATE_BATCH`) |
| Auto field serialization | `src/engine/net/SyncSerializer.java` |
| Manager broadcast path | `src/engine/net/ServerNetworkManager.java` (`serverTick` step 6) |
| Client application path | `src/engine/net/ClientNetworkManager.java` (`applyComponentStatesToScene`, `applySnapshotsToScene`) |
| Player authority model | `ServerNetworkManager.applyClientInputs()` — clients send their position, and `MovementValidator` limits each move to the maximum speed |
| Remote player clone behavior | `src/engine/net/RemotePlayerFactory.java` (clones InventorySystem/UI to remotes, per-netId colors) |
| Collision / overlap API | `CollisionSystem.moveAndCollide`, `getOverlapping` (`EnemyAI.FixedUpdate`) |
| Message dispatch | `GameObject.SendMessage(String, Object...)` (used by EnemyAI → `TakeDamage`, TriggerZone → `OnZoneTrigger`) |