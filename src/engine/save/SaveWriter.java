package engine.save;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.LinkedBlockingQueue;

import engine.EngineLog;

/**
 * Writes save files on one background thread, so a script calling
 * {@link GameSave#save} never waits for the disk.
 * <p>
 * The thread blocks on a queue and sleeps until a write is handed to it; it
 * never polls. Each file is written to {@code <file>.tmp} and then moved over
 * the old file, so a crash leaves either the old save or the new one.
 * </p>
 */
final class SaveWriter {

    private static final class Job {
        final Path file;
        final String json;
        final Runnable done;
        Job(Path file, String json, Runnable done) {
            this.file = file;
            this.json = json;
            this.done = done;
        }
    }

    private final LinkedBlockingQueue<Job> queue = new LinkedBlockingQueue<>();
    private Thread thread;

    /** Queues {@code json} to be written to {@code file}. */
    synchronized void write(Path file, String json) {
        start();
        queue.add(new Job(file, json, null));
    }

    /** Waits until every write queued before this call is on disk. */
    void flush() {
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        synchronized (this) {
            start();
            queue.add(new Job(null, null, latch::countDown));
        }
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void start() {
        if (thread != null && thread.isAlive()) return;
        thread = new Thread(this::loop, "GameSave-writer");
        thread.setDaemon(true);
        thread.start();
    }

    private void loop() {
        while (true) {
            Job job;
            try {
                job = queue.take();   // sleeps until there is work
            } catch (InterruptedException e) {
                return;
            }
            if (job.file != null) writeNow(job.file, job.json);
            if (job.done != null) job.done.run();
        }
    }

    private static void writeNow(Path file, String json) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, json.getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            EngineLog.info("[GameSave] Could not write " + file + ": " + e);
        }
    }
}
