# Rimach Engine — Networking Layer Analysis Report

**Author:** AI Architecture Audit  
**Scope:** `src/engine/net/` (6 files) + `GameObject`, `Scene`, `ScriptObject`, `GameConfig`, `EngineContext`  
**Protocol:** UDP, fixed-rate 20 Hz tick  
**Index:** 3,904 nodes, 15,675 edges in codebase-memory graph

> **STATUS UPDATE — Phase 1 Fixes Applied**
>
> The Phase 1 fixes from [FIXES.md](FIXES.md) have been **applied and verified**:
> - **BUG #1 (CRITICAL)** — Resolved: `SyncSerializer.skipValue()` int/float fallthrough fixed.
> - **BUG #2 (HIGH)** — Resolved: `GetGameObjects()` → `getAllGameObjectsFlat()` in all 4 server locations.
> - **BUG #3 (HIGH)** — Resolved: component states now batched into a single `COMPONENT_STATE_BATCH` datagram per tick.
> - **BUG #6 (MEDIUM)** — Resolved: snapshot tick sequence added; clients reject out-of-order packets (FIXES.md Fix #4).
>
> Fixed since: **BUG #7** (`NetworkTransform` works out the segment duration again for each segment). The server now also limits client movement to the maximum player speed (`MovementValidator`), so the "trusted client movement" findings below no longer apply.
>
> **Still open:** BUG #4 (client component-state O(N) scan), BUG #5 (int positions; the server keeps players' exact positions, other objects are still rounded), BUG #8 (`CopyOnWriteArrayList` lookup) — plus the other P2/P3 items in the §5 roadmap.
>
> Verification: compilation of 137 files , scene JSON validation , **1075 unit tests pass**. Wire format remains backward-compatible. This report is retained for historical/archival reference.
>
> See also the **[Rimach Engine Development Log](docs/Rimach%20Engine%20Development.md)** → Milestone 21 for the full bug-fix phase narrative.

---

## 1. Architecture Overview

### 1.1 Client-Server Model

The engine uses an **authoritative server + trusted-client movement** model over raw UDP:

```
 Client                        Server
 ──────                        ──────
   │                              │
   │   JOIN_REQ (0x01)            │
   │ ──────────────────────────>  │  assign netId
   │   JOIN_ACK (0x02)            │
   │ <──────────────────────────  │
   │                              │
   │   CLIENT_INPUT (0x03)        │
   │ ──────────────────────────>  │  trusted x/y set directly
   │                              │  on server-side GameObject
   │                              │
   │   WORLD_SNAPSHOT (0x04)      │
   │ <──────────────────────────  │  netId + x + y per entity
   │                              │
   │   COMPONENT_STATE (0x06)     │
   │ <──────────────────────────  │  field-level sync per component
   │                              │
   │   GLOBAL_STATE (0x05)        │
   │ <──────────────────────────  │  day/night time
```

### 1.2 Threading Model

| Thread | Role | Files |
|--------|------|-------|
| **Listener (daemon)** | `DatagramSocket.receive()` → decode → push to `ConcurrentLinkedQueue` | `ServerNetworkManager.listenerLoop()`, `ClientNetworkManager.listenerLoop()` |
| **Main game thread** | Drain queues → apply state → run physics → render | `ServerNetworkManager.serverTick()`, `ClientNetworkManager.applySnapshotsToScene()` |

All network classes are **not thread-safe** by design. Cross-thread communication uses `ConcurrentLinkedQueue` + `volatile`/`Atomic` fields. The listener thread **never touches** `Scene` or `GameObject` directly.

### 1.3 Data Flow

