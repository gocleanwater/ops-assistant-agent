package com.opsassistant.seed.port;

/** Claude 호출 포트. 공개 서버에서는 부르면 안 된다. */
public interface LlmPort {

	LlmReply call(LlmCall call);
}
