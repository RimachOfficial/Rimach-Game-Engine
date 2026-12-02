package engine;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Shows a public {@code float} script field as a slider in the inspector.
 * <pre>{@code
 * @InspectorRange(min = 0f, max = 3f, step = 0.01f)
 * public float hudScale = 1.0f;
 * }</pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface InspectorRange {
    /** Smallest value. */
    float min();
    /** Largest value. */
    float max();
    /** Slider step. */
    float step() default 0.01f;
}
