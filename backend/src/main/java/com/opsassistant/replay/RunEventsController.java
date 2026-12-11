package com.opsassistant.replay;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorResponse;
import com.opsassistant.visitor.VisitorId;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 과정 스트림 (API 1.6 GET /runs/{runId}/events?visitorId=, SSE). 방문자 ID는 이 경로에서만 쿼리로 받는다(API 0.1).
 * 대상 검사·방문자 ID 오류는 스트림을 열지 않고 JSON 오류 본문으로 돌려준다.
 */
@RestController
@RequestMapping("/api/v1")
public class RunEventsController {

	private final RunStreamer streamer;

	public RunEventsController(RunStreamer streamer) {
		this.streamer = streamer;
	}

	@GetMapping("/runs/{runId}/events")
	public SseEmitter events(@PathVariable String runId, VisitorId visitorId) {
		return streamer.open(runId, visitorId.value());
	}

	/** EventSource는 Accept: text/event-stream을 보내므로 오류 본문의 형식을 JSON으로 못박는다. */
	@ExceptionHandler(ApiException.class)
	ResponseEntity<ErrorResponse> handleApi(ApiException e) {
		return ResponseEntity.status(e.code().status())
				.contentType(MediaType.APPLICATION_JSON)
				.body(ErrorResponse.of(e.code(), e.getMessage()));
	}

	/**
	 * 재생 중 연결이 끊기면 스트림을 오류로 끝낸다. 보낼 곳이 없으므로 응답을 쓰지 않는다(전역 처리기의 500 기록으로 가지 않게 여기서 받는다).
	 * 반영하지 않은 것은 {@link RunStreamer}가 정한다.
	 */
	@ExceptionHandler(AsyncRequestNotUsableException.class)
	void handleDisconnected() {
		// 끊긴 연결에는 쓸 것이 없다.
	}
}
