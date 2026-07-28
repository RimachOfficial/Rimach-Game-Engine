package engine.net;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Binary protocol buffer wrapping {@link ByteBuffer} for tight network serialization.
 * <p>
 * All integers are written in network byte order (BIG_ENDIAN).
 * Packet types are defined as byte constants.
 * </p>
 */
public final class PacketBuffer {

    // ==========================================
    // PACKET TYPE HEADERS (single byte)
    // ==========================================

    /** Client requests to join the server. */
    public static final byte JOIN_REQ     = 0x01;

    /** Server acknowledges a client join, includes assigned netId. */
    public static final byte JOIN_ACK     = 0x02;

    /** Client sends input intents (keyboard/mouse snapshot). */
    public static final byte CLIENT_INPUT = 0x03;

    /** Server broadcasts world state snapshot to all clients. */
    public static final byte WORLD_SNAPSHOT = 0x04;

    /** Server broadcasts global state (day-night time, etc.). */
    public static final byte GLOBAL_STATE = 0x05;

    // ==========================================
    // FIELDS
    // ==========================================

    private final ByteBuffer buf;

    // ==========================================
    // CONSTRUCTORS
    // ==========================================

    /** Creates a PacketBuffer with the given backing {@link ByteBuffer}. */
    public PacketBuffer(ByteBuffer buf) {
        this.buf = buf;
        this.buf.order(ByteOrder.BIG_ENDIAN);
    }

    /** Creates a PacketBuffer with a fresh heap buffer of the given capacity. */
    public PacketBuffer(int capacity) {
        this(ByteBuffer.allocate(capacity));
    }

    /** Creates a PacketBuffer wrapping the given raw bytes. */
    public static PacketBuffer wrap(byte[] data) {
        return new PacketBuffer(ByteBuffer.wrap(data));
    }

    // ==========================================
    // READ METHODS
    // ==========================================

    /** Reads the packet type header byte without advancing the position. */
    public byte peekType() {
        if (buf.capacity() < 1) return -1;
        return buf.get(0);
    }

    /** Reads a single byte. */
    public byte readByte() {
        return buf.get();
    }

    /** Reads an unsigned byte as an int (0–255). */
    public int readUnsignedByte() {
        return buf.get() & 0xFF;
    }

    /** Reads a 4-byte big-endian int. */
    public int readInt() {
        return buf.getInt();
    }

    /** Reads a 4-byte big-endian float. */
    public float readFloat() {
        return buf.getFloat();
    }

    /**
     * Reads a UTF-8 string prefixed by a 2-byte unsigned length.
     * Maximum string length is 65535 bytes.
     */
    public String readString() {
        int len = buf.getShort() & 0xFFFF;
        if (len == 0) return "";
        byte[] bytes = new byte[len];
        buf.get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    // ==========================================
    // WRITE METHODS
    // ==========================================

    /** Writes a single byte (typically a packet type header). */
    public PacketBuffer writeByte(byte b) {
        buf.put(b);
        return this;
    }

    /** Writes a 4-byte big-endian int. */
    public PacketBuffer writeInt(int v) {
        buf.putInt(v);
        return this;
    }

    /** Writes a 4-byte big-endian float. */
    public PacketBuffer writeFloat(float v) {
        buf.putFloat(v);
        return this;
    }

    /**
     * Writes a UTF-8 string prefixed by a 2-byte unsigned length.
     * Truncates to 65535 bytes max if the encoded payload exceeds that.
     */
    public PacketBuffer writeString(String s) {
        if (s == null || s.isEmpty()) {
            buf.putShort((short) 0);
            return this;
        }
        byte[] encoded = s.getBytes(StandardCharsets.UTF_8);
        int len = Math.min(encoded.length, 65535);
        buf.putShort((short) len);
        buf.put(encoded, 0, len);
        return this;
    }

    // ==========================================
    // UTILITY
    // ==========================================

    /** Returns the underlying ByteBuffer (for preparing DatagramPacket payloads). */
    public ByteBuffer getBuffer() {
        return buf;
    }

    /** Returns the backing byte array (must call flip() first for reads). */
    public byte[] toByteArray() {
        buf.flip();
        byte[] out = new byte[buf.remaining()];
        buf.get(out);
        return out;
    }

    /** Flips the buffer for writing into a DatagramPacket (limit = position, position = 0). */
    public PacketBuffer flip() {
        buf.flip();
        return this;
    }

    /** Rewinds the buffer (position = 0, limit unchanged). */
    public PacketBuffer rewind() {
        buf.rewind();
        return this;
    }

    /** Clears the buffer (position = 0, limit = capacity). */
    public PacketBuffer clear() {
        buf.clear();
        return this;
    }

    /** Returns the current position in the buffer. */
    public int position() {
        return buf.position();
    }

    /** Returns the remaining byte count (limit - position). */
    public int remaining() {
        return buf.remaining();
    }

    /** Returns the total capacity. */
    public int capacity() {
        return buf.capacity();
    }
}