package engine.net;

import engine.GameConfig;
import engine.GameObject;
import engine.ScriptObject;
import engine.EngineContext;
import java.awt.Graphics2D;
import java.util.ArrayDeque;

/**
 * ScriptObject that interpolates a GameObject's position from server snapshots.
 * <p>
 * The server sends world snapshots at ~20 Hz. This component stores a history
 * of received {@link TransformSnapshot} entries and linearly interpolates
 * (lerps) between them in {@link #Update(GameObject)} to achieve smooth
 * movement at the client's 60+ FPS render rate.
 * </p>
 *
 * <h3>Inspector fields</h3>
 * <ul>
 *   <li><b>tickRate</b> — how many server ticks per second (default 20)</li>
 *   <li><b>maxHistorySize</b> — maximum buffered snapshots (default 10)</li>
 * </ul>
 */
public class NetworkTransform implements ScriptObject {

    // Named constants for clarity and reuse — defined at top for visibility
    private static final int EXECUTION_ORDER = 50;

    // ==========================================
    // INSPECTOR FIELDS
    // ==========================================

    /** Server tick rate in Hz (default 20). */
    public int tickRate = GameConfig.DEFAULT_TICK_RATE;

    /** Maximum number of buffered snapshots. Older entries are dropped. */
    public int maxHistorySize = 10;

    // ==========================================
    // SNAPSHOT DATA
    // ==========================================

    /** A timestamped position received from the server. */
    public static final class TransformSnapshot {
        /** Server timestamp in milliseconds (or tick number). */
        public final long timestamp;
        /** World-space X position. */
        public final float x;
        /** World-space Y position. */
        public final float y;

        public TransformSnapshot(long timestamp, float x, float y) {
            this.timestamp = timestamp;
            this.x = x;
            this.y = y;
        }
    }

    // ==========================================
    // INTERNAL STATE
    // ==========================================

    /** Queue of received snapshots, ordered oldest-first. */
    private final ArrayDeque<TransformSnapshot> snapshotQueue = new ArrayDeque<>();

    /**
     * Accumulated interpolation progress [0,1] between snapshot A (oldest)
     * and snapshot B (next). Uses the timestamp delta between the two
     * snapshots as the expected duration, avoiding dependency on real
     * wall-clock time.
     */
    private transient float interpFraction = 0f;

    /** Timestamp delta (nanoseconds) between the two snapshots being interpolated. */
    private transient long segmentDurationNs = 0L;

    // ==========================================
    // PUBLIC API (called by ClientNetworkManager)
    // ==========================================

    /**
     * Pushes a new server snapshot into the interpolation buffer.
     * Called from the main game thread after receiving a WORLD_SNAPSHOT packet.
     *
     * @param timestamp server tick or timestamp
     * @param x         world X position
     * @param y         world Y position
     */
    /**
     * Pushes a new server snapshot into the interpolation buffer.
     * Timestamp is in nanoseconds (from {@link System#nanoTime()}).
     *
     * @param timestamp server tick timestamp in nanoseconds
     * @param x         world X position
     * @param y         world Y position
     */
    public void pushSnapshot(long timestamp, float x, float y) {
        if (snapshotQueue.size() >= maxHistorySize) {
            snapshotQueue.pollFirst(); // drop oldest to bound memory
        }
        snapshotQueue.addLast(new TransformSnapshot(timestamp, x, y));
    }

    /** Clears all buffered snapshots and resets interpolation (e.g. on scene change or reconnection). */
    public void clearSnapshots() {
        snapshotQueue.clear();
        interpFraction = 0f;
        segmentDurationNs = 0L;
    }

    /** Returns the number of buffered snapshots (for debug display). */
    public int bufferedSnapshots() {
        return snapshotQueue.size();
    }

    // ==========================================
    // SCRIPT OBJECT LIFECYCLE
    // ==========================================

    /**
     * Interpolates between the two most recent snapshots based on the
     * timestamp delta between them, not wall-clock time.
     * <p>
     * Runs after input/movement scripts (execution order 50) so the
     * interpolation overrides the raw position for remote entities.
     * </p>
     */
    @Override
    public int getExecutionOrder() {
        return EXECUTION_ORDER;
    }

    @Override
    public void Update(GameObject parent) {
        if (snapshotQueue.size() < 2) {
            // Not enough data to interpolate — snap to the single known position
            TransformSnapshot last = snapshotQueue.peekLast();
            if (last != null) {
                parent.setGameObject_XPos(Math.round(last.x));
                parent.setGameObject_YPos(Math.round(last.y));
            }
            return;
        }

        var iter = snapshotQueue.iterator();
        TransformSnapshot a = iter.next();
        TransformSnapshot b = iter.next();

        // Compute segment duration from the actual nanoTime delta
        // between the two snapshots. Clamp to at least 1 millisecond
        // (1_000_000 ns) to avoid division by zero.
        if (segmentDurationNs == 0L) {
            long deltaNs = b.timestamp - a.timestamp;
            segmentDurationNs = Math.max(deltaNs, 1_000_000L);
        }

        // Advance interpolation fraction using real delta-time scaled
        // by the segment duration in nanoseconds.
        float step = (EngineContext.getDeltaSec() * 1_000_000_000f) / segmentDurationNs;
        interpFraction = Math.min(interpFraction + step, 1.0f);

        float lerpX = a.x + (b.x - a.x) * interpFraction;
        float lerpY = a.y + (b.y - a.y) * interpFraction;

        parent.setGameObject_XPos(Math.round(lerpX));
        parent.setGameObject_YPos(Math.round(lerpY));

        // Snapshots exhausted — pop oldest, carry over excess fraction
        if (interpFraction >= 1.0f) {
            snapshotQueue.pollFirst();
            interpFraction = 0f;
            segmentDurationNs = 0L; // Recompute on next segment
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // No rendering needed — the GameObject's position drives SpriteComponent etc.
    }
}