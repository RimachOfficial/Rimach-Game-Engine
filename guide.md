# Day-Night Zombie Survival — Implementation Guide

This guide contains every technical step needed to build the survival game on the existing engine.
It assumes zero engine-core changes — everything below is `userScripts/` + `scenes/` + `src/testScripts/` work.

---

## 1. How the network pipeline works (mental model)

```
SERVER (headless, 20 Hz tick)                        CLIENT (60 FPS)
──────────────────────────────                       ─────────────────────────────
ServerNetworkManager.serverTick():
  1. removeTimedOutClients(scene)
  2. processPendingSpawns(scene)      ── JOIN_ACK ──▶ assignedNetId
  3. applyClientInputs(scene)   ◀──── CLIENT_INPUT ── sendClientInput(x,y,keyMask,...)
  4. sceneUpdater.run()  ← runs ALL synced scripts
     (EnemyAI, NightManager, HealthSystem...)
  5. broadcast WORLD_SNAPSHOT  ─────▶ positions (netId,x,y) via NetworkTransform lerp
  6. broadcast COMPONENT_STATE_BATCH ─▶ writeSyncData() fields via readSyncData()
  7. broadcast GLOBAL_STATE (day/night float) ─▶ ClientNetworkManager.getServerDayNightTime()
```

- **Synced script** (`syncOverrides: true`, default): runs on **server**, skipped on **client**
  (become remote proxies via `NetworkIdentity.shouldSkipOnClient`). State flows server→client
  via `COMPONENT_STATE` → `readSyncData()`.
- **Client-local script** (`syncOverrides: false`): stripped from server at load time
  (`stripClientLocalComponents`), runs only on the local machine (HUD, input, visuals).
- **Warm-up behavior for every synced script** (copy from `EnemyAI.FixedUpdate`):
  ```java
  engine.CollisionSystem cs = EngineContext.getCollisionSystem();
  if (cs != null) cs.moveAndCollide(parent, dx, dy);
  ```
  Never reference `InputManager` inside a synced script — input only exists on clients.

---

## 2. Golden rules for new scripts

| Rule | Why |
|---|---|
| All physics/overlap queries go in `FixedUpdate()` | Engine guarantees EarlyUpdate(co colliders) → FixedUpdate(move+overlap) → Update(reactions) |
| Player discovery uses `EngineContext.getServerNetwork() != null` → scan `ClientPlayer_*`; else `GameObject.Find(playerObjectName)` | Exact `EnemyAI` pattern |
| `public` non-transient fields of `int/float/double/boolean/long/short/byte/String/Color/int[]/float[]/boolean[]` auto-sync | `SyncSerializer` handles them — mark runtime-only state `transient` |
| Runtime-changing state that must reach clients → custom `writeSyncData/readSyncData` | `HealthSystem` pattern |
| Managers/spawners are **pre-placed in the scene JSON** with `netId >= 1000` + `syncOverrides: { "<Class>": true }` | So they exist on both server and client from load |
| Never hardcode `userScripts.*` class references in engine code | Use `EngineContext.getServerSideComponentFactory()` / reflection (see `ServerNetworkManager` debug block) |

---

## 3. The three sync patterns (copy these exactly)

### Pattern A — server-authoritative gameplay script (EnemyAI style)
Attached to a pre-assigned GameObject (`netId >= THRESHOLD_PREASSIGNED` = 1000).
```java
public class NightManager implements ScriptObject {
    public int nightLength = 120;      // auto-synced (primitive)
    public int waveBudget = 20;        // auto-synced
    public int currentNight = 1;       // auto-synced → clients render "Night X"

    private transient float phaseTimer = 0f;
    private transient boolean isNight = false;

    @Override public void FixedUpdate(GameObject parent) {
        boolean server = EngineContext.getServerNetwork() != null;
        if (server) {
            phaseTimer += EngineContext.getDeltaSec();
            // ... spawn logic, consume fuel/ammo hooks ...
        }
        // Render() reads currentNight on client from synced field
    }
    @Override public int getExecutionOrder() { return -10; } // before EnemyAI so spawns exist
}
```