**Server tick** (one complete cycle at 20 Hz):
1. `removeTimedOutClients()` — drop stale connections
2. `processPendingSpawns()` — instantiate server-side player GameObjects
3. `applyClientInputs()` — drain `receivedInputs` → set position on matching GameObjects
4. `sceneUpdater.run()` — engine physics/AI/scripts
5. `gatherNetworkedObjects()` — collect entities with non-zero `netId`
6. `broadcastToAll(WORLD_SNAPSHOT)` — positions for all entities
7. `broadcastToAll(COMPONENT_STATE)` — once per synced component per entity
8. `broadcastToAll(GLOBAL_STATE)` — global time

**Client frame**:
1. `sendClientInput()` — current local player position + key/mouse state
2. `pollReceivedSnapshots()` / `applySnapshotEntries()` — drain snapshot queue → find matching GameObjects → push position into `NetworkTransform` (or spawn missing entities via `RemotePlayerFactory`)
3. `applyComponentStates()` — drain component state queue → reflect into remote proxies
4. `NetworkTransform.Update()` — lerp between buffered snapshots for smooth rendering

### 1.4 Remote Proxy Pattern

Server-authoritative components on **non-local** clients are **not removed**; they are kept as *remote proxies*. The `NetworkIdentity.shouldSkipOnClient()` method causes the game loop to skip their `Update/FixedUpdate/EarlyUpdate/LateUpdate`, but they remain on the GameObject to receive `COMPONENT_STATE` packets. This allows client-side visual components (SpriteComponent, ParticleEffectComponent) to coexist with server-driven state.

---

## 2. Critical Bugs

### BUG #1 (SEVERITY: CRITICAL) — `SyncSerializer.skipValue()` fallthrough for `TYPE_INT` / `TYPE_FLOAT`

**File:** `src/engine/net/SyncSerializer.java`, lines 337–344

```java
case TYPE_INT:
case TYPE_FLOAT:
    buf.readInt();
    buf.readFloat();
    break;
```

**Problem:** There is no `break` between `TYPE_INT` and `TYPE_FLOAT`. Both switch cases share one code block that reads **both** an `int` AND a `float` for every `TYPE_INT` or `TYPE_FLOAT` field. This means:
- An `int` field that can't be found by `findField()` will consume 8 bytes (int + float) instead of 4
- A `float` field that can't be found will also consume 8 bytes instead of 4
- This **desynchronizes the entire deserialization stream**, causing every subsequent field to read from the wrong offset

**Impact:** Corrupted field values on every component that has missing/renamed fields. In practice, any time a component is refactored (fields renamed or removed), *every other field after the first missing int/float* is read incorrectly. This can cause `IndexOutOfBoundsException`, nonsensical values, or silent data corruption.

**Fix:**
```java
case TYPE_INT:
    buf.readInt();
    break;
case TYPE_FLOAT:
    buf.readFloat();
    break;
```

---

### BUG #2 (SEVERITY: HIGH) — Server uses `GetGameObjects()` (roots only) in 3 critical locations

**`GetGameObjects()`** returns only root-level objects (direct children of `Scene`). **`getAllGameObjectsFlat()`** returns the full hierarchy recursively. The server uses the wrong method in:

#### 2a. `gatherNetworkedObjects()` — broadcast misses nested entities

**File:** `ServerNetworkManager.java`, line 297

```java
for (GameObject go : scene.GetGameObjects()) {  // ← roots ONLY
```

If a networked entity (e.g., an enemy or NPC) is a child of another GameObject, it is **invisible to the server's broadcast**. The entity won't be included in `WORLD_SNAPSHOT` packets, so clients won't see it move.

#### 2b. `removeTimedOutClients()` — server-side GameObject not cleaned up

**File:** `ServerNetworkManager.java`, line 162

```java
for (GameObject go : scene.GetGameObjects()) {  // ← roots ONLY
```

If the timed-out client's server-side GameObject is nested under a parent, it won't be found and removed. The stale GameObject persists indefinitely.

#### 2c. `stripUnsyncedComponentsFromScene()` — server-side stripping misses children

**File:** `ServerNetworkManager.java`, line 114

```java
for (GameObject go : scene.GetGameObjects()) {  // ← roots ONLY
```

