package com.opsassistant.seed.port;

/**
 * 시간 초과, HTTP 오류, 쓸 수 없는 응답, 재시도 실패.
 * Claude가 응답을 돌려준 뒤 실패한 경우(stop_reason이 end_turn이 아님, JSON 아님 등)에는 그 응답의 입력·출력 토큰을 싣는다(NFR-08 비용 집계용).
 * 응답을 받지 못한 실패(시간 초과, HTTP 오류)와 RAG 실패에서는 둘 다 null이다. 응답 본문은 싣지 않는다.
 */
public class PortCallException extends RuntimeException {

	private final Integer inputTokens;
	private final Integer outputTokens;

	public PortCallException(String message, Throwable cause) {
		super(message, cause);
		this.inputTokens = null;
		this.outputTokens = null;
	}

	/** 응답을 받았지만 쓸 수 없을 때. 그 응답이 쓴 토큰을 싣는다. */
	public PortCallException(String message, int inputTokens, int outputTokens) {
		super(message, null);
		this.inputTokens = inputTokens;
		this.outputTokens = outputTokens;
	}

	/** 응답이 쓴 입력 토큰. 모르면 null. */
	public Integer inputTokens() {
		return inputTokens;
	}

	/** 응답이 쓴 출력 토큰. 모르면 null. */
	public Integer outputTokens() {
		return outputTokens;
	}
}