### Pattern B — runtime-only state via custom sync (HealthSystem style)
```java
public class InventorySystem implements ScriptObject {
    public int capacity = 6;              // inspector constant — NOT in custom sync
    public String[] items = new String[6]; // complex → needs custom sync
    public int[] quantities = new int[6];

    // transient runtime helpers
    private transient int ownerNetId;

    @Override public void writeSyncData(engine.net.PacketBuffer buf) {
        // NOTE: do NOT call super here if you want full control.
        // HealthSystem writes only runtime fields so inspector constants
        // are never overwritten by COMPONENT_STATE packets.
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
    @Override public int getExecutionOrder() { return -6; }
    @Override public int getRenderOrder() { return 20; } // HUD on top
}
```
> ⚠️ `"".equals` for empty slots — `readString()` returns `""`, never `null`.

### Pattern C — global broadcast (day/night style)
Only day/night time has a dedicated `GLOBAL_STATE` slot. **Do not extend the packet format.**
For other global signals (wave number, fuel level), use **Pattern A** (a synced manager
GameObject). Clients read it like this:
```java
// client-local HUD script
NightManager nm = GameObject.Find("NightManager").GetComponent(NightManager.class);
if (nm != null) g2.drawString("Night " + nm.currentNight, 10, 10);
```

---

## 4. File-by-file implementation order

### STEP 1 — `src/userScripts/TriggerZone.java` (new) ✅ DONE
Smallest primitive; everything else depends on it.
- `public float radius = 40f; public String zoneId = ""; public String action = "pickup"; public boolean active = true;`
- Run on **server** (`syncOverrides: true`) so pickups are validated server-side.
- `FixedUpdate`: gather players (server: `ClientPlayer_*`; standalone: `GameObject.Find`) →
  compute `MathUtils.distance(parent, p)` → if `< radius && active` → `p.SendMessage("OnTrigger", zoneId)`.
- Client-local counterpart reads `active` (synced) to show/disable the zone highlight.
- **Test** in `TestUserScripts`: place zone + fake player GameObject, tick once, assert
  `OnTrigger` message received; move player out, assert no message.

### STEP 2 — `src/userScripts/InventorySystem.java` (new) ✅ DONE
Attach to the **player template GameObject** in `survival_scene.json` (so
`RemotePlayerFactory.cloneLocalComponents` clones it to remote representations).
- Fields as in Pattern B above. `public String[] items; public int[] quantities; public int capacity = 6;`
- API: `public boolean canAdd(String itemId)`, `public boolean add(String itemId, int qty)`,
  `public boolean remove(String itemId, int qty)`, `public int countOf(String itemId)`.
- `SendMessage("AddItem", ...)` wrapper for TriggerZone integration.
- **Server-authoritative**: on the server, pickups are validated in the zone/manager script
  (server knows player position and synced inventory). Client `readSyncData` just reflects it.

### STEP 3 — `src/userScripts/NightManager.java` (new) ✅ DONE
Pre-placed manager GameObject `netId = 1000`, `syncOverrides: { "userScripts.NightManager": true }`.
- `public int nightLength = 120; public int dayLength = 60; public int waveBudget = 20;
  public int currentNight = 1; public boolean isNight = false; public float timeLeft = 0f;`
- **Spawn pool design (no new network code)** — this is the critical architectural choice:
  - In the scene JSON, pre-place `ZombiePool_01` … `ZombiePool_50` as **inactive hidden
    GameObjects** at an off-map corner (e.g. `x=-9999`), each with:
    - `NetworkIdentity { netId: 1001..1050, syncOverrides: { "userScripts.EnemyAI": true, "userScripts.HealthSystem": true } }`
    - `EnemyAI` configured per variant (speed/detection/damage), `HealthSystem` maxHealth
  - `NightManager` (server) on night start: for each pooled zombie, pick a spawn point and
    `go.setGameObject_XPos(...); go.setGameObject_YPos(...)` — position is broadcast by
    `WORLD_SNAPSHOT`, state by `COMPONENT_STATE`. **Zombies just "appear" where the server placed them.**
  - On death (`HealthSystem.isDead`), NightManager resets the zombie to the hidden corner.
- `FixedUpdate` (server branch): phase timer → day↔night transitions → per-night budget
  escalation (`waveBudget = 20 + currentNight * 10`) → "fuel/ammo" consumption hooks
  (subtract from a manager-level `int fuelLeft` field that the client HUD reads).
- Render: optional debug overlay of timeLeft / currentNight.

### STEP 4 — `src/userScripts/UpgradePoint.java` (new) ✅ DONE
- `public int costMedicine = 2; public int costFood = 2; public boolean repaired = false;
  public String upgradeId = "";`
