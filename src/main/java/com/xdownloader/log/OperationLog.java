package com.xdownloader.log;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Operation trail for {@code /xd log}. Bounded in memory and mirrored to the
 * server log so a crash never loses the line that explains it.
 */
public final class OperationLog {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Logger logger;
    private final int capacity;
    private final Deque<String> buffer = new ArrayDeque<>();

    public OperationLog(Logger logger, int capacity) {
        this.logger = logger;
        this.capacity = Math.max(50, capacity);
    }

    public void info(String message) {
        record("INFO", message);
        logger.info(message);
    }

    public void warn(String message) {
        record("WARN", message);
        logger.warning(message);
    }

    public void error(String message) {
        record("ERROR", message);
        logger.severe(message);
    }

    public void error(String message, Throwable failure) {
        record("ERROR", message + " (" + failure.getClass().getSimpleName() + ")");
        logger.log(Level.SEVERE, message, failure);
    }

    private synchronized void record(String level, String message) {
        buffer.addLast(LocalDateTime.now().format(STAMP) + " [" + level + "] " + message);
        while (buffer.size() > capacity) {
            buffer.removeFirst();
        }
    }

    public synchronized String dump() {
        return String.join("\n", new ArrayList<>(buffer));
    }

    public synchronized List<String> lines() {
        return new ArrayList<>(buffer);
    }
}
