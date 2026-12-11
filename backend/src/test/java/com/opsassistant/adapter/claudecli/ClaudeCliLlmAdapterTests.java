package com.opsassistant.adapter.claudecli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PortCallException;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

/** 실제 CLI는 부르지 않는다. 가짜 실행기로 명령 줄과 응답 해석만 본다. */
class ClaudeCliLlmAdapterTests {

	static final String SCHEMA = """
			{"type":"object","properties":{"summary":{"type":"string"}},"required":["summary"],"additionalProperties":false}""";

	static final String SUCCESS = """
			{"type":"result","subtype":"success","is_error":false,"stop_reason":"tool_use","num_turns":2,
			 "result":"{\\"summary\\":\\"요약\\"}","structured_output":{"summary":"요약"},
			 "usage":{"input_tokens":2,"cache_creation_input_tokens":1420,"cache_read_input_tokens":300,"output_tokens":133},
			 "modelUsage":{"claude-haiku-5-5":{"inputTokens":1},"claude-opus-5-5":{"inputTokens":2}}}""";

	/** 받은 명령과 입력을 적어 두고 정해 둔 결과를 돌려준다. */
	static class RecordingRunner implements CliRunner {
		final List<List<String>> commands = new ArrayList<>();
		final List<String> stdins = new ArrayList<>();
		Duration timeout;
		private final CliResult result;
		private final Exception failure;

		RecordingRunner(CliResult result) {
			this.result = result;
			this.failure = null;
		}

		RecordingRunner(Exception failure) {
			this.result = null;
			this.failure = failure;
		}

		@Override
		public CliResult run(List<String> command, String stdin, Duration timeout) throws IOException, TimeoutException {
			commands.add(command);
			stdins.add(stdin);
			this.timeout = timeout;
			if (failure instanceof IOException e) {
				throw e;
			}
			if (failure instanceof TimeoutException e) {
				throw e;
			}
			return result;
		}
	}

	static LlmCall call() {
		return new LlmCall(CallType.SUMMARY, "한 문장으로 요약한다.", "<user_post>앱이 튕겨요</user_post>", SCHEMA, 1024);
	}

	static ClaudeCliLlmAdapter adapter(CliRunner runner) {
		return new ClaudeCliLlmAdapter("claude", "claude-opus-5-5", Duration.ofSeconds(60), runner);
	}

	@Test
	void runsCliInPrintModeWithToolsOffAndIsolatedSettings() {
		RecordingRunner runner = new RecordingRunner(new CliResult(0, SUCCESS));

		adapter(runner).call(call());

		List<String> cmd = runner.commands.get(0);
		assertThat(cmd.get(0)).isEqualTo("claude");
		assertThat(cmd).contains("-p", "--strict-mcp-config", "--disable-slash-commands", "--no-session-persistence");
		assertThat(valueAfter(cmd, "--output-format")).isEqualTo("json");
		assertThat(valueAfter(cmd, "--json-schema")).isEqualTo(SCHEMA);
		assertThat(valueAfter(cmd, "--system-prompt")).isEqualTo("한 문장으로 요약한다.");
		assertThat(valueAfter(cmd, "--model")).isEqualTo("claude-opus-5-5");
		// 도구를 모두 끈다: 유저 글 안의 지시문이 서버에서 실행되면 안 된다(입력은 데이터).
		assertThat(valueAfter(cmd, "--tools")).isEmpty();
		// 사용자·프로젝트 설정과 CLAUDE.md를 읽지 않는다.
		assertThat(valueAfter(cmd, "--setting-sources")).isEmpty();
		assertThat(runner.timeout).isEqualTo(Duration.ofSeconds(60));
	}

	@Test
	void sendsUserTextThroughStdinNotArguments() {
		RecordingRunner runner = new RecordingRunner(new CliResult(0, SUCCESS));

		adapter(runner).call(call());

		assertThat(runner.stdins.get(0)).isEqualTo("<user_post>앱이 튕겨요</user_post>");
		assertThat(runner.commands.get(0)).noneMatch(arg -> arg.contains("앱이 튕겨요"));
	}

