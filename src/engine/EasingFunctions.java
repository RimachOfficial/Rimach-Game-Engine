package engine;

/**
 * A collection of standard easing (interpolation) functions.
 * <p>
 * All methods take a normalized time value {@code t} in [0, 1]
 * and return the eased value (also in [0, 1] for standard curves,
 * though elastic/back functions may overshoot).
 * </p>
 * 
 * <p>Usage example:
 * <pre>{@code
 * float t = 0.5f;
 * float eased = EasingFunctions.easeOutBounce(t);
 * float x = MathUtils.lerp(0f, 100f, eased);
 * }</pre>
 * </p>
 */
public final class EasingFunctions {

    private EasingFunctions() {} // prevent instantiation

    // ==========================================
    // QUADRATIC
    // ==========================================

    public static float easeInQuad(float t) {
        return t * t;
    }

    public static float easeOutQuad(float t) {
        return t * (2f - t);
    }

    public static float easeInOutQuad(float t) {
        if (t < 0.5f) {
            return 2f * t * t;
        } else {
            return -1f + (4f - 2f * t) * t;
        }
    }

    // ==========================================
    // CUBIC
    // ==========================================

    public static float easeInCubic(float t) {
        return t * t * t;
    }

    public static float easeOutCubic(float t) {
        t -= 1f;
        return t * t * t + 1f;
    }

    public static float easeInOutCubic(float t) {
        if (t < 0.5f) {
            return 4f * t * t * t;
        } else {
            t = 2f * t - 2f;
            return 0.5f * t * t * t + 1f;
        }
    }

    // ==========================================
    // SINE
    // ==========================================

    public static float easeInSine(float t) {
        return 1f - (float) Math.cos(t * Math.PI * 0.5f);
    }

    public static float easeOutSine(float t) {
        return (float) Math.sin(t * Math.PI * 0.5f);
    }

    public static float easeInOutSine(float t) {
        return 0.5f * (1f - (float) Math.cos(Math.PI * t));
    }

    // ==========================================
    // BOUNCE
    // ==========================================

    public static float easeInBounce(float t) {
        return 1f - easeOutBounce(1f - t);
    }

    public static float easeOutBounce(float t) {
        if (t < 1f / 2.75f) {
            return 7.5625f * t * t;
        } else if (t < 2f / 2.75f) {
            t -= 1.5f / 2.75f;
            return 7.5625f * t * t + 0.75f;
        } else if (t < 2.5f / 2.75f) {
            t -= 2.25f / 2.75f;
            return 7.5625f * t * t + 0.9375f;
        } else {
            t -= 2.625f / 2.75f;
            return 7.5625f * t * t + 0.984375f;
        }
    }

    public static float easeInOutBounce(float t) {
        if (t < 0.5f) {
            return 0.5f * easeInBounce(t * 2f);
        } else {
            return 0.5f * easeOutBounce(t * 2f - 1f) + 0.5f;
        }
    }

    // ==========================================
    // ELASTIC
    // ==========================================

    public static float easeInElastic(float t) {
        if (t == 0f || t == 1f) return t;
        float s = 0.3f / 4f * (float) (2f * Math.PI) / (float) Math.asin(1f);
        float p = 0.3f;
        t -= 1f;
        return -(float) Math.pow(2f, 10f * t) * (float) Math.sin((t - s) * (2f * Math.PI) / p);
    }

    public static float easeOutElastic(float t) {
        if (t == 0f || t == 1f) return t;
        float s = 0.3f / 4f * (float) (2f * Math.PI) / (float) Math.asin(1f);
        float p = 0.3f;
        return (float) Math.pow(2f, -10f * t) * (float) Math.sin((t - s) * (2f * Math.PI) / p) + 1f;
    }

    public static float easeInOutElastic(float t) {
        if (t == 0f || t == 1f) return t;
        if (t < 0.5f) {
            return 0.5f * easeInElastic(t * 2f);
        } else {
            return 0.5f * easeOutElastic(t * 2f - 1f) + 0.5f;
        }
    }

    // ==========================================
    // BACK (overshoot)
    // ==========================================

    private static final float BACK_S = 1.70158f;

    public static float easeInBack(float t) {
        return t * t * ((BACK_S + 1f) * t - BACK_S);
    }

    public static float easeOutBack(float t) {
        t -= 1f;
        return t * t * ((BACK_S + 1f) * t + BACK_S) + 1f;
    }

    public static float easeInOutBack(float t) {
        float s = BACK_S * 1.525f;
        if (t < 0.5f) {
            t *= 2f;
            return 0.5f * (t * t * ((s + 1f) * t - s));
        } else {
            t = t * 2f - 2f;
            return 0.5f * (t * t * ((s + 1f) * t + s) + 2f);
        }
    }

    // ==========================================
    // QUARTIC & QUINTIC (common extras)
    // ==========================================

    public static float easeInQuart(float t) {
        return t * t * t * t;
    }

    public static float easeOutQuart(float t) {
        t -= 1f;
        return -(t * t * t * t - 1f);
    }

    public static float easeInQuint(float t) {
        return t * t * t * t * t;
    }

    public static float easeOutQuint(float t) {
        t -= 1f;
        return t * t * t * t * t + 1f;
    }

    // ==========================================
    // EXPONENTIAL
    // ==========================================

    public static float easeInExpo(float t) {
        return t == 0f ? 0f : (float) Math.pow(2f, 10f * (t - 1f));
    }

    public static float easeOutExpo(float t) {
        return t == 1f ? 1f : 1f - (float) Math.pow(2f, -10f * t);
    }
}