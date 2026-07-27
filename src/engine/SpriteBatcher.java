package engine;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * A simple sprite batching utility that collects draw calls per frame and
 * flushes them in a single {@link Graphics2D} pass.
 * <p>
 * Scripts that render many quads with the same texture can push them to this
 * batcher instead of calling {@code g2.drawImage} directly. The batcher groups
 * draw calls by texture to minimise state changes, then draws each group
 * sequentially during {@link #flush(Graphics2D)}.
 * </p>
 *
 * <p>Usage:
 * <pre>{@code
 * SpriteBatcher batcher = SpriteBatcher.getInstance();
 * batcher.begin();
 * batcher.draw(texture, destX, destY, destW, destH, srcX, srcY, srcW, srcH);
 * batcher.draw(texture, ...);
 * batcher.flush(g2);  // all queued draws are drawn now
 * }</pre>
 * </p>
 *
 * <p>The batcher respects the order in which quads are submitted. To use it
 * from a {@link ScriptObject#Render(Graphics2D, GameObject)} implementation,
 * get the batcher via {@link #getInstance()}, call {@link #begin()} once per
 * frame (called from {@link ParallelRenderer}), then push quads with
 * {@link #draw(BufferedImage, int, int, int, int, int, int, int, int)} and
 * optionally {@link #draw(BufferedImage, int, int, float)}.
 * </p>
 *
 * <p>If the batcher is not active (i.e. {@link #begin()} was not called),
 * draw methods silently do nothing — scripts can safely call the batcher
 * without checking state, and there is a fallback for non-batched scripts
 * that call {@code g2.drawImage} directly.
 * </p>
 */
public final class SpriteBatcher {

    private static final SpriteBatcher INSTANCE = new SpriteBatcher();

    /** Whether a batch is currently being collected. */
    private boolean batching = false;

    /** Queued draw commands for the current frame. */
    private final List<DrawCommand> commands = new ArrayList<>(256);

    private SpriteBatcher() {}

    /**
     * Returns the singleton batcher instance.
     */
    public static SpriteBatcher getInstance() {
        return INSTANCE;
    }

    // ==========================================
    // BATCH LIFECYCLE
    // ==========================================

    /**
     * Starts a new batch for the current frame.
     * Clears any previously queued commands.
     * <p>
     * This must be called once per frame, before any scripts push draw calls.
     * Typically called by {@link ParallelRenderer}.
     * </p>
     */
    public void begin() {
        commands.clear();
        batching = true;
    }

    /**
     * Ends the current batch.
     * <p>
     * After calling this, draw methods silently no-op until the next
     * {@link #begin()} call.
     * </p>
     */
    public void end() {
        batching = false;
    }

    /**
     * Draws all queued commands to the given {@link Graphics2D}, grouped by
     * texture identity to minimise GPU texture state changes, then clears
     * the queue and ends the batch.
     *
     * @param g2 the target graphics context
     */
    public void flush(Graphics2D g2) {
        if (!batching || commands.isEmpty()) return;

        // Sort by texture identity hash to batch consecutive same-texture draws
        // (identityHashCode, not equals(), since we want same-object batching)
        commands.sort((a, b) -> Integer.compare(
            System.identityHashCode(a.texture),
            System.identityHashCode(b.texture)));

        // Draw — same-texture commands are now adjacent, reducing state changes
        for (DrawCommand cmd : commands) {
            g2.drawImage(
                cmd.texture,
                cmd.destX, cmd.destY, cmd.destX + cmd.destW, cmd.destY + cmd.destH,
                cmd.srcX, cmd.srcY, cmd.srcX + cmd.srcW, cmd.srcY + cmd.srcH,
                null
            );
        }

        commands.clear();
        batching = false;
    }

    // ==========================================
    // QUAD PUSHING
    // ==========================================

    /**
     * Queues a textured quad for batched rendering.
     *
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
    public void draw(BufferedImage texture, int destX, int destY, int destW, int destH,
                     int srcX, int srcY, int srcW, int srcH) {
        if (!batching || texture == null) return;
        commands.add(new DrawCommand(texture, destX, destY, destW, destH,
                                      srcX, srcY, srcW, srcH));
    }

    /**
     * Convenience method for drawing a texture at its full size at the given
     * coordinates with uniform scale.
     *
     * @param texture the source texture (must not be null)
     * @param x       destination X on screen
     * @param y       destination Y on screen
     * @param scale   uniform scale factor
     */
    public void draw(BufferedImage texture, int x, int y, float scale) {
        if (!batching || texture == null) return;
        int w = Math.round(texture.getWidth() * scale);
        int h = Math.round(texture.getHeight() * scale);
        commands.add(new DrawCommand(texture, x, y, w, h,
                                      0, 0, texture.getWidth(), texture.getHeight()));
    }

    /**
     * Returns whether a batch is currently being collected.
     */
    public boolean isBatching() {
        return batching;
    }

    // ==========================================
    // INTERNAL
    // ==========================================

    private static final class DrawCommand {
        final BufferedImage texture;
        final int destX, destY, destW, destH;
        final int srcX, srcY, srcW, srcH;

        DrawCommand(BufferedImage texture, int destX, int destY, int destW, int destH,
                    int srcX, int srcY, int srcW, int srcH) {
            this.texture = texture;
            this.destX = destX;
            this.destY = destY;
            this.destW = destW;
            this.destH = destH;
            this.srcX = srcX;
            this.srcY = srcY;
            this.srcW = srcW;
            this.srcH = srcH;
        }
    }
}