- `TriggerZone` of action `"upgrade"` → on trigger, server-side `InventorySystem.remove(...)`,
  set `repaired = true` (synced → all clients see the visual change + gate opens).
- Uses `SendMessage` to player: read player's `InventorySystem` via `GetComponent`.
- **Test**: give fake player inventory with items, trigger zone, assert items removed + repaired=true.

### STEP 5 — `src/userScripts/RespawnManager.java` (new) ✅ DONE
- Pre-placed manager (`netId = 1100`, synced). Server-side only logic.
- Death detection: **poll `HealthSystem.isDead` on every `ClientPlayer_*` each FixedUpdate**
  (works with existing code — `HealthSystem.OnDeath()` is `private` and emits no event).
- On death: set `respawnTimer[N] = 5.0f`, mark player "spirit" state.
- `public int respawnDelay = 5; public boolean sacrificeActive = false;`
- Devil-sacrifice interaction: TriggerZone at altar → if `sacrificeActive` and any alive player
  interacts, consume `HealthSystem.TakeDamage(999)` on the *sacrificer* to fully heal all others
  (or per your design doc — this is the hook point).
- After timer: `go.setGameObject_XPos(spawnX); go.setGameObject_YPos(spawnY);`
  `SendMessage("Heal", maxHealth)` → server repositions, snapshot does the rest.

### STEP 6 — `src/userScripts/StoryManager.java` (new) ✅ DONE
- `public int questStage = 0; public String activeObjective = "Find the radio";`
  Both synced → client HUD shows `activeObjective`.
- Stage list: 0 Radio → 1 Crashed team → 2 Flare lit → 3 Extraction call.
- Progress via `SendMessage("SetQuestStage", n)` from trigger zones / item pickups.
- **Test**: tick through all stages, assert objective string changes.

### STEP 7 — `src/userScripts/ExtractionManager.java` (new) ✅ DONE
- `public boolean extractionActive = false; public int boardedCount = 0; public int totalPlayers = 1;`
- TriggerZone at helipad, action `"extract"` — one-at-a-time: oldest board timer first.
- On board: mark player as extracted (`SendMessage("OnExtracted")`), move player off-map,
  `boardedCount++`. When `boardedCount == totalPlayers` → `SendMessage("OnWin")`.
- Tied into StoryManager stage 4.

### STEP 8 — `scenes/survival_scene.json` (new) ✅ DONE
Authored via `scenes/survival_scene.json` (copy of `DEMO_MP_scene.json` wiring, extended to the full survival map). 80 GameObjects:
Required object set:
```
SafeZone (base)          → UpgradePoint ×6, InventorySystem on Player template
Loot buildings ×5        → TriggerZone ×N + UILabel signs ("Pharmacy — Medicine")
ZombiePool_01..50        → off-map hidden, netId 1001..1050 (4 variants)
NightManager             → netId 1000, synced
RespawnManager           → netId 1100, synced (+ altar TriggerZone)
StoryManager             → synced
ExtractionManager        → synced (+ helipad TriggerZone)
Player template          → PlayerController (client-local? see note), InventorySystem,
                           UIColliderComponent, HealthSystem, CameraFollowComponent
```
> Player template note: in `DEMO_MP_scene.json`, the local player keeps
> `NetworkIdentity.isLocalPlayer = true`. Keep `PlayerController` client-local
> (`syncOverrides: { "userScripts.PlayerController": false }`) — server drives
> `ClientPlayer_N` positions from trusted client input instead.

