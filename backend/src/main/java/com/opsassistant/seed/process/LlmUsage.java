package com.opsassistant.seed.process;

import com.opsassistant.seed.port.LlmReply;

/** 글 한 건을 처리하는 동안의 Claude 토큰 합과 모델 이름(run에 저장). */
public final class LlmUsage {

	private int inputTokens;
	private int outputTokens;
	private String model;

	public void add(LlmReply reply) {
		inputTokens += reply.inputTokens();
		outputTokens += reply.outputTokens();
		if (reply.model() != null && !reply.model().isBlank()) {
			model = reply.model();
		}
	}

	public int inputTokens() {
		return inputTokens;
	}

	public int outputTokens() {
		return outputTokens;
	}

	/** 받은 응답이 없으면 null. */
	public String model() {
		return model;
	}
}
