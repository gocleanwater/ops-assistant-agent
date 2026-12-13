package com.opsassistant.publicpath;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.devdata.DevFixture;
import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 작업 4-7: 공개 화면의 모든 요청에서 포트 호출 0회(NFR-11)와 쓰기 요청이 고정 데이터를 바꾸지 않음(FR-37).
 * LlmPort·RagSearchPort에 호출 횟수를 세는 구현을 @Primary로 끼우고, API 1부의 지금 있는 엔드포인트를 모두 성공 경로로 한 번 이상 부른다.
 * 컨트롤러 매핑을 리플렉션으로 모아 부르지 않은 엔드포인트가 없는지도 확인한다. SSE는 실제 포트로 띄운 서버에 HTTP로 붙어 끝까지 읽는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "ops.replay-gap-max-ms=5")
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class, PublicPathPortCallTests.CountingPorts.class})
class PublicPathPortCallTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	static final String LIVLY = DevFixture.LIVLY;
	static final String API = "/api/v1";
	static final String PREP_ITEM_1 = "PCI-livly-3.3.0-r1-01";
	static final JsonMapper JSON = JsonMapper.builder().build();
	static final List<String> FIXED_TABLES = List.of("app", "app_market", "app_update", "change_item",
			"release_note", "post", "post_judgment", "issue_membership", "issue_impact", "manual_clause",
			"post_info_check", "issue_action", "draft", "prep_card", "prep_card_item", "run", "run_step");

	/** 부르면 횟수만 올리고 예외를 던진다. 공개 경로에서는 한 번도 불리면 안 된다. */
	static final class CountingLlm implements LlmPort {
		final AtomicInteger calls = new AtomicInteger();

		@Override
		public LlmReply call(LlmCall call) {
			calls.incrementAndGet();
			throw new IllegalStateException("공개 경로에서 LlmPort를 불렀다");
		}
	}

	static final class CountingRag implements RagSearchPort {
		final AtomicInteger calls = new AtomicInteger();

		@Override
		public List<PostHit> searchPosts(String text, String packageId, int topK, List<String> excludePostIds) {
			calls.incrementAndGet();
			throw new IllegalStateException("공개 경로에서 RagSearchPort를 불렀다");
		}

		@Override
		public List<ClauseHit> searchManual(String query, int topK) {
			calls.incrementAndGet();
			throw new IllegalStateException("공개 경로에서 RagSearchPort를 불렀다");
		}

		@Override
		public RagHealth health() {
			calls.incrementAndGet();
			throw new IllegalStateException("공개 경로에서 RagSearchPort를 불렀다");
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class CountingPorts {
		@Bean
		@Primary
		CountingLlm countingLlm() {
			return new CountingLlm();
		}

		@Bean
		@Primary
		CountingRag countingRag() {
			return new CountingRag();
		}
	}

	@LocalServerPort
	int port;
	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	CountingLlm countingLlm;
	@Autowired
	CountingRag countingRag;
	@Autowired
	@Qualifier("llmPort")
	LlmPort defaultLlm;
	@Autowired
	@Qualifier("ragSearchPort")
	RagSearchPort defaultRag;
	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping handlerMapping;

	final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(5)).build();

	/** 이번 테스트에서 부른 엔드포인트("METHOD 경로 템플릿"). */
	final Set<String> called = new TreeSet<>();

	@BeforeEach
	void reset() {
		testData.reset();
		called.clear();
		countingLlm.calls.set(0);
		countingRag.calls.set(0);
	}

	// ---------------------------------------------------------------- helpers

	JsonNode ok(String method, String template, MockHttpServletRequestBuilder req, int expectedStatus)
			throws Exception {
		called.add(method + " " + API + template);
		MockHttpServletResponse res = mvc.perform(req).andReturn().getResponse();
		assertThat(res.getStatus()).as(method + " " + template + ": " + res.getContentAsString())
				.isEqualTo(expectedStatus);
		String body = res.getContentAsString();
		return body.isEmpty() ? null : JSON.readTree(body);
	}

	JsonNode getOk(String template, String url, String visitor) throws Exception {
		return ok("GET", template, get(URI.create(API + url)).header("X-Visitor-Id", visitor), 200);
	}

	JsonNode postOk(String template, String url, String visitor, String body) throws Exception {
		MockHttpServletRequestBuilder req = post(URI.create(API + url)).header("X-Visitor-Id", visitor);
		if (body != null) {
			req = req.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return ok("POST", template, req, 200);
	}

	record SseEvent(String name, JsonNode data) {
	}

	/** SSE를 끝까지 읽는다. 마지막 이벤트는 run.completed여야 한다. */
	List<SseEvent> streamToEnd(String runId, String visitor) throws Exception {
		called.add("GET " + API + "/runs/{runId}/events");
		HttpRequest req = HttpRequest.newBuilder(
				URI.create("http://localhost:" + port + API + "/runs/" + runId + "/events?visitorId=" + visitor))
				.header("Accept", "text/event-stream").timeout(Duration.ofSeconds(20)).GET().build();
		HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
		assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
		assertThat(res.headers().firstValue("Content-Type").orElse("")).startsWith("text/event-stream");
		List<SseEvent> events = new ArrayList<>();
		String name = null;
		StringBuilder data = new StringBuilder();
		for (String line : res.body().split("\n", -1)) {
			if (line.isEmpty()) {
				if (name != null) {
					events.add(new SseEvent(name, JSON.readTree(data.toString())));
				}
				name = null;
				data.setLength(0);
			} else if (line.startsWith("event:")) {
				name = line.substring("event:".length()).strip();
			} else if (line.startsWith("data:")) {
				data.append(line.substring("data:".length()));
			}
		}
		assertThat(events).isNotEmpty();
		assertThat(events.getFirst().name()).isEqualTo("run.started");
		assertThat(events.getLast().name()).isEqualTo("run.completed");
		assertThat(events.getLast().data().get("applied").asBoolean()).isTrue();
		return events;
	}

	String draftDecision(String draftId, String visitor, String action, Map<String, String> editable,
			String rejectReasonCode) throws Exception {
		String countsVersion = getOk("/drafts/{draftId}", "/drafts/" + draftId, visitor).get("countsVersion")
				.asString();
		ObjectNode body = JSON.createObjectNode();
		body.put("action", action);
		ObjectNode ed = body.putObject("editable");
		editable.forEach(ed::put);
		body.put("countsVersion", countsVersion);
		if (rejectReasonCode == null) {
			body.putNull("rejectReasonCode");
		} else {
			body.put("rejectReasonCode", rejectReasonCode);
		}
		body.putNull("rejectReasonText");
		return body.toString();
	}

	int count(String table, String visitor) {
		return jdbc.queryForObject("select count(*) from " + table + " where visitor_id = ?", Integer.class, visitor);
	}

	/** API 1부의 지금 있는 엔드포인트를 모두 성공 경로로 부른다. 맨 끝에 되돌리기를 부른다. */
	void callEveryPublicEndpoint(String visitor) throws Exception {
		// 1.1 기본 정보, 1.2 타임라인
		getOk("/meta", "/meta", visitor);
		getOk("/apps/{packageId}/timeline", "/apps/" + LIVLY + "/timeline", visitor);

		// 1.3 이슈
		getOk("/apps/{packageId}/issues", "/apps/" + LIVLY + "/issues", visitor);
		getOk("/issues/{issueId}", "/issues/" + DevFixture.ISS_001, visitor);
		getOk("/issues/{issueId}/posts", "/issues/" + DevFixture.ISS_001 + "/posts?page=0&size=20", visitor);
		getOk("/issues/{issueId}/posts", "/issues/" + DevFixture.ISS_001 + "/posts?missingInfoKey=DEVICE", visitor);
		getOk("/issues/{issueId}/snapshot", "/issues/" + DevFixture.ISS_001 + "/snapshot?at=basis", visitor);
		getOk("/issues/{issueId}/posts", "/issues/" + DevFixture.ISS_001 + "/posts?missingInfoKey=DEVICE&at=basis",
				visitor);
		getOk("/manual/clauses/{clauseId}", "/manual/clauses/bug-report%23M-01", visitor);

		// 1.4 초안과 승인: 반려, 수정 후 승인(반려한 초안은 다시 결정할 수 있다), 승인
		String ticket = DevFixture.DRAFT_ISS_001_TICKET;
		String question = DevFixture.DRAFT_ISS_001_QUESTION;
		postOk("/drafts/{draftId}/decision", "/drafts/" + ticket + "/decision", visitor,
				draftDecision(ticket, visitor, "REJECT", Map.of(), "NOT_NEEDED"));
		JsonNode edited = postOk("/drafts/{draftId}/decision", "/drafts/" + ticket + "/decision", visitor,
				draftDecision(ticket, visitor, "APPROVE", Map.of("title", "공개 경로 테스트가 고친 제목"), null));
		assertThat(edited.get("draft").get("approval").get("edited").asBoolean()).isTrue();
		JsonNode approved = postOk("/drafts/{draftId}/decision", "/drafts/" + question + "/decision", visitor,
				draftDecision(question, visitor, "APPROVE", Map.of(), null));
		assertThat(approved.get("draft").get("approval").get("edited").asBoolean()).isFalse();

		// 1.3 보류함과 글 옮기기(세 가지 대상)
		getOk("/apps/{packageId}/holds", "/apps/" + LIVLY + "/holds?page=0&size=20", visitor);
		getOk("/apps/{packageId}/ungrouped", "/apps/" + LIVLY + "/ungrouped?page=0&size=20", visitor);
		getOk("/apps/{packageId}/not-grouped", "/apps/" + LIVLY + "/not-grouped?page=0&size=20", visitor);
		postOk("/posts/{postId}/move", "/posts/" + DevFixture.MOVABLE_REVIEW + "/move", visitor,
				"{\"target\":\"ISSUE\",\"issueId\":\"" + DevFixture.ISS_002 + "\"}");
		postOk("/posts/{postId}/move", "/posts/R-0301/move", visitor,
				"{\"target\":\"NEW_ISSUE\",\"title\":\"공개 경로 테스트 이슈\"}");
		postOk("/posts/{postId}/move", "/posts/R-0302/move", visitor, "{\"target\":\"OTHER\"}");

		// 1.6 재생: 시작과 SSE(끝까지)
		for (String postId : List.of(DevFixture.Q_023_ATTACHED, DevFixture.Q_024_HOLD)) {
			JsonNode played = postOk("/pending-posts/{postId}/play", "/pending-posts/" + postId + "/play", visitor,
					null);
			streamToEnd(played.get("runId").asString(), visitor);
		}

		// 1.5 준비 카드: 릴리스 노트 등록과 SSE, 조회, 항목 결정, 모두 승인
		JsonNode registered = postOk("/updates/{updateId}/release-note/register",
				"/updates/" + DevFixture.UPD_3_3_0 + "/release-note/register", visitor, null);
		List<SseEvent> prepEvents = streamToEnd(registered.get("runId").asString(), visitor);
		assertThat(prepEvents.getLast().data().get("prepCardId").asString()).isEqualTo(DevFixture.PREP_CARD_3_3_0);
		JsonNode card = getOk("/updates/{updateId}/prep-card", "/updates/" + DevFixture.UPD_3_3_0 + "/prep-card",
				visitor);
		assertThat(card.get("registered").asBoolean()).isTrue();
		postOk("/prep-card-items/{itemId}/decision", "/prep-card-items/" + PREP_ITEM_1 + "/decision", visitor,
				"{\"action\":\"APPROVE\",\"editable\":{\"watchItem\":\"공개 경로 테스트가 고친 문장\"},"
						+ "\"rejectReasonCode\":null,\"rejectReasonText\":null}");
		JsonNode all = postOk("/prep-cards/{cardId}/approve-all",
				"/prep-cards/" + DevFixture.PREP_CARD_3_3_0 + "/approve-all", visitor, null);
		assertThat(all.get("status").asString()).isEqualTo("READY");

		// 요청들이 실제로 방문자 상태를 남겼다(쓰기 경로를 모두 탔다).
		assertThat(count("approval_record", visitor)).isGreaterThanOrEqualTo(5);
		assertThat(count("visitor_post_move", visitor)).isEqualTo(3);
		assertThat(count("visitor_replay", visitor)).isEqualTo(2);
		assertThat(count("visitor_release_note", visitor)).isEqualTo(1);
		assertThat(count("issue", visitor)).isEqualTo(1);

		// 1.1 되돌리기
		ok("POST", "/visitor/reset", post(API + "/visitor/reset").header("X-Visitor-Id", visitor), 204);
		assertThat(count("approval_record", visitor)).isZero();
		assertThat(count("issue", visitor)).isZero();
	}

	/** 운영 코드의 컨트롤러 매핑 중 /api/v1 아래의 것. "METHOD 경로 템플릿". */
	Set<String> publicEndpoints() {
		Set<String> endpoints = new TreeSet<>();
		handlerMapping.getHandlerMethods().forEach((info, method) -> {
			for (String pattern : info.getPatternValues()) {
				if (!pattern.startsWith(API + "/")) {
					continue;
				}
				assertThat(info.getMethodsCondition().getMethods()).as(pattern).isNotEmpty();
				info.getMethodsCondition().getMethods().forEach(m -> endpoints.add(m.name() + " " + pattern));
			}
		});
		return endpoints;
	}

	String hashOf(String from) {
		return jdbc.queryForObject("select count(*) || ':' || coalesce(md5(string_agg(x::text, '|' order by x::text)), '') from "
				+ from + " x", String.class);
	}

	Map<String, String> fixedHashes() {
		Map<String, String> m = new LinkedHashMap<>();
		for (String t : FIXED_TABLES) {
			m.put(t, hashOf(t));
		}
		m.put("issue_fixed", hashOf("(select * from issue where origin <> 'VISITOR')"));
		return m;
	}

	// ---------------------------------------------------------------- tests

	@Test
	void nfr11_everyPublicRequestKindMakesZeroPortCalls() throws Exception {
		callEveryPublicEndpoint(A);

		Set<String> endpoints = publicEndpoints();
		assertThat(endpoints).hasSize(20);
		assertThat(called).as("부르지 않은 엔드포인트가 없다").containsAll(endpoints);
		assertThat(endpoints).as("부른 요청은 모두 운영 엔드포인트다").containsAll(called);

		assertThat(countingLlm.calls.get()).isZero();
		assertThat(countingRag.calls.get()).isZero();
		// 기본 모드의 포트 빈도 쓰이지 않았다.
		if (defaultLlm instanceof ForbiddenLlmAdapter f) {
			assertThat(f.callCount()).isZero();
		}
		if (defaultRag instanceof ForbiddenRagAdapter f) {
			assertThat(f.callCount()).isZero();
		}
	}

	@Test
	void fr37_everyWriteEndpointLeavesFixedDataUnchanged() throws Exception {
		Map<String, String> before = fixedHashes();

		callEveryPublicEndpoint(A);
		callEveryPublicEndpoint(B);

		assertThat(fixedHashes()).isEqualTo(before);
		assertThat(countingLlm.calls.get()).isZero();
		assertThat(countingRag.calls.get()).isZero();
	}
}
