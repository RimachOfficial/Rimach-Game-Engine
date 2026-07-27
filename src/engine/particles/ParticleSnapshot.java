package engine.particles;

/**
 * A snapshot of particle positions and rendering state for the render thread.
 * Produced by the simulation thread; consumed by the EDT/game thread.
 * <p>
 * Colors are stored as packed ARGB ints (0xAARRGGBB) to avoid allocating
 * 8000+ Color objects per frame.
 * </p>
 */
public class ParticleSnapshot {

    public final float[] xs, ys, sizes;
    /** Packed ARGB colors (0xAARRGGBB). */
    public final int[] colors;
    public final float[] alphas;
    public final int[] shapes;  // ordinal of ParticleShape
    public final int count;

    public ParticleSnapshot(float[] xs, float[] ys, float[] sizes,
                            int[] colors, float[] alphas, int[] shapes, int count) {
        this.xs = xs;
        this.ys = ys;
        this.sizes = sizes;
        this.colors = colors;
        this.alphas = alphas;
        this.shapes = shapes;
        this.count = count;
    }
}