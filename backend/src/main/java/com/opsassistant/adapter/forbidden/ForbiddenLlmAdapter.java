package com.opsassistant.adapter.forbidden;

import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import java.util.concurrent.atomic.AtomicInteger;

/** 공개 서버용. 부르면 횟수를 올리고 예외를 던진다. */
public class ForbiddenLlmAdapter implements LlmPort {

	private final AtomicInteger callCount = new AtomicInteger();

	@Override
	public LlmReply call(LlmCall call) {
		callCount.incrementAndGet();
		throw new IllegalStateException("공개 모드에서는 Claude를 호출할 수 없습니다");
	}

	public int callCount() {
		return callCount.get();
	}
}