	@Test
	void returnsStructuredOutputWithTokensAndModel() {
		LlmReply reply = adapter(new RecordingRunner(new CliResult(0, SUCCESS))).call(call());

		assertThat(reply.json().get("summary").asString()).isEqualTo("요약");
		// 입력 토큰은 캐시 쓰기·읽기 토큰까지 더한다.
		assertThat(reply.inputTokens()).isEqualTo(2 + 1420 + 300);
		assertThat(reply.outputTokens()).isEqualTo(133);
		assertThat(reply.model()).isEqualTo("claude-opus-5-5");
	}

	@Test
	void fallsBackToConfiguredModelWhenModelUsageIsMissing() {
		String noModelUsage = """
				{"subtype":"success","is_error":false,"structured_output":{"summary":"요약"},
				 "usage":{"input_tokens":5,"output_tokens":7}}""";

		LlmReply reply = adapter(new RecordingRunner(new CliResult(0, noModelUsage))).call(call());

		assertThat(reply.model()).isEqualTo("claude-opus-5-5");
		assertThat(reply.inputTokens()).isEqualTo(5);
	}

	@Test
	void errorResultCarriesTokensAndHidesBody() {
		String error = """
				{"subtype":"error_during_execution","is_error":true,"api_error_status":429,"result":"비밀 본문",
				 "usage":{"input_tokens":10,"output_tokens":3}}""";

		assertThatThrownBy(() -> adapter(new RecordingRunner(new CliResult(1, error))).call(call()))
				.isInstanceOfSatisfying(PortCallException.class, e -> {
					assertThat(e.getMessage()).contains("SUMMARY", "error_during_execution", "429").doesNotContain("비밀 본문");
					assertThat(e.inputTokens()).isEqualTo(10);
					assertThat(e.outputTokens()).isEqualTo(3);
				});
	}

	@Test
	void missingStructuredOutputFailsWithTokens() {
		String noOutput = """
				{"subtype":"success","is_error":false,"result":"그냥 글","usage":{"input_tokens":10,"output_tokens":3}}""";

		assertThatThrownBy(() -> adapter(new RecordingRunner(new CliResult(0, noOutput))).call(call()))
				.isInstanceOfSatisfying(PortCallException.class, e -> {
					assertThat(e.getMessage()).contains("SUMMARY").doesNotContain("그냥 글");
					assertThat(e.inputTokens()).isEqualTo(10);
					assertThat(e.outputTokens()).isEqualTo(3);
				});
	}

	@Test
	void nonJsonOutputFailsWithoutTokensAndHidesBody() {
		assertThatThrownBy(() -> adapter(new RecordingRunner(new CliResult(1, "Not logged in · 비밀 본문"))).call(call()))
				.isInstanceOfSatisfying(PortCallException.class, e -> {
					assertThat(e.getMessage()).contains("SUMMARY", "종료 코드 1").doesNotContain("비밀 본문");
					assertThat(e.inputTokens()).isNull();
					assertThat(e.outputTokens()).isNull();
				});
	}

	@Test
	void timeoutBecomesPortCallException() {
		assertThatThrownBy(() -> adapter(new RecordingRunner(new TimeoutException())).call(call()))
				.isInstanceOfSatisfying(PortCallException.class, e -> {
					assertThat(e.getMessage()).contains("SUMMARY", "시간 초과");
					assertThat(e.inputTokens()).isNull();
				});
	}

	@Test
	void startFailureBecomesPortCallException() {
		assertThatThrownBy(() -> adapter(new RecordingRunner(new IOException("No such file"))).call(call()))
				.isInstanceOfSatisfying(PortCallException.class, e -> {
					assertThat(e.getMessage()).contains("SUMMARY", "실행하지 못했습니다");
					assertThat(e.inputTokens()).isNull();
				});
	}

	private static String valueAfter(List<String> command, String option) {
		int i = command.indexOf(option);
		assertThat(i).as(option).isNotNegative();
		return command.get(i + 1);
	}
}
