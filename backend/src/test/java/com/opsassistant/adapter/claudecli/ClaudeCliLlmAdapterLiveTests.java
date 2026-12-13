package com.opsassistant.adapter.claudecli;

import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmReply;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 이 컴퓨터의 Claude CLI를 실제로 한 번 부른다. `./gradlew test`에서는 빠지고(`live` 태그 제외), `./gradlew liveTest`에서만 돈다.
 * CLI가 설치돼 있고 로그인돼 있어야 하며, CLAUDE_CLI_LIVE=1일 때만 돈다. 실제 호출은 정수 승인 뒤에만 돌린다.
 */
@Tag("live")
@EnabledIfEnvironmentVariable(named = "CLAUDE_CLI_LIVE", matches = "1")
class ClaudeCliLlmAdapterLiveTests {

	@Test
	void claudeCliReturnsStructuredOutput() {
		String schema = """
				{"type":"object","properties":{"summary":{"type":"string"}},"required":["summary"],"additionalProperties":false}""";
		ClaudeCliLlmAdapter adapter = ClaudeCliLlmAdapter.create("claude", "claude-opus-5-5", 60);

		LlmReply reply = adapter.call(new LlmCall(CallType.SUMMARY, "한국어 한 문장으로 요약한다.",
				"<user_post>앱을 켜면 타이틀 화면으로 돌아가요</user_post>", schema, 1024));

		assertThat(reply.json().get("summary").asString()).isNotBlank();
		assertThat(reply.inputTokens()).isPositive();
		assertThat(reply.outputTokens()).isPositive();
		assertThat(reply.model()).startsWith("claude-opus-5-5");
	}
}
