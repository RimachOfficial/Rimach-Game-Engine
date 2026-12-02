package engine.net;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Binary protocol buffer wrapping {@link ByteBuffer} for tight network serialization.
 * <p>
 * All integers are written in network byte order (BIG_ENDIAN).
 * Packet types are defined as byte constants.
 * </p>
 *
 * <h3>Thread Safety</h3>
 * This class is NOT thread-safe. Each thread should use its own instance
 * or external synchronization.
 */
public final class PacketBuffer {

    // ==========================================
    // NETWORK CONSTANTS (protocol-level only)
    // ==========================================

    /** Threshold for pre-assigned network IDs. */
    public static final int THRESHOLD_PREASSIGNED = 1000;

    /** Maximum safe UDP packet size (64 KB). */
    public static final int MAX_PACKET_SIZE = 65507;

    // ==========================================
    // PACKET TYPE HEADERS (single byte)
    // ==========================================

    /** Client requests to join the server. */
    public static final byte JOIN_REQ         = 0x01;
    /** Server acknowledges a client join, includes assigned netId. */
    public static final byte JOIN_ACK         = 0x02;
    /** Client sends input intents (keyboard/mouse snapshot). */
    public static final byte CLIENT_INPUT     = 0x03;
    /** Server broadcasts world state snapshot to all clients. */
    public static final byte WORLD_SNAPSHOT   = 0x04;
    /** Server broadcasts global state (day-night time, etc.). */
    public static final byte GLOBAL_STATE     = 0x05;
    /** Server broadcasts component state data for a single networked entity. */
    public static final byte COMPONENT_STATE  = 0x06;

    /**
     * Server broadcasts multiple component states in a single packet.
     * Format: header(1) + count(4) + [netId(4) + classNameLen(2) + className(N) + fieldDataLen(4) + fieldData(N)]×N
     */
    public static final byte COMPONENT_STATE_BATCH = 0x07;
    /** Client sends a ping request with a client timestamp; server echoes it back. */
    public static final byte PING                   = 0x08;
    /** Server replies to a ping, echoing the client's original timestamp for RTT measurement. */
    public static final byte PING_ACK               = 0x09;

    // ==========================================
    // PACKET SIZE CONSTANTS (bytes)
    // ==========================================

    /** Size of a CLIENT_INPUT packet: header(1) + netId(4) + x(4) + y(4) + keyMask(4) + mouseMask(4) + mouseX(4) + mouseY(4). */
    public static final int CLIENT_INPUT_SIZE = 29;

    /** Size of a JOIN_ACK packet without a spawn point: header(1) + netId(4). */
    public static final int JOIN_ACK_SIZE = 5;

    /** Size of a JOIN_ACK packet with a spawn point: header(1) + netId(4) + x(4) + y(4). */
    public static final int JOIN_ACK_WITH_SPAWN_SIZE = 13;

    /** Size of a GLOBAL_STATE packet: header(1) + time(4). */
    public static final int GLOBAL_STATE_SIZE = 5;

    /** Size of a PING / PING_ACK packet: header(1) + sentTime(8). */
    public static final int PING_SIZE = 9;

    /** Per-entity size in a WORLD_SNAPSHOT: netId(4) + x(4) + y(4). */
    public static final int SNAPSHOT_ENTRY_SIZE = 12;

    // ==========================================
    // DECODED PAYLOADS (inner classes)
    // ==========================================

    /** Decoded payload of a COMPONENT_STATE packet. */
    public static final class ComponentStateData {
        /** The networked entity's ID. */
        public final int netId;
        /** Fully-qualified class name of the component. */
        public final String className;
        /** Raw field data (bytes to be deserialized by SyncSerializer). */
        public final byte[] fieldData;

        public ComponentStateData(int netId, String className, byte[] fieldData) {
            this.netId = netId;
            this.className = className;
            this.fieldData = fieldData;
        }
    }

    /** Decoded payload of a CLIENT_INPUT packet (DRY: single decode point). */
    public static final class ClientInputData {
        public final int netId;
        public final float x;
        public final float y;
        public final int keyMask;
        public final int mouseMask;
        public final int mouseX;
        public final int mouseY;

