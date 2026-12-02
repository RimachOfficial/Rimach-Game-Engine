package engine;

import java.util.function.Consumer;

/**
 * Engine-wide log output.
 * <p>
 * Engine and component code logs through this class instead of an editor
 * console, so the runtime builds and runs without the editor. The editor
 * installs its console as the sink at startup; with no sink installed,
 * lines go to standard output.
 * </p>
 */
public final class EngineLog {

    private static volatile Consumer<String> sink;

    private EngineLog() {}

    /**
     * Sets where log lines go. Pass {@code null} to log to standard output.
     *
     * @param newSink receives each log line
     */
    public static void setSink(Consumer<String> newSink) {
        sink = newSink;
    }

    /** Logs one line. */
    public static void info(String line) {
        Consumer<String> s = sink;
        if (s != null) {
            s.accept(line);
        } else {
            System.out.println(line);
        }
    }
}