Client-local components on child GameObjects won't be stripped. The server may attempt to execute visual/input scripts that need client infrastructure (Camera, InputManager) that doesn't exist on the headless server, causing `NullPointerException` or undefined behavior.

**Fix for all 3 locations:** Replace `scene.GetGameObjects()` with `scene.getAllGameObjectsFlat()`.

---

### BUG #3 (SEVERITY: HIGH) — `broadcastToAll()` called once per component state per entity

**File:** `ServerNetworkManager.java`, lines 552–570

```java
for (GameObject go : networkedObjects) {
    for (ScriptObject script : go.getGameObjectScripts()) {
        ...
        broadcastToAll(
            PacketBuffer.encodeComponentState(...),
            null);
    }
}
```

**Problem:** `broadcastToAll()` internally iterates **all clients** and sends a UDP datagram. If there are 10 entities each with 5 synced components and 4 clients, that's **200 UDP datagrams per tick** (10 × 5 × 4). Each datagram has ~40–250 bytes of payload but 20+ bytes of IP/UDP header overhead (≈50–80% overhead).

**Impact:** Becomes the dominant CPU cost at scale. UDP packet rate saturates the socket send buffer on the server, causing drops. At 10 clients × 20 entities × 3 components = 600 datagrams/tick × 20 Hz = 12,000 datagrams/sec — exceeds practical single-threaded UDP throughput.

**Fix:** Batch all component states into a single UDP packet per client:
```java
// Accumulate all component states, then send one packet per client
Map<InetSocketAddress, PacketBuffer> clientBatches = new HashMap<>();
for (ClientEntry client : clients) {
    PacketBuffer batch = new PacketBuffer(1024);
    batch.writeByte(WORLD_SNAPSHOT); // reuse snapshot envelope
    clientBatches.put(client.address, batch);
}

for (GameObject go : networkedObjects) {
    // ... serialize component states into each client's batch buffer
}
```

---

### BUG #4 (SEVERITY: MEDIUM) — `ClientNetworkManager.applyComponentStates()` uses O(N) scan per packet

**File:** `ClientNetworkManager.java`, lines 273–302

```java
public void applyComponentStates(Scene scene) {
    PacketBuffer.ComponentStateData cs;
    while ((cs = receivedComponentStates.poll()) != null) {
        for (GameObject go : scene.getAllGameObjectsFlat()) {  // O(N) scan per packet
```

**Problem:** Every `COMPONENT_STATE` packet triggers a full scan of all GameObjects. If there are 200 GameObjects and 20 component state packets arrive in one frame, that's **4,000 linear comparisons** per frame. The `netIdMap` is already built by `applySnapshotEntries()` but isn't reused here.

**Fix:** Reuse the netIdMap:
```java
public void applyComponentStates(Scene scene) {
    buildNetIdMap(scene);  // reuse existing method
    PacketBuffer.ComponentStateData cs;
    while ((cs = receivedComponentStates.poll()) != null) {
        GameObject go = netIdMap.get(cs.netId);
        if (go == null || !go.isActive()) continue;
        for (engine.ScriptObject script : go.getGameObjectScripts()) {
            if (script.getClass().getName().equals(cs.className)) {
                PacketBuffer fieldBuf = PacketBuffer.wrap(cs.fieldData);
                script.readSyncData(fieldBuf);
                break;
            }
        }
    }
}
```

---

### BUG #5 (SEVERITY: MEDIUM) — `int` position truncation causes jitter

**File:** `src/engine/GameObject.java`, line 23

```java
private int x, y;
```

**Problem:** All GameObject positions are stored as `int`. The server sends positions as `float` over the wire (from `PacketBuffer.encodeSnapshotEntity()` where x/y are `float`), but the snapshot is applied via `Math.round()`:

- `ServerNetworkManager.applyClientInputs()` at line 250: `go.setGameObject_XPos(Math.round(input.x))`
- `NetworkTransform.Update()` at lines 72–73: `parent.setGameObject_XPos(Math.round(last.x))`

