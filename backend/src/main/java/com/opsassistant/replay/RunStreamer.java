package com.opsassistant.replay;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.RunKind;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.replay.dto.RunFailedEvent;
import com.opsassistant.replay.dto.RunStartedEvent;
import com.opsassistant.replay.dto.StepCompletedEvent;
import com.opsassistant.visitor.Visitor;
import com.opsassistant.visitor.VisitorRepository;
import com.opsassistant.visitor.VisitorService;
import com.opsassistant.seed.process.ProcessedPost;
import com.opsassistant.seed.process.StepLine;
import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 저장된 실행의 재생 스트림 (API 1.6 GET /runs/{runId}/events, 기능명세서 4.5, FR-20, NFR-11).
 * <ol>
 * <li>대상 검사: 없는 실행, 맡을 {@link RunCompletion}이 없는 종류, 공개 재생 대상이 아닌 실행이면 스트림을 열지 않고 404.</li>
 * <li>run.started → 단계마다 (저장된 간격과 replayGapMaxMs 중 작은 쪽만큼 기다린 뒤) step.completed.</li>
 * <li>마지막 단계를 보낸 뒤 SSE 주석 ": ping"을 짧은 간격으로 두 번 보내 연결을 확인한다. 보내지 못하거나 닫혔으면 반영하지 않는다.</li>
 * <li>연결이 살아 있으면 한 쓰기 트랜잭션에서 방문자 잠금 → (스트림을 열 때와 되돌리기 횟수가 같으면) {@link RunCompletion#complete},
 * 다르면 {@link RunCompletion#notApplied}(applied=false, FR-37) → run.completed → 닫기. 그 전에 끊기면 반영하지 않는다. 반영이
 * 실패하면 run.failed를 보내고 닫는다.</li>
 * <li>스트림은 ops.replay-stream-timeout-ms까지만 열어 둔다. 그 시간이 지나면 끊긴 것으로 보고(DISCONNECTED) 반영하지 않는다.</li>
 * </ol>
 * 지정된 문의의 실시간 모드는 LivePlay에서 단계를 받아 즉시 보낸다. 로그에는 실행 ID와 결과만 남긴다(글 본문 없음).
 */
@Service
public class RunStreamer {

	static final String REPLAY_LABEL = "저장된 실행 재생(고정 데이터 기준)";
	static final String FAILED_MESSAGE = "재생이 끊겼습니다. 다시 눌러 주세요.";
	/** 반영 직전 연결 확인용 SSE 주석(": ping"). */
	static final String PING = "ping";
	/** 첫 확인 주석과 둘째 확인 주석 사이에 기다리는 시간. 끊긴 연결의 응답이 돌아올 틈이다. */
	static final long PING_CONFIRM_MS = 100;

	private static final Logger log = LoggerFactory.getLogger(RunStreamer.class);

	enum Outcome {
		COMPLETED, DISCONNECTED, APPLIED_THEN_DISCONNECTED, FAILED
	}

	private final LivePlay live;
	private final RunRepository runs;
	private final RunStepRepository steps;
	private final Map<RunKind, RunCompletion> completions = new EnumMap<>(RunKind.class);
	private final VisitorService visitors;
	private final VisitorRepository visitorRows;
	private final TransactionTemplate tx;
	private final int replayGapMaxMs;
	private final long streamTimeoutMs;

	public RunStreamer(RunRepository runs, RunStepRepository steps, List<RunCompletion> completions,
			VisitorService visitors, VisitorRepository visitorRows, TransactionTemplate tx, OpsProperties props, LivePlay live) {
		this.live = live;
		this.runs = runs;
		this.steps = steps;
		for (RunCompletion c : completions) {
			if (this.completions.put(c.kind(), c) != null) {
				throw new IllegalStateException("RunCompletion이 종류마다 하나여야 한다: " + c.kind());
			}
		}
		this.visitors = visitors;
		this.visitorRows = visitorRows;
		this.tx = tx;
		this.replayGapMaxMs = props.replayGapMaxMs();
		this.streamTimeoutMs = props.replayStreamTimeoutMs();
	}

	/** 단계 사이 간격: 저장된 값과 replayGapMaxMs 중 작은 쪽(음수는 0). */
	static long effectiveGapMs(int storedGapMs, int replayGapMaxMs) {
		return Math.min(Math.max(storedGapMs, 0), replayGapMaxMs);
	}

	/** 대상을 검사하고 스트림을 연다. 대상이 아니면 아무것도 보내지 않고 404 NOT_FOUND. */
	public SseEmitter open(String runId, String visitorId) {
		Run run = runs.findById(runId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		RunCompletion completion = completions.get(run.getKind());
		if (completion == null || !completion.isPublicTarget(run)) {
			throw new ApiException(ErrorCode.NOT_FOUND);
		}
		List<RunStep> stored = steps.findByIdRunIdOrderByIdSeq(runId);
		// 스트림을 여는 때의 되돌리기 횟수. 반영 직전에 다르면 그 사이 되돌리기가 있었으므로 반영하지 않는다(FR-37).
		int resetCountAtOpen = visitorRows.findResetCountById(visitorId).orElse(0);
		// 스트림을 열어 두는 최대 시간(ops.replay-stream-timeout-ms). 넘으면 끊긴 것으로 보고 반영하지 않는다.
		SseEmitter emitter = new SseEmitter(live.eligible(run) ? streamTimeoutMs + live.timeoutMs() : streamTimeoutMs);
		AtomicBoolean closed = new AtomicBoolean(false);
		emitter.onCompletion(() -> closed.set(true));
		emitter.onTimeout(() -> {
			closed.set(true);
			emitter.complete();
		});
		emitter.onError(e -> closed.set(true));
		Thread.ofVirtual().name("replay-" + runId).start(() -> {
			Outcome outcome = stream(run, stored, completion, visitorId, resetCountAtOpen, emitter, closed);
			log.info("재생 스트림 종료 runId={} outcome={}", runId, outcome);
		});
		return emitter;
	}

	private Outcome stream(Run run, List<RunStep> stored, RunCompletion completion, String visitorId,
			int resetCountAtOpen, SseEmitter emitter, AtomicBoolean closed) {
		ProcessedPost result;
		try {
			result = emitSteps(run, visitorId, stored, completion, emitter, closed);
		} catch (IOException | IllegalStateException e) {
			closeQuietly(emitter, e);
			return Outcome.DISCONNECTED;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			closeQuietly(emitter, e);
			return Outcome.DISCONNECTED;
		} catch (RuntimeException e) {
			return failed(run, emitter, e);
		}
		// 반영 직전에 연결이 살아 있는지 주석 한 줄로 확인한다. 보내지 못하거나 닫힘 표시가 서면 반영하지 않는다.
		// 끊긴 소켓에 쓰는 첫 쓰기는 성공할 수 있어서(그 뒤에야 끊김이 돌아온다), 잠깐 기다렸다가 한 번 더 보낸다.
		try {
			emitter.send(SseEmitter.event().comment(PING));
			Thread.sleep(PING_CONFIRM_MS);
			emitter.send(SseEmitter.event().comment(PING));
		} catch (IOException | IllegalStateException e) {
			closeQuietly(emitter, e);
			return Outcome.DISCONNECTED;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			closeQuietly(emitter, e);
			return Outcome.DISCONNECTED;
		}
		if (closed.get()) {
			return Outcome.DISCONNECTED;
		}

		Object completed;
		try {
			completed = tx.execute(status -> {
				Visitor visitor = visitors.lock(visitorId);
				if (visitor.getResetCount() != resetCountAtOpen) {
					return completion.notApplied(run, visitorId);
				}
				if (result != null && completion instanceof PostRunCompletion post) {
					return post.completeLive(run, visitorId, result);
				}
				return completion.complete(run, visitorId);
			});
		} catch (RuntimeException e) {
			return failed(run, emitter, e);
		}
		try {
			send(emitter, "run.completed", completed);
			emitter.complete();
			return Outcome.COMPLETED;
		} catch (IOException | IllegalStateException e) {
			// 반영은 커밋됐다. 프론트는 타임라인의 played로 반영 여부를 판단한다(API 1.6).
			closeQuietly(emitter, e);
			return Outcome.APPLIED_THEN_DISCONNECTED;
		}
	}

	private Outcome failed(Run run, SseEmitter emitter, RuntimeException failure) {
		log.error("처리 스트림 실패 runId={} type={}", run.getId(), failure.getClass().getSimpleName());
		try {
			send(emitter, "run.failed", new RunFailedEvent(run.getId(), FAILED_MESSAGE));
			emitter.complete();
		} catch (IOException | IllegalStateException sendError) {
			closeQuietly(emitter, sendError);
		}
		return Outcome.FAILED;
	}

	private ProcessedPost emitSteps(Run run, String visitorId, List<RunStep> stored, RunCompletion completion,
			SseEmitter emitter, AtomicBoolean closed) throws IOException, InterruptedException {
		var planned = stored.stream().map(RunStep::getStep).toList();
		class Events implements LivePlay.Listener {
			int sent;
			String reason;

			public void fallback(String reason) {
				this.reason = reason;
			}

			void start(boolean replay, String label) throws IOException {
				send(emitter, "run.started", new RunStartedEvent(run.getId(), run.getKind(), replay, label, planned));
			}

			public void started() throws IOException {
				start(false, "실시간 처리");
			}

			public void step(StepLine line) throws IOException {
				send(emitter, "step.completed", new StepCompletedEvent(++sent, line.step(), line.step().label(),
						line.status(), line.summary()));
			}
		}
		var events = new Events();
		if (live.eligible(run) && completion instanceof PostRunCompletion post) {
			if (post.alreadyApplied(visitorId, run.getPostId())) {
				var previous = post.existingLive(visitorId, run.getPostId());
				if (!previous.isEmpty()) {
					events.start(true, "저장된 실시간 처리 결과");
					for (var line : previous) {
						events.step(line);
					}
					return null;
				}
			} else {
				var result = live.attempt(run, visitorId, events, closed::get);
				if (result != null) {
					return result;
				}
			}
		}
		String label = events.sent == 0 ? REPLAY_LABEL : REPLAY_LABEL + " · 남은 단계와 최종 결과";
		events.start(true, events.reason == null ? label : label + " · " + events.reason);
		for (RunStep s : stored.subList(events.sent, stored.size())) {
			Thread.sleep(effectiveGapMs(s.getGapMs(), replayGapMaxMs));
			if (closed.get()) {
				throw new IOException("스트림 종료");
			}
			send(emitter, "step.completed", new StepCompletedEvent(s.getSeq(), s.getStep(),
					s.getStep().label(), s.getStatus(), s.getSummary()));
		}
		return null;
	}

	private static void send(SseEmitter emitter, String name, Object data) throws IOException {
		emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
	}

	private static void closeQuietly(SseEmitter emitter, Throwable cause) {
		try {
			emitter.completeWithError(cause);
		} catch (RuntimeException ignored) {
			// 이미 닫힌 연결이다.
		}
	}
}
