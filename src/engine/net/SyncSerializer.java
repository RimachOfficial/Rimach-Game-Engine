package engine.net;

import engine.ScriptObject;
import java.awt.Color;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Reflection-based utility that auto-serializes public fields of {@link ScriptObject}
 * components for network synchronization.
 * <p>
 * Works with the convention: <em>"Use public fields for inspector exposure"</em>.
 * Any public non-static, non-transient, non-final field of these types is
 * automatically syncable:
 * </p>
 * <ul>
 *   <li>{@code int}, {@code float}, {@code double}, {@code long}, {@code short}, {@code byte}, {@code boolean}</li>
 *   <li>{@link String}</li>
 *   <li>{@link Color} (serialized as hex {@code #AARRGGBB})</li>
 *   <li>{@code int[]}, {@code float[]} (encoded with length prefix)</li>
 * </ul>
 *
 * <p>Components with complex field types (e.g. {@code HashMap<String, AnimationClip>})
 * should override {@link ScriptObject#writeSyncData(PacketBuffer)} and
 * {@link ScriptObject#readSyncData(PacketBuffer)} to handle custom serialization.</p>
 *
 * <p>Thread-safety: Not thread-safe. Call from the main game thread only.</p>
 */
public final class SyncSerializer {

    private SyncSerializer() {}

    /**
     * Writes all syncable public fields of the given script object into the buffer.
     * The format is: [fieldCount, typeId, name, value...]×N
     *
     * @param script the component to serialize
     * @param buf    the target buffer
     * @throws IllegalArgumentException if a field type is not supported
     */
    public static void serialize(ScriptObject script, PacketBuffer buf) {
        List<Field> syncFields = getSyncableFields(script.getClass());
        buf.writeInt(syncFields.size());

        for (Field f : syncFields) {
            try {
                String name = f.getName();
                Class<?> type = f.getType();

                if (type == int.class) {
                    buf.writeByte(TYPE_INT);
                    buf.writeString(name);
                    buf.writeInt(f.getInt(script));
                } else if (type == float.class) {
                    buf.writeByte(TYPE_FLOAT);
                    buf.writeString(name);
                    buf.writeFloat(f.getFloat(script));
                } else if (type == double.class) {
                    buf.writeByte(TYPE_DOUBLE);
                    buf.writeString(name);
                    double val = f.getDouble(script);
                    buf.writeFloat((float) val); // transmit as float precision
                } else if (type == boolean.class) {
                    buf.writeByte(TYPE_BOOLEAN);
                    buf.writeString(name);
                    buf.writeByte(f.getBoolean(script) ? (byte) 1 : (byte) 0);
                } else if (type == long.class) {
                    buf.writeByte(TYPE_LONG);
                    buf.writeString(name);
                    buf.writeDouble((double) f.getLong(script));
                } else if (type == short.class) {
                    buf.writeByte(TYPE_SHORT);
                    buf.writeString(name);
                    buf.writeInt(f.getShort(script));
                } else if (type == byte.class) {
                    buf.writeByte(TYPE_BYTE);
                    buf.writeString(name);
                    buf.writeByte(f.getByte(script));
                } else if (type == String.class) {
                    buf.writeByte(TYPE_STRING);
                    buf.writeString(name);
                    String val = (String) f.get(script);
                    buf.writeString(val != null ? val : "");
                } else if (type == Color.class) {
                    buf.writeByte(TYPE_COLOR);
                    buf.writeString(name);
                    Color val = (Color) f.get(script);
                    buf.writeString(colorToHex(val));
                } else if (type == int[].class) {
                    buf.writeByte(TYPE_INT_ARRAY);
                    buf.writeString(name);
                    int[] val = (int[]) f.get(script);
                    buf.writeInt(val != null ? val.length : 0);
                    if (val != null) {
                        for (int v : val) buf.writeInt(v);
                    }
                } else if (type == float[].class) {
                    buf.writeByte(TYPE_FLOAT_ARRAY);
                    buf.writeString(name);
                    float[] val = (float[]) f.get(script);
                    buf.writeInt(val != null ? val.length : 0);
                    if (val != null) {
                        for (float v : val) buf.writeFloat(v);
                    }
                } else if (type == boolean[].class) {
                    buf.writeByte(TYPE_BOOL_ARRAY);
                    buf.writeString(name);
                    boolean[] val = (boolean[]) f.get(script);
                    buf.writeInt(val != null ? val.length : 0);
                    if (val != null) {
                        for (boolean v : val) buf.writeByte(v ? (byte) 1 : (byte) 0);
                    }
                }
                // Other types are silently skipped
            } catch (IllegalAccessException e) {
                // Should not happen with public fields
                System.err.println("[SyncSerializer] Cannot access field " + f.getName() + ": " + e.getMessage());
            }
        }
    }

    /**
     * Reads syncable public fields from the buffer and applies them to the given
     * script object. Matches fields by name.
     *
     * @param script the component to deserialize into
     * @param buf    the source buffer
     */
    public static void deserialize(ScriptObject script, PacketBuffer buf) {
        int fieldCount = buf.readInt();

        for (int i = 0; i < fieldCount; i++) {
            byte typeId = buf.readByte();
            String name = buf.readString();

            try {
                Field field = findField(script.getClass(), name);
                if (field == null) {
                    // Skip unknown field value
                    skipValue(buf, typeId);
                    continue;
                }

                switch (typeId) {
                    case TYPE_INT:
                        field.setInt(script, buf.readInt());
                        break;
                    case TYPE_FLOAT:
                        field.setFloat(script, buf.readFloat());
                        break;
                    case TYPE_DOUBLE:
                        field.setDouble(script, buf.readFloat());
                        break;
                    case TYPE_BOOLEAN:
                        field.setBoolean(script, buf.readByte() != 0);
                        break;
                    case TYPE_LONG:
                        field.setLong(script, (long) buf.readDouble());
                        break;
                    case TYPE_SHORT:
                        field.setShort(script, (short) buf.readInt());
                        break;
                    case TYPE_BYTE:
                        field.setByte(script, buf.readByte());
                        break;
                    case TYPE_STRING:
                        field.set(script, buf.readString());
                        break;
                    case TYPE_COLOR:
                        field.set(script, parseHexColor(buf.readString()));
                        break;
                    case TYPE_INT_ARRAY: {
                        int len = buf.readInt();
                        int[] arr = new int[len];
                        for (int j = 0; j < len; j++) arr[j] = buf.readInt();
                        field.set(script, arr);
                        break;
                    }
                    case TYPE_FLOAT_ARRAY: {
                        int len = buf.readInt();
                        float[] arr = new float[len];
                        for (int j = 0; j < len; j++) arr[j] = buf.readFloat();
                        field.set(script, arr);
                        break;
                    }
                    case TYPE_BOOL_ARRAY: {
                        int len = buf.readInt();
                        boolean[] arr = new boolean[len];
                        for (int j = 0; j < len; j++) arr[j] = buf.readByte() != 0;
                        field.set(script, arr);
                        break;
                    }
                    default:
                        skipValue(buf, typeId);
                        break;
                }
            } catch (IllegalAccessException e) {
                skipValue(buf, typeId);
            }
        }
    }

    // ==========================================
    // TYPE IDENTIFIERS
    // ==========================================

    private static final byte TYPE_INT        = 0x01;
    private static final byte TYPE_FLOAT      = 0x02;
    private static final byte TYPE_DOUBLE     = 0x03;
    private static final byte TYPE_BOOLEAN    = 0x04;
    private static final byte TYPE_LONG       = 0x05;
    private static final byte TYPE_SHORT      = 0x06;
    private static final byte TYPE_BYTE       = 0x07;
    private static final byte TYPE_STRING     = 0x08;
    private static final byte TYPE_COLOR      = 0x09;
    private static final byte TYPE_INT_ARRAY  = 0x0A;
    private static final byte TYPE_FLOAT_ARRAY= 0x0B;
    private static final byte TYPE_BOOL_ARRAY = 0x0C;

    // ==========================================
    // HELPERS
    // ==========================================

    /**
     * Returns all public non-static, non-transient, non-final fields of syncable types.
     */
    private static List<Field> getSyncableFields(Class<?> clazz) {
        List<Field> result = new ArrayList<>();
        for (Field f : clazz.getFields()) {
            int mod = f.getModifiers();
            if (Modifier.isStatic(mod)) continue;
            if (Modifier.isTransient(mod)) continue;
            if (Modifier.isFinal(mod)) continue;
            if (isSyncableType(f.getType())) {
                result.add(f);
            }
        }
        return result;
    }

    /**
     * Returns true if the type is supported by the auto-sync system.
     */
    private static boolean isSyncableType(Class<?> type) {
        return type == int.class || type == float.class || type == double.class
            || type == boolean.class || type == long.class || type == short.class
            || type == byte.class || type == String.class || type == Color.class
            || type == int[].class || type == float[].class || type == boolean[].class;
    }

    /**
     * Finds a field by name in the class hierarchy.
     */
    private static Field findField(Class<?> clazz, String name) {
        Class<?> c = clazz;
        while (c != null) {
            try {
                Field f = c.getField(name);
                int mod = f.getModifiers();
                if (Modifier.isPublic(mod) && !Modifier.isStatic(mod) && !Modifier.isTransient(mod)) {
                    return f;
                }
                return null; // found but wrong modifiers
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    /**
     * Skips a value of the given type in the buffer.
     */
    private static void skipValue(PacketBuffer buf, byte typeId) {
        switch (typeId) {
            case TYPE_BYTE:
            case TYPE_BOOLEAN:
                buf.readByte();
                break;
            case TYPE_SHORT:
                buf.readInt();
                break;
            case TYPE_INT:
                buf.readInt();
                break;
            case TYPE_FLOAT:
                buf.readFloat();
                break;
            case TYPE_DOUBLE:
            case TYPE_LONG:
                buf.readDouble();
                break;
            case TYPE_STRING:
            case TYPE_COLOR:
                buf.readString();
                break;
            case TYPE_INT_ARRAY: {
                int len = buf.readInt();
                for (int j = 0; j < len; j++) buf.readInt();
                break;
            }
            case TYPE_FLOAT_ARRAY: {
                int len = buf.readInt();
                for (int j = 0; j < len; j++) buf.readFloat();
                break;
            }
            case TYPE_BOOL_ARRAY: {
                int len = buf.readInt();
                for (int j = 0; j < len; j++) buf.readByte();
                break;
            }
        }
    }

    /**
     * Converts a Color to #AARRGGBB hex string.
     */
    public static String colorToHex(Color c) {
        if (c == null) return "#00000000";
        return String.format("#%02X%02X%02X%02X", c.getAlpha(), c.getRed(), c.getGreen(), c.getBlue());
    }

    /**
     * Parses a #AARRGGBB or #RRGGBB hex string to Color.
     */
    public static Color parseHexColor(String hex) {
        if (hex == null || hex.isEmpty() || !hex.startsWith("#")) {
            return Color.WHITE;
        }
        try {
            if (hex.length() == 9) {
                int argb = Integer.parseUnsignedInt(hex.substring(1), 16);
                int alpha = (argb >> 24) & 0xFF;
                int red   = (argb >> 16) & 0xFF;
                int green = (argb >> 8) & 0xFF;
                int blue  = argb & 0xFF;
                return new Color(red, green, blue, alpha);
            } else if (hex.length() == 7) {
                return Color.decode(hex);
            }
        } catch (NumberFormatException ignored) {}
        return Color.WHITE;
    }
}