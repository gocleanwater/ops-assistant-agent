package com.opsassistant.replay;

import com.opsassistant.common.type.RunKind;
import com.opsassistant.seed.process.LivePostProcessor;
import com.opsassistant.seed.process.ProcessedPost;
import com.opsassistant.seed.process.StepLine;
import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.MissingCredential;
import com.opsassistant.seed.port.RagHttpFailure;
import java.io.IOException;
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
		return settings.enabled() && run.getKind() == RunKind.POST && LivePostProcessor.supports(run.getPostId());
	}

	long timeoutMs() {
		return settings.timeoutMs();
	}

	interface Listener {
		void started() throws IOException;
		void fallback(String reason);
		void step(StepLine line) throws IOException;
	}

	private sealed interface Update {}
	private enum Signal implements Update { STARTED }
	private record Fallback(String reason) implements Update {}
	private record Step(StepLine line) implements Update {}
	private record Finished(ProcessedPost result) implements Update {}

	// Only the stream thread touches SSE. A timed-out worker keeps its slot until it really exits.
	ProcessedPost attempt(Run run, String visitorId, Listener listener, BooleanSupplier closed)
			throws IOException, InterruptedException {
		if (!slots.tryAcquire()) {
			listener.fallback("다른 실시간 처리 진행 중");
			return null;
		}
		var updates = new LinkedBlockingQueue<Update>();
		long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(settings.timeoutMs());
		Thread worker = Thread.ofVirtual().name("live-" + run.getId()).start(() -> {
			var stage = new java.util.concurrent.atomic.AtomicReference<>("실행 한도 확인");
			try {
				String limit = quota.reserve(visitorId);
				if (limit != null) {
					updates.add(new Fallback(limit));
					return;
				}
				stage.set("RAG 상태 확인");
				if (!processor.healthy()) {
					updates.add(new Fallback("RAG 상태 확인 응답이 준비 상태가 아님"));
					return;
				}
				stage.set("유형 판단");
				updates.add(Signal.STARTED);
				var result = processor.compute(run.getPostId(), line -> {
					if (Thread.currentThread().isInterrupted() || closed.getAsBoolean()) {
						throw new IllegalStateException("실시간 처리 중단");
					}
					stage.set(switch (line.step()) {
						case TYPE -> "RAG 후보 검색";
						case CANDIDATES -> "Claude 묶기 판단";
						case GROUPING -> "이슈 갱신";
						case ISSUE_UPDATE -> "영향 판단";
						default -> "글 처리";
					});
					updates.add(new Step(line));
				});
				updates.add(new Finished(result));
			} catch (RuntimeException e) {
				log.warn("실시간 처리 중단 runId={} type={}", run.getId(), e.getClass().getSimpleName());
				updates.add(new Fallback(publicReason(stage.get(), e)));
			} finally {
				slots.release();
			}
		});
		try {
			while (!closed.getAsBoolean()) {
				long remaining = deadline - System.nanoTime();
				if (remaining <= 0) {
					listener.fallback("실시간 처리 제한 시간 초과");
					return null;
				}
				Update update = updates.poll(remaining, TimeUnit.NANOSECONDS);
				if (update == null) {
					listener.fallback("실시간 처리 제한 시간 초과");
					return null;
				}
				switch (update) {
					case Signal ignored -> listener.started();
					case Fallback failure -> {
						listener.fallback(failure.reason());
						return null;
					}
					case Step step -> listener.step(step.line());
					case Finished finished -> { return finished.result(); }
				}
			}
			throw new IOException("스트림 종료");
		} finally {
			worker.interrupt();
		}
	}

	private static String publicReason(String stage, RuntimeException failure) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			if (cause instanceof MissingCredential missing) return missing.publicLabel();
			if (cause instanceof BudgetExceededException) return "Claude 호출 예산 초과";
			if (cause instanceof RagHttpFailure http) return "RAG 요청 실패 (HTTP " + http.status() + ")";
			if (cause instanceof java.net.UnknownHostException) return stage + " 실패 (호스트 이름 확인 실패)";
			if (cause instanceof java.net.ConnectException) return stage + " 실패 (연결 실패)";
			if (cause instanceof java.net.SocketTimeoutException || cause instanceof java.net.http.HttpTimeoutException)
				return stage + " 실패 (응답 시간 초과)";
		}
		return stage + " 실패";
	}
}
