package com.opsassistant.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.opsassistant.adapter.claude.ClaudeLlmAdapter;
import com.opsassistant.adapter.rag.HttpRagAdapter;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.support.LocalHttpServer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 진짜 어댑터가 키·토큰·요청 본문·응답 본문을 로그나 예외 메시지에 남기지 않는다. 로컬 서버만 쓴다. */
@ExtendWith(OutputCaptureExtension.class)
class RealAdapterSafetyTests {

	static final String KEY = "sk-test-SECRETKEY-123";
	static final String TOKEN = "rag-SECRETTOKEN-456";
	static final String SYSTEM = "SYSTEM-BODY-MARKER";
	static final String USER = "USER-BODY-MARKER";
	static final String REPLY = "REPLY-BODY-MARKER";
	static final String RAG_TEXT = "RAG-QUERY-MARKER";
	static final String RAG_ERROR = "RAG-ERROR-BODY-MARKER";

	@Test
	void realAdaptersNeverLogSecretsOrBodies(CapturedOutput output) {
		List<String> messages = new ArrayList<>();
		String schema = "{\"type\":\"object\",\"properties\":{\"r\":{\"type\":\"string\"}},\"required\":[\"r\"],\"additionalProperties\":false}";
		LlmCall call = new LlmCall(CallType.SUMMARY, SYSTEM, USER, schema, 100);

		try (LocalHttpServer claude = new LocalHttpServer()) {
			claude.enqueue(200, """
					{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
					 "content":[{"type":"text","text":"{\\"r\\":\\"%s\\"}"}],
					 "stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":1,"output_tokens":1}}"""
					.formatted(REPLY));
			claude.enqueue(200, """
					{"id":"msg_2","type":"message","role":"assistant","model":"claude-opus-5-5",
					 "content":[{"type":"text","text":"not json %s"}],
					 "stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":1,"output_tokens":1}}"""
					.formatted(REPLY));
			claude.enqueue(500, "{\"type\":\"error\",\"error\":{\"type\":\"api_error\",\"message\":\"" + REPLY + "\"}}");
			try (ClaudeLlmAdapter adapter = new ClaudeLlmAdapter(KEY, claude.baseUrl(), "claude-opus-5-5",
					Duration.ofSeconds(5))) {
				adapter.call(call);
				messages.add(describe(catchThrowable(() -> adapter.call(call))));
				messages.add(describe(catchThrowable(() -> adapter.call(call))));
			}
		}

		try (LocalHttpServer rag = new LocalHttpServer()) {
			rag.enqueue(200, "{\"results\":[{\"post_id\":\"R-1\",\"score\":0.5}]}");
			rag.enqueue(401, "{\"detail\":\"" + RAG_ERROR + "\"}");
			rag.enqueue(503, "{\"detail\":\"" + RAG_ERROR + "\"}");
			HttpRagAdapter adapter = new HttpRagAdapter(rag.baseUrl(), TOKEN, Duration.ofSeconds(5));
			adapter.searchPosts(RAG_TEXT, "pkg", 8, List.of());
			messages.add(describe(catchThrowable(() -> adapter.searchManual(RAG_TEXT, 6))));
			messages.add(describe(catchThrowable(adapter::health)));
		}

		String all = output.getAll() + String.join("\n", messages);
		assertThat(messages).allSatisfy(m -> assertThat(m).isNotBlank());
		for (String secret : List.of(KEY, TOKEN, SYSTEM, USER, REPLY, RAG_TEXT, RAG_ERROR)) {
			assertThat(all).as(secret).doesNotContain(secret);
		}
	}

	/** 예외와 그 원인 사슬의 메시지를 모두 이어 붙인다. */
	static String describe(Throwable t) {
		StringBuilder sb = new StringBuilder();
		for (Throwable c = t; c != null; c = c.getCause()) {
			sb.append(c.getClass().getName()).append(": ").append(c.getMessage()).append('\n');
		}
		return sb.toString();
	}
}