        public ClientInputData(int netId, float x, float y, int keyMask, int mouseMask, int mouseX, int mouseY) {
            this.netId = netId;
            this.x = x;
            this.y = y;
            this.keyMask = keyMask;
            this.mouseMask = mouseMask;
            this.mouseX = mouseX;
            this.mouseY = mouseY;
        }
    }

    /** A single entity state decoded from a WORLD_SNAPSHOT packet. */
    public static final class SnapshotEntryData {
        public final int netId;
        public final float x;
        public final float y;

        public SnapshotEntryData(int netId, float x, float y) {
            this.netId = netId;
            this.x = x;
            this.y = y;
        }
    }

    // ==========================================
    // STATIC ENCODE / DECODE METHODS (DRY)
    // ==========================================

    // ----- CLIENT_INPUT -----

    /**
     * Encodes a CLIENT_INPUT packet into a new {@link PacketBuffer}.
     * Single authoritative definition of the client input wire format.
     */
    public static PacketBuffer encodeClientInput(int netId, float playerX, float playerY,
                                                  int keyMask, int mouseMask,
                                                  int mouseX, int mouseY) {
        PacketBuffer buf = new PacketBuffer(CLIENT_INPUT_SIZE);
        buf.writeByte(CLIENT_INPUT);
        buf.writeInt(netId);
        buf.writeFloat(playerX);
        buf.writeFloat(playerY);
        buf.writeInt(keyMask);
        buf.writeInt(mouseMask);
        buf.writeInt(mouseX);
        buf.writeInt(mouseY);
        return buf;
    }

    /**
     * Decodes a CLIENT_INPUT packet (must have type byte {@link #CLIENT_INPUT} at position 0).
     * Advances the buffer position past the type byte.
     */
    public static ClientInputData decodeClientInput(PacketBuffer buf) {
        buf.readByte(); // skip header
        return new ClientInputData(
            buf.readInt(),   // netId
            buf.readFloat(), // x
            buf.readFloat(), // y
            buf.readInt(),   // keyMask
            buf.readInt(),   // mouseMask
            buf.readInt(),   // mouseX
            buf.readInt()    // mouseY
        );
    }

    // ----- JOIN_ACK -----

    /** Encodes a JOIN_ACK packet without a spawn point. */
    public static PacketBuffer encodeJoinAck(int netId) {
        PacketBuffer buf = new PacketBuffer(JOIN_ACK_SIZE);
        buf.writeByte(JOIN_ACK);
        buf.writeInt(netId);
        return buf;
    }

    /**
     * Encodes a JOIN_ACK packet that also tells the client where its player spawns.
     *
     * @param netId  the client's network id
     * @param spawnX the player's spawn x
     * @param spawnY the player's spawn y
     */
    public static PacketBuffer encodeJoinAck(int netId, float spawnX, float spawnY) {
        PacketBuffer buf = new PacketBuffer(JOIN_ACK_WITH_SPAWN_SIZE);
        buf.writeByte(JOIN_ACK);
        buf.writeInt(netId);
        buf.writeFloat(spawnX);
        buf.writeFloat(spawnY);
        return buf;
    }

    /** A decoded JOIN_ACK. */
    public static final class JoinAckData {
        public final int netId;
        /** True when the server sent a spawn point (older servers don't). */
        public final boolean hasSpawn;
        public final float spawnX;
        public final float spawnY;

        public JoinAckData(int netId, boolean hasSpawn, float spawnX, float spawnY) {
            this.netId = netId;
            this.hasSpawn = hasSpawn;
            this.spawnX = spawnX;
            this.spawnY = spawnY;
        }
    }