With `tickRate = 20` and smooth client interpolation at 60 FPS, rounding to `int` means **sub-pixel movement is impossible**. Remote entities appear to "snap" between integer positions. At typical game speeds (200+ px/s), each frame moves 3.33 px — rounding error is 0.5 px worst-case = **15% jitter**.

**Fix:** Change `GameObject.x/y` to `float`:
```java
private float x, y;
```
And update all setter/getter method signatures accordingly.

---

### BUG #6 (SEVERITY: MEDIUM) — No packet sequence numbers (UDP out-of-order)

**Problem:** There are **no sequence numbers** on `WORLD_SNAPSHOT` or `COMPONENT_STATE` packets. If two snapshots arrive out of order, the client applies them in the order received, potentially overwriting newer state with older state.

**Scenario:**
1. Server sends snapshot A (tick=100, entity E at position 500)
2. Server sends snapshot B (tick=101, entity E at position 600)
3. Snapshot B arrives first at client → `NetworkTransform.pushSnapshot()` gets (600)
4. Snapshot A arrives second → `pushSnapshot()` gets (500) **overwrites the newer state**

**Fix:** Add a monotonic tick counter to each packet. In `NetworkTransform.pushSnapshot()`, discard entries with a timestamp <= the last applied timestamp:
```java
private long lastTimestamp = 0;

public void pushSnapshot(long tick, float x, float y) {
    if (tick <= lastTimestamp) return; // discard out-of-order
    lastTimestamp = tick;
    // ... existing logic
}
```

---

### BUG #7 (SEVERITY: LOW-MEDIUM) — `NetworkTransform.segmentDurationNs` freezes on first segment

**File:** `NetworkTransform.java`, lines 85–87

```java
if (segmentDurationNs == 0L) {
    long deltaNs = b.timestamp - a.timestamp;
    segmentDurationNs = Math.max(deltaNs, 1_000_000L);
}
```

**Problem:** `segmentDurationNs` is computed once from the first pair of snapshots' `nanoTime()` delta and is never updated for subsequent segments. If the server's effective tick rate changes (e.g., lag spike causes a longer interval between snapshots), the interpolation still uses the original segment duration → interpolation runs too fast or too slow.

**Fix:** Recompute `segmentDurationNs` from each new snapshot pair:
```java
// Pop 'a' and compute from the new 'b'
if (interpFraction >= 1.0f) {
    snapshotQueue.pollFirst();
    interpFraction = 0f;
    // Compute fresh segment duration from next pair
    if (snapshotQueue.size() >= 2) {
        var it = snapshotQueue.iterator();
        TransformSnapshot a = it.next();
        TransformSnapshot b = it.next();
        segmentDurationNs = Math.max(b.timestamp - a.timestamp, 1_000_000L);
    }
}
```

---

### BUG #8 (SEVERITY: LOW) — `ServerNetworkManager.handleClientInput()` scans all clients to update timestamp

**File:** `ServerNetworkManager.java`, lines 515–521

```java
for (ClientEntry c : clients) {
    if (c.address.equals(sender)) {
        c.lastPacketTimeMs = System.currentTimeMillis();
        break;
    }
}
```

**Problem:** `CopyOnWriteArrayList` iteration (even with `break`) creates an iterator allocation on every single incoming packet. Since `clients` is `CopyOnWriteArrayList`, every write (add/remove) copies the entire array anyway — using it for read-heavy traversal is wasteful.

**Fix:** Replace with `ConcurrentHashMap<InetSocketAddress, ClientEntry>`:
```java
private final ConcurrentHashMap<InetSocketAddress, ClientEntry> clients = new ConcurrentHashMap<>();
```

Then the lookup becomes O(1):
```java
ClientEntry c = clients.get(sender);
if (c != null) c.lastPacketTimeMs = System.currentTimeMillis();
```

