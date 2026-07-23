package components;

import engine.GameObject;
import engine.ScriptObject;
import engine.TextureManager;

import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;

/**
 * A native engine component that renders a texture (PNG/JPG) on a GameObject.
 * <p>
 * Supports source rect cropping (for spritesheets), scaling, rotation, pivot,
 * and horizontal/vertical flipping. The texture is loaded lazily via
 * {@link TextureManager} and cached for reuse across multiple components.
 * </p>
 *
 * <p>Inspector fields:</p>
 * <ul>
 *   <li><b>texturePath</b> — relative path from the textures directory (e.g. "player.png")</li>
 *   <li><b>width</b>, <b>height</b> — display size in world pixels</li>
 *   <li><b>sourceX</b>, <b>sourceY</b> — top-left of source rect on the texture</li>
 *   <li><b>sourceWidth</b>, <b>sourceHeight</b> — source rect size (-1 = full texture)</li>
 *   <li><b>pivotX</b>, <b>pivotY</b> — pivot offset for rotation (relative to top-left of draw rect)</li>
 *   <li><b>scale</b> — uniform scale multiplier</li>
 *   <li><b>rotation</b> — clockwise rotation in degrees</li>
 *   <li><b>flipX</b>, <b>flipY</b> — mirror horizontally/vertically</li>
 *   <li><b>visible</b> — whether to render at all</li>
 * </ul>
 */
public class SpriteComponent implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================

    /** Relative path to the PNG/JPG file from the textures directory. */
    public String texturePath = "";

    /** Display width in world pixels. */
    public int width = 32;

    /** Display height in world pixels. */
    public int height = 32;

    /** Source X coordinate on the texture (for spritesheet cropping). */
    public int sourceX = 0;

    /** Source Y coordinate on the texture (for spritesheet cropping). */
    public int sourceY = 0;

    /**
     * Source rect width. Set to -1 to use the full texture width.
     * Ignored if the texture is not loaded.
     */
    public int sourceWidth = -1;

    /**
     * Source rect height. Set to -1 to use the full texture height.
     * Ignored if the texture is not loaded.
     */
    public int sourceHeight = -1;

    /** Pivot X offset relative to the top-left corner of the drawn rect. */
    public int pivotX = 0;

    /** Pivot Y offset relative to the top-left corner of the drawn rect. */
    public int pivotY = 0;

    /** Uniform scale multiplier. A value of 1.0 draws at {@link #width} x {@link #height}. */
    public float scale = 1.0f;

    /** Clockwise rotation in degrees. Applied around the pivot point. */
    public float rotation = 0.0f;

    /** Whether to flip the texture horizontally before applying rotation. */
    public boolean flipX = false;

    /** Whether to flip the texture vertically before applying rotation. */
    public boolean flipY = false;

    /** If false, the sprite is not rendered. */
    public boolean visible = true;

    // ==========================================
    // ScriptObject IMPLEMENTATION
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        // No per-frame logic needed — rendering is handled in Render()
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!visible) return;
        if (texturePath == null || texturePath.isEmpty()) return;
        if (scale <= 0f) return;

        // Get or load the texture
        BufferedImage texture = TextureManager.getOrLoadTexture(texturePath);
        if (texture == null) return;

        int texW = texture.getWidth();
        int texH = texture.getHeight();
        if (texW <= 0 || texH <= 0) return;

        // Compute source rect (clamp to texture bounds)
        int srcX = Math.max(0, sourceX);
        int srcY = Math.max(0, sourceY);
        int srcW = (sourceWidth <= 0) ? texW : Math.min(sourceWidth, texW - srcX);
        int srcH = (sourceHeight <= 0) ? texH : Math.min(sourceHeight, texH - srcY);
        if (srcW <= 0 || srcH <= 0) return;

        // Compute draw dimensions
        int drawW = Math.max(1, Math.round(width * scale));
        int drawH = Math.max(1, Math.round(height * scale));

        // World position of the parent GameObject
        int worldX = parent.getGameObject_XPos();
        int worldY = parent.getGameObject_YPos();

        // Save the current transform so we can restore it
        AffineTransform oldTransform = g2.getTransform();

        try {
            // Apply flips via negative scaling
            boolean needFlip = flipX || flipY;
            float flipScaleX = flipX ? -1f : 1f;
            float flipScaleY = flipY ? -1f : 1f;

            // Compute draw position: world position minus pivot offset
            float drawX = worldX - pivotX;
            float drawY = worldY - pivotY;

            if (needFlip || rotation != 0f) {
                // Center of the draw rect for flip/rotation transforms
                float cx = drawX + drawW / 2f;
                float cy = drawY + drawH / 2f;

                g2.translate(cx, cy);

                // Apply flip (negative scale)
                if (needFlip) {
                    g2.scale(flipScaleX, flipScaleY);
                }

                // Apply rotation
                if (rotation != 0f) {
                    g2.rotate(Math.toRadians(rotation));
                }

                // Draw — now at (-drawW/2, -drawH/2) relative to the transformed origin
                g2.drawImage(texture,
                        -drawW / 2, -drawH / 2, drawW / 2, drawH / 2,   // dest top-left, bottom-right
                        srcX, srcY, srcX + srcW, srcY + srcH,           // source rect
                        null);
            } else {
                // No flips, no rotation — simple drawImage
                g2.drawImage(texture,
                        (int) drawX, (int) drawY, (int) drawX + drawW, (int) drawY + drawH,
                        srcX, srcY, srcX + srcW, srcY + srcH,
                        null);
            }

        } finally {
            // Restore the original transform
            g2.setTransform(oldTransform);
        }
    }

    @Override
    public int getExecutionOrder() {
        return 0;
    }

    @Override
    public int getRenderOrder() {
        return 0;
    }
}