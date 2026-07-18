package engine;

import java.util.Random;

public final class MathUtils {
    
    // Reusable random instance to prevent memory overhead
    private static final Random random = new Random();

    // Private constructor prevents users from creating an instance of this static class
    private MathUtils() {}

    // ==========================================
    // INTERPOLATION & CLAMPING
    // ==========================================

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * clamp01(t);
    }

    public static float clamp(float value, float min, float max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }

    public static float clamp01(float value) {
        return clamp(value, 0.0f, 1.0f);
    }

    // ==========================================
    // GEOMETRY & DISTANCE
    // ==========================================

    public static float distance(float x1, float y1, float x2, float y2) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
    
    public static float distance(GameObject a, GameObject b) {
        if (a == null || b == null) return 0f;
        return distance(a.getGameObject_XPos(), a.getGameObject_YPos(), 
                        b.getGameObject_XPos(), b.getGameObject_YPos());
    }

    // ==========================================
    // VALUES & REMAPPING
    // ==========================================

    public static float remap(float value, float from1, float to1, float from2, float to2) {
        return (value - from1) / (to1 - from1) * (to2 - from2) + from2;
    }

    // ==========================================
    // RANDOM GENERATION
    // ==========================================

    public static float randomRange(float min, float max) {
        return min + random.nextFloat() * (max - min);
    }

    public static int randomRangeInt(int min, int max) {
        return random.nextInt((max - min) + 1) + min;
    }
}