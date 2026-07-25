package engine.particles;

import java.awt.Color;

/**
 * Configuration for a particle burst/call.
 * All fields are public for easy mutation before emission.
 */
public class ParticleConfig {

    public ParticleShape shape = ParticleShape.CIRCLE;
    public float lifetimeMin = 0.5f;
    public float lifetimeMax = 1.5f;
    public float speedMin = 20f;
    public float speedMax = 80f;
    public float gravity = 0f;            // Pixels/sec² (positive = downward)
    public float startSize = 4f;
    public float endSize = 1f;
    public Color startColor = Color.WHITE;
    public Color endColor = new Color(255, 255, 255, 0);
    public String texturePath = null;     // Optional (not yet implemented)
    public boolean fadeOut = true;

    public ParticleConfig() {}
}
