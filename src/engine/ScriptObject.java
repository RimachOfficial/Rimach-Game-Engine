package engine;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * Interface for all scriptable components attached to GameObjects.
 * <p>
 * Execution order follows Unity's pattern:
 * <ol>
 *   <li>{@link #EarlyUpdate(GameObject)} - Input, camera setup, register colliders (default order 0)</li>
 *   <li>{@link #FixedUpdate(GameObject)} - Physics, collision movement, overlap detection (default order 0)</li>
 *   <li>{@link #Update(GameObject)} - Gameplay logic, reactions to physics state (default order 0)</li>
 *   <li>{@link #LateUpdate(GameObject)} - Camera follow, UI positioning (default order 0)</li>
 *   <li>{@link #Render(java.awt.Graphics2D, GameObject)} - Drawing (sorted by {@link #getRenderOrder()})</li>
 * </ol>
 * <p><b>IMPORTANT:</b> All collision and physics logic (movement via {@code moveAndCollide()},
 * overlap queries via {@code getOverlapping()}) must be placed in {@link #FixedUpdate(GameObject)},
 * NOT in {@link #Update(GameObject)}. This ensures deterministic ordering: colliders are registered
 * in EarlyUpdate, then all FixedUpdates run together, then Update runs for gameplay reactions.</p>
 * <p>
 * Scripts with the same priority maintain insertion order (stable sort).
 * Override {@link #getExecutionOrder()} and {@link #getRenderOrder()} to control ordering.
 * </p>
 *
 * <h3>Sprite Batching Support</h3>
 * <p>
 * Scripts that draw textured quads in their {@link #Render(Graphics2D, GameObject)} method
 * can use the convenience method {@link #drawQuad(Graphics2D, BufferedImage, int, int, int, int, int, int, int, int)}
 * instead of calling {@code g2.drawImage} directly. If the global {@link SpriteBatcher} is
 * active for the current frame (i.e. {@link SpriteBatcher#isBatching()} returns true), the
 * quad is queued for batched rendering; otherwise, it is drawn immediately with the provided
 * {@link Graphics2D}. This allows user scripts to transparently benefit from batching
 * without changing their rendering logic.
 * </p>
 */
public interface ScriptObject {

    // ==========================================
    // EXECUTION PHASES (in order)
    // ==========================================

    /**
     * Called first each frame. Use for input polling, camera setup, etc.
     * @param parent the GameObject this script is attached to
     */
    default void EarlyUpdate(GameObject parent) {}

    /**
     * Called after EarlyUpdate. Main gameplay logic goes here.
     * @param parent the GameObject this script is attached to
     */
    void Update(GameObject parent);

    /**
     * Called after Update. Use for camera follow, UI positioning, etc.
     * @param parent the GameObject this script is attached to
     */
    default void LateUpdate(GameObject parent) {}

    /**
     * Called at fixed timestep, before Update.
     * <p><b>All collision and physics logic</b> (movement via {@code moveAndCollide()},
     * overlap queries via {@code getOverlapping()}) <b>must</b> go here, not in Update.
     * This guarantees deterministic ordering: EarlyUpdate (register colliders) →
     * FixedUpdate (move + overlap) → Update (gameplay reactions).</p>
     * @param parent the GameObject this script is attached to
     */
    default void FixedUpdate(GameObject parent) {}

    // ==========================================
    // RENDERING
    // ==========================================

    /**
     * Called for custom rendering. Scripts are sorted by {@link #getRenderOrder()}.
     * @param g2 graphics context
     * @param parent the GameObject this script is attached to
     */
    default void Render(Graphics2D g2, GameObject parent) {}

    // ==========================================
    // PRIORITY / ORDERING
    // ==========================================

    /**
     * Execution priority for EarlyUpdate/Update/LateUpdate/FixedUpdate.
     * Lower values execute first. Default is 0.
     * @return execution order (negative = earlier, positive = later)
     */
    default int getExecutionOrder() { return 0; }

    /**
     * Whether this script keeps updating while the game is paused
     * ({@link EngineContext#setGamePaused(boolean)}). Menus and UI return true;
     * game scripts keep the default, false.
     */
    default boolean runsWhilePaused() { return false; }

    /**
     * Render priority. Lower values render first (behind).
     * Default is 0.
     * @return render order (negative = behind, positive = in front)
     */
    default int getRenderOrder() { return 0; }

    // ==========================================
    // DIAGNOSTICS
    // ==========================================

    /**
     * A short description of this script's state for server debug logs, or
     * {@code null} to log nothing. Printed each tick for networked objects
     * whose {@code NetworkIdentity.showDebug} is on.
     */
    default String debugState() { return null; }

    // ==========================================
    // NETWORK SYNCHRONIZATION
    // ==========================================

    /**
     * Writes this component's syncable state into the given packet buffer
     * for transmission over the network.
     * <p>
     * The default implementation uses {@link engine.net.SyncSerializer#serialize}
     * to auto-serialize all public non-transient fields of primitive,
     * {@link String}, or {@link java.awt.Color} types.
     * </p>
     *
     * <p>Override this method for components with complex field types
     * (e.g. {@code HashMap}, {@code AnimationClip[]}). Call
     * {@code NetworkSyncable.super.writeSyncData(buf)} first to handle
     * primitive fields, then write complex fields manually.</p>
     *
     * @param buf the target packet buffer
     */
    default void writeSyncData(engine.net.PacketBuffer buf) {
        engine.net.SyncSerializer.serialize(this, buf);
    }

    /**
     * Reads this component's syncable state from the given packet buffer
     * and applies it locally.
     * <p>
     * The default implementation uses {@link engine.net.SyncSerializer#deserialize}
     * to auto-deserialize all public non-transient fields.
     * </p>
     *
     * <p>Override this method if you overrode {@link #writeSyncData(PacketBuffer)}
     * for custom serialization. Call {@code super.readSyncData(buf)} to handle
     * the primitive fields, then read complex fields manually.</p>
     *
     * @param buf the source packet buffer
     */
    default void readSyncData(engine.net.PacketBuffer buf) {
        engine.net.SyncSerializer.deserialize(this, buf);
    }

    // ==========================================
    // SPRITE BATCHING UTILITY
    // ==========================================

    /**
     * Draws a textured quad, routing through the {@link SpriteBatcher} if active.
     * <p>
     * If the batcher is currently collecting a batch (i.e.
     * {@link SpriteBatcher#isBatching()} returns true), the quad is queued and
     * will be flushed later by the renderer. Otherwise, the quad is drawn
     * immediately to the given {@link Graphics2D}.
     * </p>
     *
     * <p>This allows user scripts to transparently benefit from batching without
     * changing their rendering logic. Native components like {@code SpriteComponent}
     * also use this method internally.
     * </p>
     *
     * @param g2      the target graphics context (used only when not batching)
     * @param texture the source texture (must not be null)
     * @param destX   destination X on screen
     * @param destY   destination Y on screen
     * @param destW   destination width
     * @param destH   destination height
     * @param srcX    source X on the texture
     * @param srcY    source Y on the texture
     * @param srcW    source width
     * @param srcH    source height
     */
    static void drawQuad(Graphics2D g2, java.awt.image.BufferedImage texture,
                         int destX, int destY, int destW, int destH,
                         int srcX, int srcY, int srcW, int srcH) {
        SpriteBatcher batcher = SpriteBatcher.getInstance();
        if (batcher.isBatching()) {
            batcher.draw(texture, destX, destY, destW, destH, srcX, srcY, srcW, srcH);
        } else {
            g2.drawImage(texture,
                    destX, destY, destX + destW, destY + destH,
                    srcX, srcY, srcX + srcW, srcY + srcH,
                    null);
        }
    }

    /**
     * Convenience overload of {@link #drawQuad(Graphics2D, BufferedImage, int, int, int, int, int, int, int, int)}
     * that draws the full texture at the given position and scale.
     *
     * @param g2      the target graphics context
     * @param texture the source texture
     * @param x       destination X on screen
     * @param y       destination Y on screen
     * @param scale   uniform scale factor
     */
    static void drawQuad(Graphics2D g2, java.awt.image.BufferedImage texture,
                         int x, int y, float scale) {
        int w = Math.round(texture.getWidth() * scale);
        int h = Math.round(texture.getHeight() * scale);
        drawQuad(g2, texture, x, y, w, h, 0, 0, texture.getWidth(), texture.getHeight());
    }
}
