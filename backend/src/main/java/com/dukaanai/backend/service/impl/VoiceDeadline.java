package com.dukaanai.backend.service.impl;

import java.util.concurrent.*;
import java.util.function.Supplier;
import org.springframework.web.client.ResourceAccessException;

/** Budget only provider I/O. Never time out a task that can commit business data. */
public final class VoiceDeadline implements AutoCloseable {
    private static final ThreadLocal<Long> deadline = new ThreadLocal<>();
    private static final Semaphore permits = new Semaphore(32);
    private final Long previous;

    VoiceDeadline(long millis) {
        previous = deadline.get();
        deadline.set(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis));
    }

    public static VoiceDeadline start() { return new VoiceDeadline(15000); }

    public static <T> T call(String path, Supplier<T> request) {
        Long end = deadline.get();
        boolean speech = path.equals("/speech-to-text") || path.equals("/text-to-speech");
        if (end == null && !speech) return request.get();
        long limit = TimeUnit.SECONDS.toNanos(path.equals("/speech-to-text") ? 3 : speech ? 5 : 9);
        long remaining = end == null ? limit : Math.min(limit, end - System.nanoTime());
        if (remaining <= 0 || !permits.tryAcquire())
            throw new ResourceAccessException("Voice request budget exhausted");
        var task = new FutureTask<>(request::get);
        try {
            Thread.startVirtualThread(() -> {
                try { task.run(); } finally { permits.release(); }
            });
        } catch (RuntimeException | Error e) {
            permits.release();
            throw e;
        }
        try {
            return task.get(remaining,TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResourceAccessException("Voice request interrupted");
        } catch (TimeoutException e) {
            throw new ResourceAccessException("Voice provider timed out");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException cause) throw cause;
            if (e.getCause() instanceof Error cause) throw cause;
            throw new ResourceAccessException("Voice provider failed");
        } finally {
            task.cancel(true);
        }
    }

    @Override public void close() {
        if (previous == null) deadline.remove();
        else deadline.set(previous);
    }
}
