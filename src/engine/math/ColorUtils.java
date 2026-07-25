package engine.math;

import java.awt.Color;

/**
 * Static color parsing utilities.
 * <p>
 * Supports three input formats:
 * <ul>
 *   <li>{@code java.awt.Color[r=255,g=255,b=255]} — full toString() format</li>
 *   <li>{@code [r=255,g=255,b=255]} — abbreviated bracket format</li>
 *   <li>{@code #RRGGBB} or {@code #AARRGGBB} — hex format (with or without #)</li>
 * </ul>
 * Returns a specified fallback color on parse failure.
 */
public final class ColorUtils {

    private ColorUtils() {}

    /**
     * Converts a Color to a hex string for display in the inspector.
     */
    public static String colorToHex(Color color) {
        if (color == null) return "#FFFFFF";
        return String.format("#%02X%02X%02X", color.getRed(), color.getGreen(), color.getBlue());
    }

    /**
     * Parses a hex color string to a Color object.
     * Returns the given fallback color if parsing fails.
     *
     * @param hex      the hex color string (with or without leading #)
     * @param fallback the color to return if parsing fails
     * @return the parsed Color, or {@code fallback} on failure
     */
    public static Color parseHexOrFallback(String hex, Color fallback) {
        if (hex == null || hex.isBlank()) return fallback;
        String cleaned = hex.trim();
        if (!cleaned.startsWith("#")) {
            cleaned = "#" + cleaned;
        }
        try {
            return Color.decode(cleaned);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * Parses a color string to a Color object.
     */
    public static Color parseColorText(String text) {
        if (text == null || text.isBlank()) return Color.WHITE;
        String cleaned = text.trim();

        // Format 1: java.awt.Color[r=255,g=255,b=255]
        if (cleaned.startsWith("java.awt.Color[r=") || cleaned.startsWith("[r=")) {
            try {
                String inner;
                if (cleaned.startsWith("java.awt.Color[")) {
                    inner = cleaned.substring("java.awt.Color[".length());
                } else {
                    inner = cleaned.substring(1);
                }
                if (inner.endsWith("]")) {
                    inner = inner.substring(0, inner.length() - 1);
                }
                String[] parts = inner.split(",");
                int r = 0, g = 0, b = 0, a = 255;
                for (String part : parts) {
                    part = part.trim();
                    if (part.startsWith("r=")) r = Integer.parseInt(part.substring(2));
                    else if (part.startsWith("g=")) g = Integer.parseInt(part.substring(2));
                    else if (part.startsWith("b=")) b = Integer.parseInt(part.substring(2));
                    else if (part.startsWith("a=")) a = Integer.parseInt(part.substring(2));
                }
                return new Color(r, g, b, a);
            } catch (Exception e) {
                // Fall through to hex parsing
            }
        }

        return parseHexColor(cleaned);
    }

    /**
     * Returns true if the field is a String-typed color field (hexColor, bgHexColor, textHexColor).
     */
    public static boolean isHexColorField(java.lang.reflect.Field field) {
        if (field.getType() != String.class) return false;
        String name = field.getName();
        return name.equals("hexColor") || name.equals("bgHexColor") || name.equals("textHexColor");
    }

    private static Color parseHexColor(String hex) {
        return parseHexOrFallback(hex, Color.WHITE);
    }
}