---

## 3. Performance Bottlenecks

### 3.1 `ServerNetworkManager.serverTick()` — Critical Path

```
Operation                          Complexity       Per-Tick Cost (100 entities, 10 clients)
─────────────────────────────────  ────────────────  ───────────────────────────────────────
removeTimedOutClients              O(R)              root scan (R = root count)
processPendingSpawns               O(P)              pending count (usually 0)
applyClientInputs                  O(C + I)          client count + inputs
buildNetIdMap                      O(N)              full flat scan (100)
gatherNetworkedObjects             O(R)              **roots-only** — misses children
broadcastToAll(WORLD_SNAPSHOT)     O(N*C)            ~1000 bytes × 10 = 10KB
broadcastToAll(COMPONENT_STATE)    O(N*S*C)          **KILLER**: 100×5×10 = 5000 datagrams
broadcastToAll(GLOBAL_STATE)       O(C)              10 datagrams
```

**The bottleneck is `broadcastToAll(COMPONENT_STATE)`**, called in a triple-nested loop (entity × component × client) with each call creating and sending a separate UDP datagram.

### 3.2 `ClientNetworkManager.applySnapshotEntries()`

```
Operation                          Complexity     Per-Frame Cost
─────────────────────────────────  ──────────────  ──────────────
buildNetIdMap                      O(N)            100
iterate entries                    O(E)            100
  map lookup                       O(1)            —
  spawnRemotePlayer (on miss)      O(S + clone)   ~clones all components
```

This is well-optimized compared to the server side. The one concern is `spawnRemotePlayer` which uses reflection-based field copying — heavy but only happens on entity arrival, not every frame.

### 3.3 `SyncSerializer` — Reflection Cost

Every tick, every synced component is serialized via reflection:

```java
for (Field f : clazz.getFields()) {  // getFields() allocates each call
    f.get(script);                    // reflection get
    buf.writeXxx(val);                // boxing for primitives
}
```

`Class.getFields()` allocates a new `Field[]` array each call. For `HealthSystem` (5 fields) × 100 entities = **500 reflection calls per tick** × 20 Hz = 10,000/sec. The `double → float` precision loss in `TYPE_DOUBLE` handling (`buf.writeFloat((float) val)`) is also a silent data corruption vector.

### 3.4 `NetworkTransform.Update()` — Interpolation

```
snapshotQueue snapshot                O(1) dequeue
lerp calculation                      O(1) arithmetic
segmentDurationNs stale               O(1) but wrong
```

