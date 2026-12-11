package com.opsassistant.seed.guard;

import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;

/** Claude 포트를 감싸 실패(PortCallException) 때 ops.retry-count번 다시 부른다(NFR-09). */
public class RetryingLlm implements LlmPort {

	private final LlmPort delegate;
	private final int retryCount;

	public RetryingLlm(LlmPort delegate, int retryCount) {
		this.delegate = delegate;
		this.retryCount = retryCount;
	}

	@Override
	public LlmReply call(LlmCall call) {
		return RetryingCalls.run(retryCount, "Claude " + call.type(), () -> delegate.call(call));
	}
}