    /**
     * Decodes a JOIN_ACK packet (positioned at its type byte), with or without a spawn point.
     *
     * @return the decoded data, or {@code null} if the packet is too short
     */
    public static JoinAckData decodeJoinAck(PacketBuffer buf) {
        if (buf.remaining() < JOIN_ACK_SIZE) return null;
        buf.readByte(); // header
        int netId = buf.readInt();
        if (buf.remaining() >= 8) {
            return new JoinAckData(netId, true, buf.readFloat(), buf.readFloat());
        }
        return new JoinAckData(netId, false, 0f, 0f);
    }

    // ----- WORLD_SNAPSHOT -----

    /** Encodes a WORLD_SNAPSHOT header (type + tickSequence + count). Returns new buffer sized to fit the payload. */
    public static PacketBuffer encodeSnapshotHeader(int entityCount, int tickSequence) {
        int size = 1 + 4 + 4 + (entityCount * SNAPSHOT_ENTRY_SIZE);
        PacketBuffer buf = new PacketBuffer(size);
        buf.writeByte(WORLD_SNAPSHOT);
        buf.writeInt(tickSequence);
        buf.writeInt(entityCount);
        return buf;
    }

    // Backward-compatible overload that uses tickSequence=0 (for tests)
    public static PacketBuffer encodeSnapshotHeader(int entityCount) {
        return encodeSnapshotHeader(entityCount, 0);
    }

    /** Appends a single entity entry to a WORLD_SNAPSHOT buffer. */
    public static void encodeSnapshotEntity(PacketBuffer buf, int netId, float x, float y) {
        buf.writeInt(netId);
        buf.writeFloat(x);
        buf.writeFloat(y);
    }

    /**
     * Decodes a complete WORLD_SNAPSHOT payload into a list of {@link SnapshotEntryData}.
     * Assumes the buffer is positioned just after the type header byte.
     * <p>
     * This is the SINGLE authoritative decode path for world snapshots —
     * both client and server use this method to avoid DRY violations.
     * </p>
     *
     * @param buf a PacketBuffer positioned at the entity count (right after header byte)
     * @return list of decoded snapshot entries
     */
    /**
     * Decodes the tick sequence from a WORLD_SNAPSHOT header.
     * Assumes the buffer is positioned just after the type byte.
     *
     * @param buf a PacketBuffer positioned after the header byte
     * @return the tick sequence number
     */
    public static int decodeSnapshotTickSequence(PacketBuffer buf) {
        return buf.readInt();
    }

