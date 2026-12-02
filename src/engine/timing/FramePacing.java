package engine.timing;

/**
 * The frame pacing choices a project can make, saved in its settings as
 * {@code framePacing} and used by the editor's Play mode and by exported games.
 */
public enum FramePacing {

    /** Frames at the tick rate, waiting with {@link java.util.concurrent.locks.LockSupport#parkNanos(long)}. */
    PARK_NANOS("parkNanos (tick rate)") {
        @Override public FramePacer createPacer() { return new ParkNanosPacer(); }
    },

    /** Frames at the display's refresh rate, synced with the display. */
    VSYNC("VSync (display rate)") {
        @Override public FramePacer createPacer() { return new VSyncPacer(); }
    };

    private final String label;

    FramePacing(String label) {
        this.label = label;
    }

    /** Creates the pacer for this choice. */
    public abstract FramePacer createPacer();

    /** A short description for settings screens. */
    public String getLabel() {
        return label;
    }

    @Override
    public String toString() {
        return label;
    }

    /**
     * Reads a saved choice by name, ignoring case.
     *
     * @param name the saved name, such as {@code "VSYNC"}
     * @return the matching choice, or {@link #PARK_NANOS} when unknown
     */
    public static FramePacing parse(String name) {
        if (name != null) {
            for (FramePacing p : values()) {
                if (p.name().equalsIgnoreCase(name.trim())) return p;
            }
        }
        return PARK_NANOS;
    }
}
