package components;

import engine.GameObject;
import engine.ParticleEmitter;
import engine.ParticleEmitter.ParticleConfig;
import engine.ScriptObject;
import engine.particles.ParticleShape;

import java.awt.Color;
import java.awt.Graphics2D;

/**
 * A native component that wraps {@link ParticleEmitter} for inspector-driven
 * particle effects. Attach to any GameObject to configure and emit particles
 * without writing a script.
 * <p>
 * Supports two modes:
 * <ul>
 *   <li><b>Auto-emit</b> — continuously emits particles each frame while the
 *       component is active ({@code emitOnUpdate} = true). Use for ambient
 *       effects like fire, smoke, dust.</li>
 *   <li><b>Script-triggered</b> — call {@link #emitBurst()} or
 *       {@link #emitDirectional(float, float)} from any script via
 *       {@code GetComponent} for one-shot effects.</li>
 * </ul>
 * </p>
 *
 * <h3>Inspector fields (all public)</h3>
 * <ul>
 *   <li>{@code emitOnUpdate} — enable continuous auto-emission</li>
 *   <li>{@code particlesPerSecond} — rate for auto-emission</li>
 *   <li>{@code burstCount} — how many particles per burst/auto-emit tick</li>
 *   <li>{@code lifetimeMin}, {@code lifetimeMax}</li>
 *   <li>{@code speedMin}, {@code speedMax}</li>
 *   <li>{@code gravity}</li>
 *   <li>{@code startSize}, {@code endSize}</li>
 *   <li>{@code startColor}, {@code endColor}</li>
 *   <li>{@code fadeOut}</li>
 * </ul>
 */
public class ParticleEffectComponent implements ScriptObject {

    // ==========================================
    // INSPECTOR FIELDS — Mode
    // ==========================================

    /** When true, emits particles continuously each update. */
    public boolean emitOnUpdate = false;

    /** Target particles-per-second when auto-emitting. */
    public float particlesPerSecond = 20f;

    /** How many particles to emit per burst or per auto-emit tick (0 disables). */
    public int burstCount = 5;

    // ==========================================
    // INSPECTOR FIELDS — ParticleConfig
    // ==========================================

    public String shape = "CIRCLE";
    public float lifetimeMin = 0.5f;
    public float lifetimeMax = 1.5f;
    public float speedMin = 20f;
    public float speedMax = 80f;
    public float gravity = 0f;
    public float startSize = 4f;
    public float endSize = 1f;
    public Color startColor = Color.WHITE;
    public Color endColor = new Color(255, 255, 255, 0);
    public boolean fadeOut = true;

    // ==========================================
    // RUNTIME STATE (transient — excluded from JSON)
    // ==========================================

    /** Accumulator for auto-emit framerate-independent emission. */
    private transient float emitAccumulator = 0f;

    // ==========================================
    // PUBLIC API — Script-triggered emission
    // ==========================================

    /**
     * Emits a burst of particles at a given world position.
     * Call from any script via:
     * {@code GetComponent(ParticleEffectComponent.class).emitBurst(x, y);}
     */
    public void emitBurst(float x, float y) {
        ParticleConfig cfg = buildConfig();
        ParticleEmitter.emitBurst(cfg, burstCount, x, y);
    }

    /**
     * Emits a burst of particles at the parent GameObject's position.
     */
    public void emitBurst(GameObject parent) {
        if (parent == null) return;
        emitBurst(parent.getGameObject_XPos(), parent.getGameObject_YPos());
    }

    /**
     * Emits particles in a specific direction at a given position.
     *
     * @param angle  direction in radians (0 = right, -PI/2 = up)
     * @param spread spread angle in radians
     */
    public void emitDirectional(float x, float y, float angle, float spread) {
        ParticleConfig cfg = buildConfig();
        ParticleEmitter.emitDirectional(cfg, burstCount, x, y, angle, spread);
    }

    /**
     * Emits particles in a specific direction at the parent's position.
     */
    public void emitDirectional(GameObject parent, float angle, float spread) {
        if (parent == null) return;
        emitDirectional(parent.getGameObject_XPos(), parent.getGameObject_YPos(), angle, spread);
    }

    // ==========================================
    // ScriptObject LIFECYCLE
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        if (!emitOnUpdate || burstCount <= 0) return;

        float px = parent.getGameObject_XPos();
        float py = parent.getGameObject_YPos();

        // An emitter whose particles can't reach the view doesn't emit.
        if (!canReachView(px, py)) {
            emitAccumulator = 0f;
            return;
        }

        // Accumulate time for framerate-independent auto-emission
        float dt = 1f / 60f; // GameLoop runs at fixed 60 Hz, so this matches deltaSec
        emitAccumulator += particlesPerSecond * dt;

        while (emitAccumulator >= burstCount) {
            ParticleConfig cfg = buildConfig();
            ParticleEmitter.emitBurst(cfg, burstCount, px, py);
            emitAccumulator -= burstCount;
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Particles are rendered globally by GamePanel/StandalonePlayer,
        // not per-component. Nothing to do here.
    }

    /**
     * Execution order set to a low value so auto-emission runs early
     * in the update phase.
     */
    @Override
    public int getExecutionOrder() { return -20; }

    @Override
    public int getRenderOrder() { return 0; }

    // ==========================================
    // INTERNAL
    // ==========================================

    /**
     * Builds a ParticleConfig from the current inspector field values.
     * A new config is created each call — the cost is negligible since it's
     * just copying primitives and object references.
     */
    /**
     * True if particles emitted at (x, y) could appear on screen: the point is
     * within the camera view grown by how far a particle can travel.
     * With no camera, everything counts as visible.
     */
    private boolean canReachView(float x, float y) {
        engine.Camera cam = engine.Camera.getCurrent();
        if (cam == null) return true;
        float zoom = cam.getZoom() > 0 ? cam.getZoom() : 1f;
        float life = Math.max(lifetimeMin, lifetimeMax);
        float reach = Math.max(speedMin, speedMax) * life
            + 0.5f * Math.abs(gravity) * life * life
            + Math.max(startSize, endSize);
        float left = cam.getX() - reach;
        float top = cam.getY() - reach;
        float right = cam.getX() + cam.getViewportWidth() / zoom + reach;
        float bottom = cam.getY() + cam.getViewportHeight() / zoom + reach;
        return x >= left && x <= right && y >= top && y <= bottom;
    }

    private ParticleConfig buildConfig() {
        ParticleConfig cfg = new ParticleConfig();
        try {
            cfg.shape = ParticleShape.valueOf(shape.toUpperCase());
        } catch (IllegalArgumentException e) {
            cfg.shape = ParticleShape.CIRCLE;
        }
        cfg.lifetimeMin = lifetimeMin;
        cfg.lifetimeMax = lifetimeMax;
        cfg.speedMin = speedMin;
        cfg.speedMax = speedMax;
        cfg.gravity = gravity;
        cfg.startSize = startSize;
        cfg.endSize = endSize;
        cfg.startColor = startColor;
        cfg.endColor = endColor;
        cfg.fadeOut = fadeOut;
        return cfg;
    }
}