    /**
     * Decodes a complete WORLD_SNAPSHOT payload into a list of {@link SnapshotEntryData}.
     * Assumes the buffer is positioned just after the tick sequence int.
     * <p>
     * Format (after header + tickSequence): entityCount(4) + entry×N
     * The caller is responsible for reading the tick sequence first via
     * {@link #decodeSnapshotTickSequence(PacketBuffer)}.
     * </p>
     *
     * @param buf a PacketBuffer positioned at the entity count (after tick sequence)
     * @return list of decoded snapshot entries
     */
    public static List<SnapshotEntryData> decodeSnapshotPayload(PacketBuffer buf) {
        int count = buf.readInt();
        List<SnapshotEntryData> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int netId = buf.readInt();
            float x   = buf.readFloat();
            float y   = buf.readFloat();
            entries.add(new SnapshotEntryData(netId, x, y));
        }
        return entries;
    }

    // ----- COMPONENT_STATE -----

    /**
     * Encodes a COMPONENT_STATE packet.
     * <p>
     * Format: header(1) + netId(4) + className(s) + fieldDataLength(4) + fieldData(N)
     * </p>
     *
     * @param netId     the networked entity's ID
     * @param className fully-qualified class name of the component
     * @param fieldData serialized field bytes from SyncSerializer
     * @return a new PacketBuffer containing the encoded packet
     */
    public static PacketBuffer encodeComponentState(int netId, String className, byte[] fieldData) {
        int size = 1 + 4 + 2 + className.length() + 4 + fieldData.length;
        PacketBuffer buf = new PacketBuffer(size);
        buf.writeByte(COMPONENT_STATE);
        buf.writeInt(netId);
        buf.writeString(className);
        buf.writeInt(fieldData.length);
        // Write raw bytes
        buf.writeBytes(fieldData);
        return buf;
    }

    /**
     * Decodes a COMPONENT_STATE packet. Assumes the buffer is positioned at
     * position 0 and starts with the header byte.
     *
     * @param buf the source buffer
     * @return decoded ComponentStateData
     */
    public static ComponentStateData decodeComponentState(PacketBuffer buf) {
        buf.readByte(); // skip header
        int netId = buf.readInt();
        String className = buf.readString();
        int dataLen = buf.readInt();
        byte[] fieldData = new byte[dataLen];
        buf.getBuffer().get(fieldData);
        return new ComponentStateData(netId, className, fieldData);
    }

    // ----- COMPONENT_STATE_BATCH -----

    /**
     * Encodes a batch COMPONENT_STATE_BATCH packet.
     * All component states are packed into a single buffer to avoid
     * sending N separate UDP datagrams per tick.
     *
     * <p>Format: header(1) + count(4) + entry×N where each entry is:
     * netId(4) + classNameLen(2) + className(N) + fieldDataLen(4) + fieldData(N)
     *
     * @param entries list of component state entries to batch
     * @return a new PacketBuffer containing the batch
     */
    public static PacketBuffer encodeComponentStateBatch(
            java.util.List<ComponentStateData> entries) {
        // Estimate size: header(1) + count(4) + sum of entry sizes
        int estimatedSize = 5;
        for (ComponentStateData entry : entries) {
            estimatedSize += 4 + 2 + entry.className.length() + 4 + entry.fieldData.length;
        }
        PacketBuffer buf = new PacketBuffer(estimatedSize);
        buf.writeByte(COMPONENT_STATE_BATCH);
        buf.writeInt(entries.size());
        for (ComponentStateData entry : entries) {
            buf.writeInt(entry.netId);
            buf.writeString(entry.className);
            buf.writeInt(entry.fieldData.length);
            buf.writeBytes(entry.fieldData);
        }
        return buf;
    }

    /**
     * Decodes a COMPONENT_STATE_BATCH packet into a list of ComponentStateData.
     * Assumes the buffer is positioned at position 0 and starts with the header byte.
     *
     * @param buf the source buffer
     * @return list of decoded component state entries
     */
    public static java.util.List<ComponentStateData> decodeComponentStateBatch(PacketBuffer buf) {
        buf.readByte(); // skip header
        int count = buf.readInt();
        java.util.List<ComponentStateData> entries = new java.util.ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int netId = buf.readInt();
            String className = buf.readString();
            int dataLen = buf.readInt();
            byte[] fieldData = new byte[dataLen];
            buf.getBuffer().get(fieldData);
            entries.add(new ComponentStateData(netId, className, fieldData));
        }
        return entries;
    }

    // ----- GLOBAL_STATE -----

    /** Encodes a GLOBAL_STATE packet. */
    public static PacketBuffer encodeGlobalState(float dayNightTime) {
        PacketBuffer buf = new PacketBuffer(GLOBAL_STATE_SIZE);
        buf.writeByte(GLOBAL_STATE);
        buf.writeFloat(dayNightTime);
        return buf;
    }

    // ----- PING / PING_ACK -----

    /**
     * Encodes a PING request carrying the client's send timestamp (ms).
     * The server echoes the same timestamp back in a PING_ACK so the
     * client can compute round-trip time.
     */
    public static PacketBuffer encodePing(long sentTimeMs) {
        PacketBuffer buf = new PacketBuffer(PING_SIZE);
        buf.writeByte(PING);
        buf.writeLong(sentTimeMs);
        return buf;
    }

    /**
     * Encodes a PING_ACK response echoing the client's original timestamp (ms).
     */
    public static PacketBuffer encodePingAck(long sentTimeMs) {
        PacketBuffer buf = new PacketBuffer(PING_SIZE);
        buf.writeByte(PING_ACK);
        buf.writeLong(sentTimeMs);
        return buf;
    }

    // ==========================================
    // FIELDS
    // ==========================================

    private ByteBuffer buf;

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

    /**
     * Ensures at least {@code additional} bytes can be written from the current
     * write position, growing the backing buffer (and copying existing data) if
     * necessary.
     * <p>
     * Growth is capped at {@link #MAX_PACKET_SIZE} (max UDP payload). If even the
     * cap is insufficient, the underlying {@link ByteBuffer} will throw a
     * {@link java.nio.BufferOverflowException} as a last-resort safety guard.
     * </p>
     */
    private void ensureCapacity(int additional) {
        if (buf.remaining() >= additional) return;
        int needed = buf.position() + additional;
        int newCap = Math.max(buf.capacity() * 2, needed);
        if (newCap > MAX_PACKET_SIZE) newCap = MAX_PACKET_SIZE;
        if (buf.remaining() >= additional) return;
        ByteBuffer grown = ByteBuffer.allocate(newCap).order(ByteOrder.BIG_ENDIAN);
        ByteBuffer old = buf;
        old.flip();
        grown.put(old);
        int pos = old.limit(); // old position before flip
        grown.position(pos);
        buf = grown;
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

    /** Reads an 8-byte big-endian long. */
    public long readLong() {
        return buf.getLong();
    }

    /** Reads an 8-byte big-endian double. */
    public double readDouble() {
        return buf.getDouble();
    }

    /** Writes an 8-byte big-endian long. */
    public PacketBuffer writeLong(long v) {
        ensureCapacity(8);
        buf.putLong(v);
        return this;
    }

    /** Writes an 8-byte big-endian double. */
    public PacketBuffer writeDouble(double v) {
        ensureCapacity(8);
        buf.putDouble(v);
        return this;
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
        ensureCapacity(1);
        buf.put(b);
        return this;
    }

    /** Writes a 4-byte big-endian int. */
    public PacketBuffer writeInt(int v) {
        ensureCapacity(4);
        buf.putInt(v);
        return this;
    }

    /** Writes a 4-byte big-endian float. */
    public PacketBuffer writeFloat(float v) {
        ensureCapacity(4);
        buf.putFloat(v);
        return this;
    }

    /**
     * Writes a UTF-8 string prefixed by a 2-byte unsigned length.
     *
     * @throws IllegalArgumentException if the UTF-8 encoded string exceeds 65535 bytes
     */
    public PacketBuffer writeString(String s) {
        if (s == null || s.isEmpty()) {
            ensureCapacity(2);
            buf.putShort((short) 0);
            return this;
        }
        byte[] encoded = s.getBytes(StandardCharsets.UTF_8);
        if (encoded.length > 65535) {
            throw new IllegalArgumentException(
                "String too long for 2-byte length prefix: " + encoded.length
                + " bytes (max 65535). String: \"" + s.substring(0, Math.min(50, s.length()))
                + "...\"");
        }
        ensureCapacity(2 + encoded.length);
        buf.putShort((short) encoded.length);
        buf.put(encoded);
        return this;
    }

    /** Writes a raw byte array without any length prefix. */
    public PacketBuffer writeBytes(byte[] data) {
        if (data == null || data.length == 0) return this;
        ensureCapacity(data.length);
        buf.put(data);
        return this;
    }

    // ==========================================
    // UTILITY
    // ==========================================

    /** Returns the underlying ByteBuffer (for preparing DatagramPacket payloads). */
    public ByteBuffer getBuffer() {
        return buf;
    }

    /**
     * Returns a copy of the bytes written so far (index 0 .. position).
     * <p>
     * Does NOT call {@code flip()} — this is a pure snapshot operation
     * that does not mutate internal buffer state. Safe to call multiple times.
     * </p>
     */
    public byte[] toByteArray() {
        int len = buf.position();
        byte[] out = new byte[len];
        System.arraycopy(buf.array(), 0, out, 0, len);
        return out;
    }

    /**
     * Rewinds this buffer so the caller can re-read everything from position 0.
     * Useful after writing to a buffer that will then be sent.
     * Equivalent to {@code buf.flip(); buf.position(0)}.
     */
    public PacketBuffer rewindForRead() {
        buf.limit(buf.position());
        buf.position(0);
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