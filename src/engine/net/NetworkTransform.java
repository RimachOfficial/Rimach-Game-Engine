package engine.net;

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

    // ==========================================
    // INSPECTOR FIELDS
    // ==========================================

    /** Server tick rate in Hz (default 20). */
    public int tickRate = 20;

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

    /** Accumulated interpolation time across frames (seconds). */
    private transient float interpAccum = 0f;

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
    public void pushSnapshot(long timestamp, float x, float y) {
        if (snapshotQueue.size() >= maxHistorySize) {
            snapshotQueue.pollFirst(); // drop oldest to bound memory
        }
        snapshotQueue.addLast(new TransformSnapshot(timestamp, x, y));
    }

    /** Clears all buffered snapshots (e.g. on scene change or reconnection). */
    public void clearSnapshots() {
        snapshotQueue.clear();
    }

    /** Returns the number of buffered snapshots (for debug display). */
    public int bufferedSnapshots() {
        return snapshotQueue.size();
    }

    // ==========================================
    // SCRIPT OBJECT LIFECYCLE
    // ==========================================

    /**
     * Interpolates between the two most recent snapshots based on elapsed
     * time since the older snapshot was received.
     * <p>
     * Runs after input/movement scripts (execution order 50) so the
     * interpolation overrides the raw position for remote entities.
     * </p>
     */
    @Override
    public int getExecutionOrder() {
        return 50;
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

        // Interpolate toward the target snapshot using accumulated time
        float tickIntervalSec = 1.0f / tickRate;
        interpAccum += EngineContext.getDeltaSec();

        var iter = snapshotQueue.iterator();
        TransformSnapshot a = iter.next();
        TransformSnapshot b = iter.next();

        float t = Math.min(interpAccum / tickIntervalSec, 1.0f);

        float lerpX = a.x + (b.x - a.x) * t;
        float lerpY = a.y + (b.y - a.y) * t;

        parent.setGameObject_XPos(Math.round(lerpX));
        parent.setGameObject_YPos(Math.round(lerpY));

        // Once we've caught up to the target, pop the oldest and reset accumulator
        if (t >= 1.0f) {
            snapshotQueue.pollFirst();
            interpAccum = 0f;
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // No rendering needed — the GameObject's position drives SpriteComponent etc.
    }
}