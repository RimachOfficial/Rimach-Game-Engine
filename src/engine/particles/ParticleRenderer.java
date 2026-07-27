package engine.particles;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/**
 * Renders particles into a screen-space pixel buffer, then blits with a single
 * {@code drawImage()} call. Avoids ALL per-particle Java2D draw operations.
 * <p>
 * Inner loop is micro-optimized:
 * <ul>
 *   <li>Shape test hoisted outside per-pixel loop (no per-pixel branches)</li>
 *   <li>Integer division replaced with multiply-shift (avoid 30-cycle IDIV)</li>
 *   <li>Fast float-to-int cast instead of Math.round()</li>
 * </ul>
 * </p>
 */
public final class ParticleRenderer {

    private ParticleRenderer() {}

    /** Multiply-shift constant for fast division by 255: (x * 0x8081) >>> 23 ≈ x/255 */
    private static final int DIV255_MUL = 0x8081;
    private static final int DIV255_SHIFT = 23;

    /** Reusable screen-sized buffer. */
    private static BufferedImage pixelBuffer = null;
    private static int[] pixelData = null;
    private static int bufWidth = 0;
    private static int bufHeight = 0;

    private static int[] ensureBuffer(int width, int height) {
        if (pixelBuffer == null || bufWidth != width || bufHeight != height) {
            bufWidth = width;
            bufHeight = height;
            pixelBuffer = new BufferedImage(bufWidth, bufHeight, BufferedImage.TYPE_INT_ARGB);
            pixelData = ((DataBufferInt) pixelBuffer.getRaster().getDataBuffer()).getData();
        }
        return pixelData;
    }

    public static void renderBuffer(Graphics2D g2, ParticleSnapshot snap,
                                     float camX, float camY, float zoom,
                                     float shakeX, float shakeY,
                                     int vpWidth, int vpHeight) {
        if (snap == null || snap.count == 0) return;

        int[] data = ensureBuffer(vpWidth, vpHeight);

        // Clear buffer to transparent
        int len = vpWidth * vpHeight;
        if (len <= 4096) {
            for (int i = 0; i < len; i++) data[i] = 0;
        } else {
            for (int i = 0; i < 4096; i++) data[i] = 0;
            int copyLen = 4096;
            while (copyLen < len) {
                int toCopy = Math.min(copyLen, len - copyLen);
                System.arraycopy(data, 0, data, copyLen, toCopy);
                copyLen <<= 1;
            }
        }

        int n = snap.count;

        for (int i = 0; i < n; i++) {
            float s = snap.sizes[i];
            if (s <= 0) continue;

            int packedColor = snap.colors[i];
            int colorAlpha = (packedColor >>> 24) & 0xFF;
            float alphaMul = snap.alphas[i];
            int srcAlpha = (int)(colorAlpha * alphaMul + 0.5f);
            if (srcAlpha <= 0) continue;

            // World → screen coordinates (fast cast instead of Math.round)
            int sx = (int)((snap.xs[i] - camX) * zoom + shakeX + 0.5f);
            int sy = (int)((snap.ys[i] - camY) * zoom + shakeY + 0.5f);

            int hs = (int)(s * zoom + 0.5f);
            if (hs <= 0) hs = 1;

            int minX = sx - hs;
            int maxX = sx + hs;
            int minY = sy - hs;
            int maxY = sy + hs;

            if (maxX < 0 || minX >= vpWidth || maxY < 0 || minY >= vpHeight) continue;
            int clipMinX = Math.max(0, minX);
            int clipMaxX = Math.min(vpWidth - 1, maxX);
            int clipMinY = Math.max(0, minY);
            int clipMaxY = Math.min(vpHeight - 1, maxY);

            // Pre-multiply source by alpha (multiply-shift instead of /255)
            int srcR = (packedColor >> 16) & 0xFF;
            int srcG = (packedColor >> 8) & 0xFF;
            int srcB = packedColor & 0xFF;

            int pmA = srcAlpha;
            int pmR = (srcR * srcAlpha * DIV255_MUL) >>> DIV255_SHIFT;
            int pmG = (srcG * srcAlpha * DIV255_MUL) >>> DIV255_SHIFT;
            int pmB = (srcB * srcAlpha * DIV255_MUL) >>> DIV255_SHIFT;

            int invAlpha = 255 - srcAlpha;
            // Pre-multiply invAlpha for the blend (avoids 4 multiplies per pixel)
            int invMul = invAlpha * DIV255_MUL;

            int shape = snap.shapes[i];

            // Shape-specific inner loops — no switch per pixel, no branching
            if (shape == 1) {
                // SQUARE — all pixels inside
                for (int py = clipMinY; py <= clipMaxY; py++) {
                    int rowOff = py * vpWidth;
                    for (int px = clipMinX; px <= clipMaxX; px++) {
                        blendPixel(data, rowOff + px, pmA, pmR, pmG, pmB, invMul);
                    }
                }
            } else if (shape == 2) {
                // DIAMOND
                for (int py = clipMinY; py <= clipMaxY; py++) {
                    int rowOff = py * vpWidth;
                    int dy = Math.abs(py - sy);
                    int maxDx = hs - dy;
                    if (maxDx < 0) continue; // entire row outside diamond
                    int rowLeft = Math.max(clipMinX, sx - maxDx);
                    int rowRight = Math.min(clipMaxX, sx + maxDx);
                    for (int px = rowLeft; px <= rowRight; px++) {
                        blendPixel(data, rowOff + px, pmA, pmR, pmG, pmB, invMul);
                    }
                }
            } else {
                // CIRCLE (0) — per-pixel test, integer mul+compare (no sqrt)
                int hssq = hs * hs;
                for (int py = clipMinY; py <= clipMaxY; py++) {
                    int rowOff = py * vpWidth;
                    int dy = py - sy;
                    int dysq = dy * dy;
                    for (int px = clipMinX; px <= clipMaxX; px++) {
                        int dx = px - sx;
                        if (dx * dx + dysq > hssq) continue;
                        blendPixel(data, rowOff + px, pmA, pmR, pmG, pmB, invMul);
                    }
                }
            }
        }

        // Disable AA on destination g2 before blit
        Object oldAA = g2.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);

        g2.drawImage(pixelBuffer, 0, 0, vpWidth, vpHeight, null);

        if (oldAA != null) {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, oldAA);
        }
    }

    /**
     * Fast alpha-blend: src over dst using multiply-shift for /255.
     * Inlined manually to avoid any method call overhead.
     */
    private static void blendPixel(int[] data, int idx,
                                    int pmA, int pmR, int pmG, int pmB,
                                    int invMul) {
        int dst = data[idx];
        int dstA = (dst >>> 24) & 0xFF;
        int dstR = (dst >> 16) & 0xFF;
        int dstG = (dst >> 8) & 0xFF;
        int dstB = dst & 0xFF;

        // (dst * invAlpha) / 255 → (dst * invAlpha * 0x8081) >>> 23
        int outA = pmA + ((dstA * invMul) >>> DIV255_SHIFT);
        int outR = pmR + ((dstR * invMul) >>> DIV255_SHIFT);
        int outG = pmG + ((dstG * invMul) >>> DIV255_SHIFT);
        int outB = pmB + ((dstB * invMul) >>> DIV255_SHIFT);

        data[idx] = (outA << 24) | (outR << 16) | (outG << 8) | outB;
    }

    /** Legacy no-op render method for backward compatibility. */
    public static void render(Graphics2D g2, ParticleSnapshot snap) {
        // No-op
    }
}