package com.opsassistant.replay;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.RunKind;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.replay.dto.RunFailedEvent;
import com.opsassistant.replay.dto.RunStartedEvent;
import com.opsassistant.replay.dto.StepCompletedEvent;
import com.opsassistant.visitor.VisitorService;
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
 * <li>마지막 단계를 보낸 뒤 연결이 살아 있으면 한 쓰기 트랜잭션에서 방문자 잠금 → {@link RunCompletion#complete} → run.completed → 닫기.
 * 그 전에 끊기면 반영하지 않는다. 반영이 실패하면 run.failed를 보내고 닫는다.</li>
 * </ol>
 * 저장된 단계만 보내고 Claude·RAG 포트를 부르지 않는다. 로그에는 실행 ID와 결과만 남긴다(글 본문 없음).
 */
@Service
public class RunStreamer {

	static final String REPLAY_LABEL = "저장된 실행 재생(고정 데이터 기준)";
	static final String FAILED_MESSAGE = "재생이 끊겼습니다. 다시 눌러 주세요.";

	private static final Logger log = LoggerFactory.getLogger(RunStreamer.class);

	enum Outcome {
		COMPLETED, DISCONNECTED, APPLIED_THEN_DISCONNECTED, FAILED
	}

	private final RunRepository runs;
	private final RunStepRepository steps;
	private final Map<RunKind, RunCompletion> completions = new EnumMap<>(RunKind.class);
	private final VisitorService visitors;
	private final TransactionTemplate tx;
	private final int replayGapMaxMs;

	public RunStreamer(RunRepository runs, RunStepRepository steps, List<RunCompletion> completions,
			VisitorService visitors, TransactionTemplate tx, OpsProperties props) {
		this.runs = runs;
		this.steps = steps;
		for (RunCompletion c : completions) {
			if (this.completions.put(c.kind(), c) != null) {
				throw new IllegalStateException("RunCompletion이 종류마다 하나여야 한다: " + c.kind());
			}
		}
		this.visitors = visitors;
		this.tx = tx;
		this.replayGapMaxMs = props.replayGapMaxMs();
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
		SseEmitter emitter = new SseEmitter();
		AtomicBoolean closed = new AtomicBoolean(false);
		emitter.onCompletion(() -> closed.set(true));
		emitter.onTimeout(() -> closed.set(true));
		emitter.onError(e -> closed.set(true));
		Thread.ofVirtual().name("replay-" + runId).start(() -> {
			Outcome outcome = stream(run, stored, completion, visitorId, emitter, closed);
			log.info("재생 스트림 종료 runId={} outcome={}", runId, outcome);
		});
		return emitter;
	}

	private Outcome stream(Run run, List<RunStep> stored, RunCompletion completion, String visitorId,
			SseEmitter emitter, AtomicBoolean closed) {
		try {
			send(emitter, "run.started", new RunStartedEvent(run.getId(), run.getKind(), true, REPLAY_LABEL,
					stored.stream().map(RunStep::getStep).toList()));
			for (RunStep s : stored) {
				Thread.sleep(effectiveGapMs(s.getGapMs(), replayGapMaxMs));
				if (closed.get()) {
					return Outcome.DISCONNECTED;
				}
				send(emitter, "step.completed", new StepCompletedEvent(s.getSeq(), s.getStep(), s.getStep().label(),
						s.getStatus(), s.getSummary()));
			}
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
				visitors.lock(visitorId);
				return completion.complete(run, visitorId);
			});
		} catch (RuntimeException e) {
			log.error("재생 반영 실패 runId={} type={}", run.getId(), e.getClass().getSimpleName());
			try {
				send(emitter, "run.failed", new RunFailedEvent(run.getId(), FAILED_MESSAGE));
				emitter.complete();
			} catch (IOException | IllegalStateException sendError) {
				closeQuietly(emitter, sendError);
			}
			return Outcome.FAILED;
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
