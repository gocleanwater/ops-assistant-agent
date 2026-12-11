package com.opsassistant.adapter.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.support.LocalHttpServer;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 로컬 HTTP 서버로만 확인한다. 실제 Anthropic API를 부르지 않는다. */
class ClaudeLlmAdapterTests {

	static final String KEY = "test-key-not-real";
	static final String SCHEMA = """
			{"type":"object","properties":{"summary":{"type":"string"}},"required":["summary"],"additionalProperties":false}""";

	static String message(String text, String stopReason) {
		String escaped = text.replace("\\", "\\\\").replace("\"", "\\\"");
		return """
				{"id":"msg_test","type":"message","role":"assistant","model":"claude-opus-5-5",
				 "content":[{"type":"text","text":"%s"}],
				 "stop_reason":"%s","stop_sequence":null,
				 "usage":{"input_tokens":120,"output_tokens":35}}""".formatted(escaped, stopReason);
	}

	final JsonMapper mapper = JsonMapper.builder().build();
	final LocalHttpServer server = new LocalHttpServer();
	ClaudeLlmAdapter adapter;

	@AfterEach
	void tearDown() {
		if (adapter != null) {
			adapter.close();
		}
		server.close();
	}

	ClaudeLlmAdapter adapter(Duration timeout) {
		adapter = new ClaudeLlmAdapter(KEY, server.baseUrl(), "claude-opus-5-5", timeout);
		return adapter;
	}

	static LlmCall call() {
		return new LlmCall(CallType.SUMMARY, "system text", "user text", SCHEMA, 512);
	}

	@Test
	void claudeAdapterSendsStructuredOutputSchemaAndParsesReply() {
		server.enqueue(200, message("{\"summary\":\"요약\"}", "end_turn"));

		LlmReply reply = adapter(Duration.ofSeconds(5)).call(call());

		assertThat(reply.json().get("summary").asString()).isEqualTo("요약");
		assertThat(reply.inputTokens()).isEqualTo(120);
		assertThat(reply.outputTokens()).isEqualTo(35);
		assertThat(reply.model()).isEqualTo("claude-opus-5-5");

		assertThat(server.requests()).hasSize(1);
		LocalHttpServer.Recorded req = server.requests().get(0);
		assertThat(req.path()).isEqualTo("/v1/messages");
		// SDK 3.19는 키를 "Authorization: Bearer <키>"로 보낸다(X-Api-Key는 이미 있으면 그대로 둔다).
		assertThat(KEY.equals(req.header("X-Api-Key")) || ("Bearer " + KEY).equals(req.header("Authorization")))
				.as("요청에 설정한 키가 실려 있다").isTrue();
		JsonNode body = mapper.readTree(req.body());
		assertThat(body.get("model").asString()).isEqualTo("claude-opus-5-5");
		assertThat(body.get("max_tokens").asInt()).isEqualTo(512);
		assertThat(body.get("system").asString()).isEqualTo("system text");
		assertThat(body.get("messages").get(0).get("role").asString()).isEqualTo("user");
		assertThat(body.get("messages").get(0).toString()).contains("user text");
		JsonNode format = body.get("output_config").get("format");
		assertThat(format.get("type").asString()).isEqualTo("json_schema");
		assertThat(format.get("schema")).isEqualTo(mapper.readTree(SCHEMA));
		assertThat(body.has("tools")).isFalse();
		assertThat(body.has("tool_choice")).isFalse();
	}

	@Test
	void claudeAdapterNonJsonReplyBecomesPortCallException() {
		server.enqueue(200, message("이건 JSON이 아님", "end_turn"));
		assertThatThrownBy(() -> adapter(Duration.ofSeconds(5)).call(call()))
				.isInstanceOf(PortCallException.class);
	}

	@Test
	void claudeAdapterRefusalOrTruncationBecomesPortCallException() {
		server.enqueue(200, message("{\"summary\":\"a\"}", "refusal"));
		server.enqueue(200, message("{\"summ", "max_tokens"));
		ClaudeLlmAdapter a = adapter(Duration.ofSeconds(5));
		assertThatThrownBy(() -> a.call(call())).isInstanceOf(PortCallException.class).hasMessageContaining("refusal");
		assertThatThrownBy(() -> a.call(call())).isInstanceOf(PortCallException.class).hasMessageContaining("max_tokens");
	}

	@Test
	void failureAfterResponseCarriesThatResponsesTokens() {
		server.enqueue(200, message("이건 JSON이 아님", "end_turn"));
		server.enqueue(200, message("[1,2]", "end_turn"));
		server.enqueue(200, message("{\"summ", "max_tokens"));
		ClaudeLlmAdapter a = adapter(Duration.ofSeconds(5));
		for (int i = 0; i < 3; i++) {
			assertThatThrownBy(() -> a.call(call()))
					.isInstanceOfSatisfying(PortCallException.class, e -> {
						assertThat(e.inputTokens()).isEqualTo(120);
						assertThat(e.outputTokens()).isEqualTo(35);
						assertThat(e.getMessage()).doesNotContain("summ").doesNotContain("이건");
					});
		}
	}

	@Test
	void failureWithoutResponseHasNoTokens() {
		server.enqueue(500, "{\"type\":\"error\",\"error\":{\"type\":\"api_error\",\"message\":\"x\"}}");
		assertThatThrownBy(() -> adapter(Duration.ofSeconds(5)).call(call()))
				.isInstanceOfSatisfying(PortCallException.class, e -> {
					assertThat(e.inputTokens()).isNull();
					assertThat(e.outputTokens()).isNull();
				});
	}

	@Test
	void claudeAdapterHttpErrorBecomesPortCallExceptionWithoutSdkRetry() {
		server.enqueue(500, "{\"type\":\"error\",\"error\":{\"type\":\"api_error\",\"message\":\"secret-ish body\"}}");
		server.enqueue(200, message("{\"summary\":\"a\"}", "end_turn"));
		assertThatThrownBy(() -> adapter(Duration.ofSeconds(5)).call(call()))
				.isInstanceOf(PortCallException.class)
				.hasMessageContaining("500")
				.satisfies(e -> assertThat(e.getMessage()).doesNotContain("secret-ish body"));
		assertThat(server.requests()).hasSize(1);
	}

	@Test
	void claudeAdapterTimeoutBecomesPortCallException() {
		server.enqueue(new LocalHttpServer.Reply(200, message("{\"summary\":\"a\"}", "end_turn"), 2000));
		assertThatThrownBy(() -> adapter(Duration.ofMillis(300)).call(call()))
				.isInstanceOf(PortCallException.class);
		assertThat(server.requests()).hasSize(1);
	}

	@Test
	void claudeAdapterRequiresApiKeyFromEnvironment() {
		assertThatThrownBy(() -> ClaudeLlmAdapter.fromEnvironment("claude-opus-5-5", 60, Map.<String, String>of()::get))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ANTHROPIC_API_KEY");
		assertThatThrownBy(() -> ClaudeLlmAdapter.fromEnvironment("claude-opus-5-5", 60,
				Map.of("ANTHROPIC_API_KEY", "  ")::get))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ANTHROPIC_API_KEY");
	}
}