Plus supporting script `src/userScripts/LootDrop.java` (server-authoritative loot building:
TriggerZone `notifyManagerObject` → `OnZoneTrigger(zoneId, player)` → grants `itemId × quantity`
to the triggering player's `InventorySystem` once, then `looted = true`).
Story→extraction gate: `StoryManager.SetQuestStage(3)` now flips
`ExtractionManager.extractionActive = true` (search the scene for the manager GO).

### STEP 9 — Second map: `scenes/militarybase_scene.json` + `NukeManager.java` ✅ DONE
- `SurvivalExitPad` (new `src/userScripts/SurvivalExitPad.java`): a pad TriggerZone that only
  loads `scenes/militarybase_scene.json` once `StoryManager.questStage >= requiredStage` (3).
  Honors an attached `SceneSwitcher.targetScenePath` if present; otherwise loads
  `targetScenePath` directly (server-authoritative — same `Scene.loadScene` + `EngineContext.initialize`
  mechanism as `SceneSwitcher.loadNextScene()`).
- `NukeManager` (new `src/userScripts/NukeManager.java`):
  `public boolean codesFound = false; public float launchTimer = 0f; public int launchCodeStage = 0;`
  - Launch codes hidden: 3 loot-table TriggerZones (`loot_code_a/b/c`, `notifyManagerObject: "NukeManager"`)
    set `launchCodeStage = 1..3` (forward-only).
  - Final defense: `launchTimer` countdown (server) with escalating `waveBudget` hook
    (`bonusWavePerSecond` added to `NightManager.waveBudget` while the missile spools, capped at `maxWave`).
  - On expiry fires `OnLaunch` + `OnWin` via `SendMessage`.
- The military-base scene re-uses the same `ZombiePool_*` pattern (50 pool zombies, netIds 1001..1050)
  with higher-tier variants (veteran walker / veteran runner / heavy brute / elite spitter).
- Scene: `scenes/militarybase_scene.json` (68 GameObjects). Story starts at stage 3
  ("Call for extraction") since the player arrives post-survival; `ExtractionManager` and
  `NukeManager` are active.

---

## 5. Scene JSON wiring reference

`NetworkIdentity.syncOverrides` is the **only** place you configure per-component authority:
```json
{
  "script": "engine.net.NetworkIdentity",
  "fields": {
    "netId": 1000,
    "isLocalPlayer": false,
    "showDebug": false,
    "syncOverrides": {
      "userScripts.NightManager": true,
      "userScripts.EnemyAI": true,
      "userScripts.HealthSystem": true,
      "userScripts.PlayerController": false
    }
  }
}
```
- `true` (or absent) = server-authoritative → runs on server, remote-proxy on clients.
- `false` = client-local → stripped from server, runs on clients only.
- Scripts must be attached in the JSON as `"script": "userScripts.<ClassName>"` and exist in
  `src/userScripts/` so `ScriptCompiler` (runtime `javax.tools`) can load them.

---

## 6. Test discipline (run `./test.sh`, NOT `./build.sh`)

Add tests to `src/testScripts/TestUserScripts.java` (already imports your scripts). All 11 tests below are ✅ DONE and passing (`./test.sh` → 1154/1154).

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
// server side
ClientNetworkManager client = new ClientNetworkManager(); // or a fake
EngineContext.setClientNetwork(client);
// ... run sceneUpdater ...
// assert server state → buffered COMPONENT_STATE decodes to expected fields
```

---

## 7. Milestones (verify each with `./test.sh` before moving on)

1. **M1** — TriggerZone + InventorySystem + tests. ✅ DONE
2. **M2** — NightManager + spawn pool scene + 4 EnemyAI variants + tests.
   ✅ DONE — 50 pool zombies (4 variants: walker/runner/brute/spitter) live in `survival_scene.json`.
3. **M3** — UpgradePoint + Respawn + sacrifice + tests. ✅ DONE
4. **M4** — StoryManager + Extraction + tests. ✅ DONE
5. **M5** — `survival_scene.json` complete + `PerformanceBenchmark` sanity (horde ≤ 200). ✅ DONE
6. **M6** — military base scene + NukeManager + tests. ✅ DONE

Run `./test.sh` after each milestone, and `PerformanceBenchmark` before committing to
horde counts above ~200 (existing `FlowField` is O(1)/zombie so the risk is cheap, but verify).

---

## 8. Key files to reference while implementing

| Need | Open |
|---|---|
| Server-authoritative script shape | `src/userScripts/EnemyAI.java` |
| Custom sync override pattern | `src/userScripts/HealthSystem.java` (writeSyncData/readSyncData) |
| Global-state client read | `src/userScripts/DayNightCycle.java` + `ClientNetworkManager.getServerDayNightTime()` |
| Collision / overlap API | `CollisionSystem.moveAndCollide`, `getOverlapping` (`EnemyAI.FixedUpdate`) |
| Manager broadcast path | `ServerNetworkManager.serverTick()` step 6 (`COMPONENT_STATE_BATCH`) |
| Client application path | `ClientNetworkManager.applyComponentStates()` → `readSyncData()` |
| Player authority model | `ServerNetworkManager.applyClientInputs()` (trusted client) |
| Remote player clone behavior | `RemotePlayerFactory.cloneLocalComponents()` (copies InventorySystem/UI to remotes) |
| Message dispatch | `GameObject.SendMessage(String, Object)` (used by EnemyAI → `TakeDamage`) |