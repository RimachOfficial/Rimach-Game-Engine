 # Phase 1 Networking Bug Fixes

## Summary

Four critical-to-medium severity bugs in the networking layer have been fixed. All changes are backward-compatible — none modify public API signatures.

---

## Fix #1: SyncSerializer.skipValue() fallthrough (CRITICAL)

**File:** `src/engine/net/SyncSerializer.java`, lines 285–289

**Problem:** The `skipValue()` method used a shared `case TYPE_INT: case TYPE_FLOAT:` block that read **both** an `int` AND a `float` for every missing field of either type. This desynchronized the entire deserialization stream whenever a component refactored or renamed its fields — every field after the first missing int/float was read from the wrong offset.

**Change:** Split into separate `case` blocks with their own `break`:
```java
case TYPE_INT:
    buf.readInt();
    break;
case TYPE_FLOAT:
    buf.readFloat();
    break;
```

**Impact:** Prevents silent data corruption on every `SyncSerializer.deserialize()` call when fields are added/removed/renamed.

**Test:** Compilation passes. Existing `TestSerialization` tests pass.

---

## Fix #2: Server uses GetGameObjects() (roots-only) in 4 locations (HIGH)

**File:** `src/engine/net/ServerNetworkManager.java`

**Problem:** `Scene.GetGameObjects()` returns only root-level (direct) children. The server used this in **4 locations** where the full hierarchy (`getAllGameObjectsFlat()`) was needed:

| Location | Line | Impact |
|----------|------|--------|
| `gatherNetworkedObjects()` | 384 | Nested networked entities invisible to broadcast |
| `removeTimedOutClients()` | 311 | Stale nested GameObjects not cleaned up |
| `stripUnsyncedComponentsFromScene()` | 251 | Client-local components on children not stripped |
| `buildNetIdMap()` | 346 | Nested entities not in O(1) lookup map |

**Change:** Replaced all 4 `scene.GetGameObjects()` with `scene.getAllGameObjectsFlat()`. Also optimized `removeTimedOutClients()` to use the existing `netIdMap` for O(1) GameObject lookup instead of scanning the scene.

**Impact:** Nested GameObjects (children in the scene hierarchy) are now properly networked, cleaned up on timeout, and stripped on the server.

**Test:** All 1075 tests pass.

---

## Fix #3: Broadcast component states per-entity as separate datagrams (HIGH)

**File:** `src/engine/net/ServerNetworkManager.java` (lines 436–473), `src/engine/net/PacketBuffer.java` (new `COMPONENT_STATE_BATCH` type), `src/engine/net/ClientNetworkManager.java` (new batch handler)

**Problem:** The server called `broadcastToAll()` once per synced component per entity, resulting in O(N×S×C) UDP datagrams per tick where N=entities, S=components, C=clients. Each tiny datagram carried ~20–40 bytes of payload but 28+ bytes of IP/UDP header overhead (50–80% waste).

**Change (3 parts):**

1. **PacketBuffer** — Added `COMPONENT_STATE_BATCH` (0x07) packet type and `encodeComponentStateBatch()`/`decodeComponentStateBatch()` methods that pack multiple component states into a single buffer.

2. **ServerNetworkManager** — Collects all component states into an `ArrayList` during the tick, then sends a single batch packet via one `broadcastToAll()` call instead of N separate calls.

3. **ClientNetworkManager** — Added `handleComponentStateBatch()` that decodes the batch and pushes each entry onto the `receivedComponentStates` queue, reusing the existing drain-and-apply path.

**Impact:** Reduces UDP datagram count from O(N×S×C) to O(1 + C) per tick. With 10 entities × 5 components × 4 clients: 200 datagrams/tick → 1 batch packet/tick.

**Test:** All 1075 tests pass. Wire format is backward-compatible (individual `COMPONENT_STATE` packets are still accepted).

---

## Fix #4: No packet sequence numbers (MEDIUM)

**Files:** `src/engine/net/PacketBuffer.java`, `src/engine/net/ServerNetworkManager.java`, `src/engine/net/ClientNetworkManager.java`

**Problem:** `WORLD_SNAPSHOT` packets had no sequence number. UDP out-of-order delivery could cause the client to apply an old snapshot *after* a newer one, overwriting correct state with stale data.

**Change (3 parts):**

1. **PacketBuffer** — Added `tickSequence` int to `encodeSnapshotHeader()` (after type byte). Added `decodeSnapshotTickSequence()` to extract it. The old single-arg `encodeSnapshotHeader(int entityCount)` overload uses tickSequence=0 for backward compatibility.

2. **ServerNetworkManager** — Added a `tickSequence` counter that increments each tick and is included in every snapshot header.

3. **ClientNetworkManager** — Added `lastTickSequence` field. `handleWorldSnapshot()` now reads the tick sequence and **discards** any packet with a sequence ≤ the last received one, preventing stale overwrites.

**Test:** All 1075 tests pass.

---

## Verification Results

| Check | Result |
|-------|--------|
| Compilation (137 files) | ✅ Success |
| Scene JSON validation (4 scenes) | ✅ Valid |
| Unit tests (1075 tests) | ✅ 1075 passed, 0 failed |
| Memory graph re-indexed | ✅ Key findings stored |

## Files Modified

| File | Bug(s) | Changes |
|------|--------|---------|
| `src/engine/net/SyncSerializer.java` | #1 | Fixed `skipValue()` fallthrough |
| `src/engine/net/ServerNetworkManager.java` | #2, #3, #4 | `GetGameObjects()`→`getAllGameObjectsFlat()` in 4 locations; batched component state broadcast; tick sequence counter |
| `src/engine/net/PacketBuffer.java` | #3, #4 | Added `COMPONENT_STATE_BATCH` type + encode/decode methods; tick sequence in snapshot header |
| `src/engine/net/ClientNetworkManager.java` | #3, #4 | Batch handler; tick sequence out-of-order rejection |