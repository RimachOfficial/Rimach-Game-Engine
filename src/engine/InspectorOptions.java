package engine;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Shows a public {@code String} script field as a dropdown in the inspector.
 * <pre>{@code
 * @InspectorOptions({"TOP_LEFT", "TOP_RIGHT", "CENTER"})
 * public String anchor = "TOP_RIGHT";
 * }</pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface InspectorOptions {
    /** The choices, in dropdown order. */
    String[] value();
}