Per-frame cost is minimal (O(1)). The correctness issue (BUG #7) is more significant than performance.

---

## 4. Security & Reliability Gaps

| Issue | Severity | Description |
|-------|----------|-------------|
| **No authentication** | **CRITICAL** | Any UDP packet to the server port is accepted. A malicious client can send `JOIN_REQ` from any address, consuming server resources. |
| **Trusted client movement** | **HIGH** | The server applies client positions directly (`setGameObject_XPos(Math.round(input.x))`). A hacked client can teleport anywhere instantly. |
| **No rate limiting** | **MEDIUM** | A client can send `CLIENT_INPUT` at 1000 Hz, flooding the input queue and CPU. |
| **No encryption** | **MEDIUM** | All data in cleartext. Game state (positions, health) can be eavesdropped. |
| **No packet loss handling** | **MEDIUM** | Relies on UDP's best-effort delivery. Lost `CLIENT_INPUT` = the server doesn't update position → object appears to stop. Lost `WORLD_SNAPSHOT` = interpolation buffer drains → visible stutter. |
| **No reconnection** | **LOW** | Client that loses connection gets no way to rejoin with its old state. |

---

## 5. Improvement Roadmap

### P0 — Fixes (1–2 days, minimal risk)

| # | Fix | Impact |
|---|-----|--------|
| 1 | `SyncSerializer.skipValue()` break insertion | **Critical** — prevents silent data corruption on every deserialization |
| 2 | Replace `GetGameObjects()` with `getAllGameObjectsFlat()` in 3 server locations | **High** — nested networked entities currently invisible |
| 3 | Batch component state packets into single datagrams per client | **High** — reduces UDP datagram count by 10–100× |
| 4 | Add sequence numbers to snapshots / discard out-of-order | **Medium** — prevents stale state overwrite on reordered delivery |

### P1 — Precision & Reliability (3–5 days)

| # | Change | Trade-off |
|---|--------|-----------|
| 5 | Convert `GameObject.x/y` from `int` → `float` | Breaks all `Math.round()` callers, but required for smooth sub-pixel movement. Unit-test the integer usage first. |
| 6 | Recompute `segmentDurationNs` each segment in NetworkTransform | Cleaner interpolation, adaptive to tick rate jitter. |
| 7 | Replace `CopyOnWriteArrayList` with `ConcurrentHashMap` for client tracking | O(1) lookups on every packet. Slightly more memory per entry. |

### P2 — Security & Integrity (1 week)

| # | Change | Trade-off |
|---|--------|-----------|
| 8 | Add **client challenge** on join (server sends nonce, client responds with HMAC) | Prevents address spoofing. Requires shared secret or key exchange. |
| 9 | Implement **server-side movement validation** (velocity caps, anti-speedhack) | Moves from "trusted client" to "server-authoritative movement". Requires client-side prediction + reconciliation (significant engineering). |
| 10 | Add **rate limiter** per address (max 20–40 packets/sec) | Simple token-bucket filter in `handlePacket()`. |

### P3 — Packet Loss Recovery (1–2 weeks)

| # | Change | Trade-off |
|---|--------|-----------|
| 11 | Add **delta compression** for WORLD_SNAPSHOT (send only changed positions) | Reduces bandwidth by ~80% for static entities. Increases CPU for diff computation. |
| 12 | Add **NACK-based reliability** for COMPONENT_STATE (client requests retransmit on gap) | Mimics parts of TCP over UDP. Extra complexity in packet tracking. |
| 13 | Implement **client-side prediction + server reconciliation** for local player | Eliminates perceived lag. Standard approach in FPS games. Requires significant refactoring of PlayerController. |

### P4 — Scale & Productionization (2–4 weeks)

| # | Change | Trade-off |
|---|--------|-----------|
| 14 | **Interest management / Area-of-interest** (send only entities near each client) | Reduces O(N*C) to O(K*C) where K = entities in view. Essential for 50+ entities. |
| 15 | **Entity pooling for remote players** (reuse GameObject instances on disconnect) | Reduces GC pressure during rapid join/leave cycles. |
| 16 | **Benchmark suite** in `PerformanceBenchmark.java` | Measure ticks/sec at 10/50/100 clients. Establish regression baseline. |

---

## 6. Summary

The networking layer has a solid architectural foundation:
- Background listener + `ConcurrentLinkedQueue` drain pattern (thread-safe by design)
- Remote proxy pattern (elegant solution for skipping server components on client)
- `netIdMap` HashMap for O(1) entity lookups (in client, but **used incorrectly in server**)
- `PacketBuffer` static encode/decode methods (DRY protocol definition)

However, there are **8 concrete bugs** that would manifest in real multiplayer sessions, the most critical being `SyncSerializer.skipValue()` (BUG #1) which corrupts every deserialization of missing int/float fields, and the server's use of `GetGameObjects()` (BUG #2) which makes the hierarchy invisible to networking.

The **single biggest architectural improvement** is batching component state broadcasts (P0 #3) — this reduces the dominant O(N*S*C) cost by 10–100× with minimal code change.

The **biggest open design question** is whether to move from "trusted client" to "server-authoritative movement". The current model is simple but catastrophically insecure — any hacked client can teleport. Adding velocity capping and client-side prediction is the right long-term approach (P2 #9), but represents a significant engineering investment.