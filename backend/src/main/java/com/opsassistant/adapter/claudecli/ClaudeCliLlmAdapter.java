package com.opsassistant.adapter.claudecli;

import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PortCallException;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Claude API 대신 이 컴퓨터에 설치된 Claude CLI({@code claude -p})를 실행한다. API 키가 필요 없고, CLI에 로그인된 계정으로 호출된다.
 * <ul>
 * <li>도구를 모두 끈다({@code --tools ""}). CLI는 파일을 읽고 명령을 실행하는 에이전트라, 유저 글 안의 지시문이 서버에서 실행되지 않게 한다.</li>
 * <li>사용자·프로젝트 설정, MCP 서버, 스킬을 읽지 않고 대화도 저장하지 않는다. 실행기는 빈 작업 폴더에서 돈다.</li>
 * <li>유저 글은 표준 입력으로 보낸다(명령 줄에 넣지 않는다). 시스템 프롬프트와 출력 형식(JSON Schema)은 옵션으로 준다.</li>
 * <li>응답은 {@code --output-format json}의 {@code structured_output}을 쓴다. 입력 토큰은 캐시 쓰기·읽기 토큰까지 더한다.</li>
 * <li>{@link LlmCall#maxOutputTokens()}는 쓰지 않는다. CLI에는 호출별 출력 상한 옵션이 없다.</li>
 * <li>재시도와 사용량 집계는 API 어댑터와 같이 {@code seed.guard}가 한다. 응답을 받은 뒤의 실패에는 그 응답의 토큰을 싣는다.</li>
 * <li>CLI 출력(본문)은 로그와 예외 메시지에 넣지 않는다.</li>
 * </ul>
 */
public class ClaudeCliLlmAdapter implements LlmPort {

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private final String command;
	private final String model;
	private final Duration timeout;
	private final CliRunner runner;

	public ClaudeCliLlmAdapter(String command, String model, Duration timeout, CliRunner runner) {
		this.command = command;
		this.model = model;
		this.timeout = timeout;
		this.runner = runner;
	}

	/** 빈 임시 폴더에서 실제 프로세스로 실행하는 어댑터. 만들 때는 CLI를 부르지 않는다. */
	public static ClaudeCliLlmAdapter create(String command, String model, int timeoutSec) {
		return new ClaudeCliLlmAdapter(command, model, Duration.ofSeconds(timeoutSec), ProcessCliRunner.inEmptyTempDir());
	}

	@Override
	public LlmReply call(LlmCall call) {
		List<String> args = List.of(command, "-p",
				"--output-format", "json",
				"--json-schema", call.outputSchemaJson(),
				"--system-prompt", call.system(),
				"--model", model,
				"--tools", "",
				"--setting-sources", "",
				"--strict-mcp-config",
				"--disable-slash-commands",
				"--no-session-persistence");

		CliResult result;
		try {
			result = runner.run(args, call.user(), timeout);
		} catch (TimeoutException e) {
			throw new PortCallException("Claude CLI 호출 실패(" + call.type() + "): 시간 초과(" + timeout.toSeconds() + "초)", null);
		} catch (IOException e) {
			// 원인을 붙이지 않는다: 메시지에 명령 줄(시스템 프롬프트)이 들어갈 수 있다.
			throw new PortCallException("Claude CLI를 실행하지 못했습니다(" + call.type() + "): 명령 '" + command
					+ "'가 설치돼 있고 로그인돼 있는지 확인하세요", null);
		}

		JsonNode root;
		try {
			root = MAPPER.readTree(result.stdout());
		} catch (JacksonException e) {
			root = null;
		}
		if (root == null || !root.isObject()) {
			throw new PortCallException("Claude CLI 출력이 JSON이 아닙니다(" + call.type() + "): 종료 코드 " + result.exitCode()
					+ " (로그인이 안 됐거나 CLI 버전이 맞지 않을 수 있습니다)", null);
		}

		JsonNode usage = root.path("usage");
		int inputTokens = usage.path("input_tokens").asInt(0) + usage.path("cache_creation_input_tokens").asInt(0)
				+ usage.path("cache_read_input_tokens").asInt(0);
		int outputTokens = usage.path("output_tokens").asInt(0);

		String subtype = root.path("subtype").asString("none");
		if (root.path("is_error").asBoolean(false) || !"success".equals(subtype)) {
			JsonNode status = root.path("api_error_status");
			throw new PortCallException("Claude CLI 응답을 쓸 수 없습니다(" + call.type() + "): subtype=" + subtype
					+ (status.isNumber() ? ", HTTP " + status.asInt() : ""), inputTokens, outputTokens);
		}
		JsonNode output = root.path("structured_output");
		if (!output.isObject()) {
			throw new PortCallException("Claude CLI 응답에 구조화 출력이 없습니다(" + call.type() + ")", inputTokens,
					outputTokens);
		}
		return new LlmReply(output, inputTokens, outputTokens, usedModel(root.path("modelUsage")));
	}

	/** 응답이 알려 준 모델 이름. 설정한 모델이 있으면 그 이름, 없으면 첫 이름, 그것도 없으면 설정 값. */
	private String usedModel(JsonNode modelUsage) {
		if (!modelUsage.isObject() || modelUsage.isEmpty()) {
			return model;
		}
		for (var entry : modelUsage.properties()) {
			if (entry.getKey().startsWith(model)) {
				return entry.getKey();
			}
		}
		return modelUsage.properties().iterator().next().getKey();
	}
}
