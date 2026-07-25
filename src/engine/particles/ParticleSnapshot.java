package engine.particles;

import java.awt.Color;

/**
 * A snapshot of particle positions and rendering state for the render thread.
 * Produced by the simulation thread; consumed by the EDT/game thread.
 */
public class ParticleSnapshot {

    public final float[] xs, ys, sizes;
    public final Color[] colors;
    public final float[] alphas;
    public final int[] shapes;  // ordinal of ParticleShape
    public final int count;

    public ParticleSnapshot(float[] xs, float[] ys, float[] sizes,
                            Color[] colors, float[] alphas, int[] shapes, int count) {
        this.xs = xs;
        this.ys = ys;
        this.sizes = sizes;
        this.colors = colors;
        this.alphas = alphas;
        this.shapes = shapes;
        this.count = count;
    }
}
