package components;

import engine.GameObject;
import engine.LightSystem;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Native component that acts as a dynamic point-light source for the
 * darkness overlay system ({@link engine.LightSystem}).
 * <p>
 * Attach this to any GameObject to cast a circular light that subtracts
 * darkness from the ambient overlay. Supports flicker, tinting, and
 * configurable radius/intensity.
 * </p>
 *
 * <h3>Inspector Fields</h3>
 * <ul>
 *   <li>{@code radius} — base radius of the light circle in world pixels</li>
 *   <li>{@code intensity} — brightness scale 0.0–1.0 (how strongly this light pushes back darkness)</li>
 *   <li>{@code color} — tint colour applied over the lit area</li>
 *   <li>{@code flicker} — enable a flame-like brightness flicker for fire/torch effects</li>
 *   <li>{@code flickerSpeed} — frequency of the flicker oscillation</li>
 *   <li>{@code flickerAmount} — how far the brightness dips (0.0 = none, 0.1 = up to 10% dimmer)</li>
 * </ul>
 */
public class LightComponent implements ScriptObject {

    /** Base radius of the light circle in world pixels. */
    public float radius = 200f;

    /**
     * Brightness scale 0.0–1.0. How strongly this light pushes back the
     * ambient darkness. 1.0 = fully reveals the area inside the radius.
     */
    public float intensity = 1.0f;

    /** Tint colour applied to the lit area. Default is white (no tint). */
    public Color color = Color.WHITE;

    /** If true, the brightness flickers like a flame (see {@link #getEffectiveIntensity()}). */
    public boolean flicker = false;

    /** Frequency of the flicker oscillation (higher = faster flicker). */
    public float flickerSpeed = 5f;

    /**
     * How far the flicker dims the light. A value of 0.1 means the
     * brightness dips by up to 10% below {@link #intensity}. Range 0.0–1.0.
     */
    public float flickerAmount = 0.1f;

    /** If true, this light casts dynamic shadows from colliders within its radius. */
    public boolean castShadows = true;

    // ==========================================
    // EFFECTIVE RADIUS AND BRIGHTNESS (with optional flicker)
    // ==========================================

    /**
     * Returns the radius to light this frame. Flicker never changes it, so
     * the light's prepared shading (see {@link engine.LightSystem}) stays
     * valid while the light flickers.
     *
     * @return the radius of this light's circle
     */
    public float getEffectiveRadius() {
        return radius;
    }

    /**
     * Returns the brightness to light with this frame. With {@link #flicker}
     * on it dips smoothly below {@link #intensity}, by up to
     * {@link #flickerAmount} of it, like a flame.
     * <p>
     * Uses the system clock for the phase so the flicker animates
     * independently of the script lifecycle. Called on the rendering thread.
     * </p>
     *
     * @return the brightness, between {@code intensity * (1 - flickerAmount)} and {@code intensity}
     */
    public float getEffectiveIntensity() {
        if (!flicker || flickerAmount <= 0f || flickerSpeed <= 0f) {
            return intensity;
        }
        double t = System.currentTimeMillis() * 0.001 * flickerSpeed;
        // Two unrelated waves read as a flame rather than a steady pulse
        float wave = (float) (0.5 + 0.25 * Math.sin(t) + 0.25 * Math.sin(t * 2.37 + 1.3));
        float amount = Math.min(1f, flickerAmount);
        return intensity * (1f - amount * wave);
    }

    // ==========================================
    // SCRIPTOBJECT LIFECYCLE
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        // no per-frame logic needed; all work is in Render() + LightSystem.render()
    }

    /**
     * Registers this light with {@link engine.LightSystem} during the
     * {@code Render} phase so the darkness overlay can draw bright spots
     * at the correct world-to-screen position.
     * <p>
     * Returns {@link Integer#MAX_VALUE} so this component renders as late
     * as possible, after all other scene content.
     * </p>
     */
    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        LightSystem.registerLight(this, parent);
    }

    /**
     * Returns {@link Integer#MAX_VALUE} so this component renders as late
     * as possible during the {@code Render} phase, ensuring the light
     * overlay is drawn after all other scene content.
     */
    @Override
    public int getRenderOrder() {
        return Integer.MAX_VALUE;
    }
}