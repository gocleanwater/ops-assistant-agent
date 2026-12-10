package com.opsassistant.adapter.claude;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlock;
import com.opsassistant.adapter.SecretEnv;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PortCallException;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Anthropic 공식 Java SDK(com.anthropic:anthropic-java)로 Messages API를 부른다.
 * <ul>
 * <li>구조화 출력: {@code output_config.format = {type: json_schema, schema: LlmCall.outputSchemaJson}}.
 * claude-opus-5-5는 강제 tool_choice(any/tool)를 400으로 거절하므로 도구 강제 호출 방식은 쓰지 않는다.</li>
 * <li>SDK 자체 재시도는 0. 재시도는 {@code seed.guard.RetryingLlm}이 한다.</li>
 * <li>응답을 받은 뒤의 실패(stop_reason, JSON 아님)는 {@link PortCallException}에 그 응답의 토큰을 싣는다(예산 집계용).</li>
 * <li>키, 요청 본문, 응답 본문은 로그와 예외 메시지에 넣지 않는다. SDK 예외는 원인으로 붙이지 않는다(SDK 메시지에 응답 본문이 들어 있다).</li>
 * </ul>
 */
public class ClaudeLlmAdapter implements LlmPort, AutoCloseable {

	static final String API_KEY_ENV = "ANTHROPIC_API_KEY";

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private final AnthropicClient client;
	private final String model;

	/**
	 * @param baseUrl 테스트에서 로컬 서버를 가리킬 때만 준다. null이면 SDK 기본 주소.
	 */
	public ClaudeLlmAdapter(String apiKey, String baseUrl, String model, Duration timeout) {
		AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
				.apiKey(apiKey)
				.timeout(timeout)
				.maxRetries(0);
		if (baseUrl != null) {
			builder.baseUrl(baseUrl);
		}
		this.client = builder.build();
		this.model = model;
	}

	/** 키는 환경 변수 ANTHROPIC_API_KEY에서만 읽는다. 없으면 바로 실패한다. */
	public static ClaudeLlmAdapter fromEnvironment(String model, int timeoutSec, SecretEnv env) {
		String key = env.get(API_KEY_ENV);
		if (key == null || key.isBlank()) {
			throw new IllegalStateException(
					"환경 변수 " + API_KEY_ENV + "가 없습니다. Claude를 부르는 시드 명령은 이 키가 있어야 합니다(load 명령은 키 없이 돕니다).");
		}
		return new ClaudeLlmAdapter(key.strip(), null, model, Duration.ofSeconds(timeoutSec));
	}

	@Override
	public LlmReply call(LlmCall call) {
		MessageCreateParams params = MessageCreateParams.builder()
				.model(model)
				.maxTokens(call.maxOutputTokens())
				.system(call.system())
				.addUserMessage(call.user())
				.outputConfig(OutputConfig.builder().format(jsonFormat(call.outputSchemaJson())).build())
				.build();

		Message message;
		try {
			message = client.messages().create(params);
		} catch (AnthropicServiceException e) {
			throw new PortCallException("Claude 호출 실패(" + call.type() + "): HTTP " + e.statusCode(), null);
		} catch (AnthropicException e) {
			throw new PortCallException(
					"Claude 호출 실패(" + call.type() + "): " + e.getClass().getSimpleName() + " (시간 초과 또는 연결 오류)", null);
		}

		int inputTokens = Math.toIntExact(message.usage().inputTokens());
		int outputTokens = Math.toIntExact(message.usage().outputTokens());
		String stop = message.stopReason().map(StopReason::asString).orElse("none");
		if (!"end_turn".equals(stop)) {
			throw new PortCallException("Claude 응답을 쓸 수 없습니다(" + call.type() + "): stop_reason=" + stop, inputTokens,
					outputTokens);
		}
		// thinking 블록(claude-opus-5-5는 생각이 항상 켜져 있다)은 버리고 text 블록만 잇는다.
		String text = message.content().stream()
				.flatMap(block -> block.text().stream())
				.map(TextBlock::text)
				.collect(Collectors.joining());
		JsonNode json;
		try {
			json = MAPPER.readTree(text);
		} catch (JacksonException e) {
			// 원인을 붙이지 않는다: Jackson 메시지에 응답 본문 일부가 들어 있다.
			throw new PortCallException("Claude 응답이 JSON이 아닙니다(" + call.type() + ")", inputTokens, outputTokens);
		}
		if (json == null || !json.isObject()) {
			throw new PortCallException("Claude 응답이 JSON 객체가 아닙니다(" + call.type() + ")", inputTokens, outputTokens);
		}
		return new LlmReply(json, inputTokens, outputTokens, message.model().asString());
	}

	/** LlmCall.outputSchemaJson(JSON Schema 문자열)을 SDK의 JsonOutputFormat으로 옮긴다. */
	@SuppressWarnings("unchecked")
	static JsonOutputFormat jsonFormat(String schemaJson) {
		Map<String, Object> schema;
		try {
			schema = MAPPER.readValue(schemaJson, Map.class);
		} catch (JacksonException e) {
			throw new IllegalArgumentException("outputSchemaJson이 JSON 객체가 아닙니다", e);
		}
		JsonOutputFormat.Schema.Builder builder = JsonOutputFormat.Schema.builder();
		schema.forEach((key, value) -> builder.putAdditionalProperty(key, JsonValue.from(value)));
		return JsonOutputFormat.builder().schema(builder.build()).build();
	}

	@Override
	public void close() {
		client.close();
	}
}
