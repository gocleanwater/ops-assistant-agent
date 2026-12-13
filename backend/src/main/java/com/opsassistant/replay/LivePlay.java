package com.opsassistant.replay;

import com.opsassistant.common.type.RunKind;
import com.opsassistant.seed.process.LivePostProcessor;
import com.opsassistant.seed.process.ProcessedPost;
import com.opsassistant.seed.process.StepLine;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

@Service
class LivePlay {
    private static final Logger log = LoggerFactory.getLogger(LivePlay.class);
    private static final Set<String> PREPARED_POSTS = Set.of("Q-021", "Q-022");
    private final LivePlaySettings settings;
    private final LivePlayQuota quota;
    private final LivePostProcessor processor;
    private final Semaphore slots;

    LivePlay(LivePlaySettings settings, LivePlayQuota quota, @Lazy LivePostProcessor processor) {
        this.settings = settings;
        this.quota = quota;
        this.processor = processor;
        this.slots = new Semaphore(settings.concurrency());
    }

    boolean eligible(Run run) {
        return settings.enabled() && run.getKind() == RunKind.POST && PREPARED_POSTS.contains(run.getPostId());
    }

    long timeoutMs() {
        return settings.timeoutMs();
    }

    interface Listener {
        void started() throws IOException;
        void step(StepLine line) throws IOException;
    }

    private sealed interface Update {}
    private enum Signal implements Update { STARTED, FALLBACK }
    private record Step(StepLine line) implements Update {}
    private record Finished(ProcessedPost result) implements Update {}

    // Only the stream thread touches SSE. A timed-out worker keeps its slot until it really exits.
    ProcessedPost attempt(Run run, String visitorId, Listener listener, BooleanSupplier closed)
            throws IOException, InterruptedException {
        if (!slots.tryAcquire()) {
            return null;
        }
        var updates = new LinkedBlockingQueue<Update>();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(settings.timeoutMs());
        Thread worker = Thread.ofVirtual().name("live-" + run.getId()).start(() -> {
            try {
                if (!quota.reserve(visitorId) || !processor.healthy() || Thread.currentThread().isInterrupted()) {
                    updates.add(Signal.FALLBACK);
                    return;
                }
                updates.add(Signal.STARTED);
                var result = processor.compute(run.getPostId(), line -> {
                    if (Thread.currentThread().isInterrupted() || closed.getAsBoolean()) {
                        throw new IllegalStateException("실시간 처리 중단");
                    }
                    updates.add(new Step(line));
                });
                updates.add(new Finished(result));
            } catch (RuntimeException e) {
                log.warn("실시간 처리 중단 runId={} type={}", run.getId(), e.getClass().getSimpleName());
                updates.add(Signal.FALLBACK);
            } finally {
                slots.release();
            }
        });
        try {
            while (!closed.getAsBoolean()) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    return null;
                }
                Update update = updates.poll(remaining, TimeUnit.NANOSECONDS);
                if (update == null || update == Signal.FALLBACK) {
                    return null;
                }
                switch (update) {
                    case Signal ignored -> listener.started();
                    case Step step -> listener.step(step.line());
                    case Finished finished -> { return finished.result(); }
                }
            }
            throw new IOException("스트림 종료");
        } finally {
            worker.interrupt();
        }
    }
}
