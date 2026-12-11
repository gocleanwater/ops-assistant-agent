package com.opsassistant.adapter.rag;

import com.opsassistant.adapter.SecretEnv;
import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * RAG 서버 HTTP 어댑터(04-api.md 2부). 필드는 snake_case로 보내고 받는다. 모르는 응답 필드는 무시한다.
 * 401·503·그 밖의 오류 상태, 시간 초과, 깨진 응답은 {@link PortCallException}(상태 코드만, 본문 없음). 토큰과 본문은 로그에 찍지 않는다.
 */
public class HttpRagAdapter implements RagSearchPort {

	static final String TOKEN_ENV = "RAG_INTERNAL_TOKEN";
	static final String TOKEN_HEADER = "X-Internal-Token";

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private final RestClient client;

	public HttpRagAdapter(String baseUrl, String token, Duration timeout) {
		// HTTP/1.1로 고정한다. 기본값(HTTP/2)이면 http:// 연결에서 Upgrade: h2c 헤더가 붙는데,
		// RAG 서버(uvicorn httptools)는 본문이 있는 POST에 이 헤더가 있으면 400으로 거절한다.
		HttpClient http = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(timeout)
				.build();
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
		factory.setReadTimeout(timeout);
		this.client = RestClient.builder()
				.baseUrl(baseUrl)
				.requestFactory(factory)
				.defaultHeader(TOKEN_HEADER, token)
				.build();
	}

	/** 토큰은 환경 변수 RAG_INTERNAL_TOKEN에서만 읽는다. 없으면 바로 실패한다. */
	public static HttpRagAdapter fromEnvironment(String baseUrl, int timeoutSec, SecretEnv env) {
		String token = env.get(TOKEN_ENV);
		if (token == null || token.isBlank()) {
			throw new IllegalStateException(
					"환경 변수 " + TOKEN_ENV + "가 없습니다. RAG를 부르는 시드 명령은 이 토큰이 있어야 합니다(load 명령은 토큰 없이 돕니다).");
		}
		return new HttpRagAdapter(baseUrl, token.strip(), Duration.ofSeconds(timeoutSec));
	}

	@Override
	public List<PostHit> searchPosts(String text, String packageId, int topK, List<String> excludePostIds) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("text", text);
		body.put("package_id", packageId);
		body.put("top_k", topK);
		if (excludePostIds != null) {
			body.put("exclude_post_ids", excludePostIds);
		}
		JsonNode res = post("/rag/v1/search/posts", body);
		List<PostHit> hits = new ArrayList<>();
		for (JsonNode r : results(res, "/rag/v1/search/posts")) {
			hits.add(new PostHit(requiredText(r, "post_id", "/rag/v1/search/posts"), r.path("score").asDouble()));
		}
		return hits;
	}

	@Override
	public List<ClauseHit> searchManual(String query, int topK) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("query", query);
		body.put("top_k", topK);
		JsonNode res = post("/rag/v1/search/manual", body);
		List<ClauseHit> hits = new ArrayList<>();
		for (JsonNode r : results(res, "/rag/v1/search/manual")) {
			hits.add(new ClauseHit(requiredText(r, "clause_id", "/rag/v1/search/manual"), r.path("score").asDouble()));
		}
		return hits;
	}

	@Override
	public RagHealth health() {
		String path = "/rag/v1/health";
		JsonNode res = send(path, client.get().uri(path));
		Instant builtAt = null;
		String builtAtText = res.path("index_built_at").asString(null);
		if (builtAtText != null) {
			try {
				builtAt = Instant.parse(builtAtText);
			} catch (DateTimeParseException e) {
				throw new PortCallException("RAG 응답 형식 오류: " + path + " index_built_at", null);
			}
		}
		return new RagHealth(res.path("status").asString(null), res.path("post_count").asInt(),
				res.path("clause_count").asInt(), res.path("embedding_model").asString(null), builtAt);
	}

	private JsonNode post(String path, Map<String, Object> body) {
		String json = MAPPER.writeValueAsString(body);
		return send(path, client.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(json));
	}

	private JsonNode send(String path, RestClient.RequestHeadersSpec<?> spec) {
		String text;
		try {
			text = spec.exchange((request, response) -> {
				int status = response.getStatusCode().value();
				if (response.getStatusCode().isError()) {
					throw new PortCallException("RAG 호출 실패: " + path + " HTTP " + status, null);
				}
				return new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
			});
		} catch (RestClientException | UncheckedIOException e) {
			throw new PortCallException("RAG 호출 실패: " + path + " (시간 초과 또는 연결 오류: " + e.getClass().getSimpleName() + ")",
					null);
		}
		try {
			JsonNode node = MAPPER.readTree(text);
			if (node == null || !node.isObject()) {
				throw new PortCallException("RAG 응답 형식 오류: " + path, null);
			}
			return node;
		} catch (JacksonException e) {
			throw new PortCallException("RAG 응답 형식 오류: " + path, null);
		}
	}

	private static JsonNode results(JsonNode res, String path) {
		JsonNode results = res.get("results");
		if (results == null || !results.isArray()) {
			throw new PortCallException("RAG 응답 형식 오류: " + path + " results", null);
		}
		return results;
	}

	private static String requiredText(JsonNode node, String field, String path) {
		String value = node.path(field).asString(null);
		if (value == null || value.isBlank()) {
			throw new PortCallException("RAG 응답 형식 오류: " + path + " " + field, null);
		}
		return value;
	}
}
