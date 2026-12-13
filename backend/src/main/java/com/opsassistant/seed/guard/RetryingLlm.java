package com.opsassistant.seed.guard;

import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;

/** Claude 포트를 감싸 실패(PortCallException) 때 ops.retry-count번, ops.retry-backoff-ms만큼 기다린 뒤 다시 부른다(NFR-09). */
public class RetryingLlm implements LlmPort {

	private final LlmPort delegate;
	private final int retryCount;
	private final long backoffMs;

	public RetryingLlm(LlmPort delegate, int retryCount, long backoffMs) {
		this.delegate = delegate;
		this.retryCount = retryCount;
		this.backoffMs = backoffMs;
	}

	@Override
	public LlmReply call(LlmCall call) {
		return RetryingCalls.run(retryCount, backoffMs, "Claude " + call.type(), () -> delegate.call(call));
	}
}
