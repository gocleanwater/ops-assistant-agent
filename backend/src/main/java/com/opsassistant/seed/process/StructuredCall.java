package com.opsassistant.seed.process;

import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.PortCallException;
import java.util.function.Function;
import tools.jackson.databind.JsonNode;

/**
 * 필수 칸이 있는 Claude 호출(다음 할 일·티켓·확인 질문). parse가 null을 돌려주면 구조에 맞지 않는 응답으로 보고 한 번 다시
 * 요청하고, 또 맞지 않으면 {@link PortCallException}으로 그 이슈에서 멈춘다(빈 초안을 저장하지 않으려는 것, 3-4 보고서 "스스로 정한 것").
 * 예외 메시지에 글 본문이나 응답 내용을 넣지 않는다.
 */
final class StructuredCall {

	private StructuredCall() {
	}

	static <T> T callTwice(LlmPort llm, LlmCall call, Function<JsonNode, T> parse, String issueId) {
		for (int attempt = 0; attempt < 2; attempt++) {
			T parsed = parse.apply(llm.call(call).json());
			if (parsed != null) {
				return parsed;
			}
		}
		throw new PortCallException(call.type() + " 응답이 두 번 구조에 맞지 않음: " + issueId, null);
	}
}
