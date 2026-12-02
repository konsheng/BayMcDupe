package com.baymc.dupe;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

final class BlacklistAuditLog implements AutoCloseable {
    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
    private final Path file;
    private final Logger logger;
    // 队列满时由调用线程写入, 保留每次命中记录
    private final ExecutorService writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(256), Thread.ofPlatform().daemon().name("BayMcDupe-audit").factory(),
            (task, executor) -> task.run());

    BlacklistAuditLog(Path pluginDirectory, Logger logger) {
        this.file = pluginDirectory.resolve("logs").resolve("blacklist-audit.log");
        this.logger = logger;
    }

    void record(String message) {
        String line = "[" + LocalDateTime.now().format(TIMESTAMP_FORMAT) + "] " + message + System.lineSeparator();
        logger.info(message);
        writer.execute(() -> append(line));
    }

    private synchronized void append(String line) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | SecurityException error) {
            logger.log(Level.WARNING, "无法写入黑名单审计文件 " + file, error);
        }
    }

    @Override
    public void close() {
        writer.close();
    }
}
