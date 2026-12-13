package com.opsassistant.replay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.devdata.DevFixture;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import com.opsassistant.visitor.ResetService;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 작업 4-3: 재생 API(POST /pending-posts/{postId}/play)와 과정 스트림(GET /runs/{runId}/events, SSE). API 1.6, 기능명세서 4.5.
 * 스트림은 실제 포트로 띄운 서버에 HTTP로 붙어 읽는다. 간격 상한은 40ms로 줄여 빨리 돈다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "ops.replay-gap-max-ms=40")
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
@ExtendWith(OutputCaptureExtension.class)
class ReplayApiTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	static final String LIVLY = DevFixture.LIVLY;
	static final String Q_021 = DevFixture.Q_021;
	static final String Q_022 = DevFixture.Q_022;
	static final String RUN_Q_021 = "RUN-post-" + Q_021;
	static final String RUN_Q_022 = "RUN-post-" + Q_022;
	static final String FAILED_SUMMARY = "이 단계를 처리하지 못했습니다. 글은 보류함으로 보냈습니다.";
	static final JsonMapper JSON = JsonMapper.builder().build();
	static final Set<String> POST_KEYS = Set.of("id", "channel", "market", "lang", "postedOn", "rating",
			"appVersion", "excerpt", "excerptTruncated", "excerptKo", "synthetic", "result", "holdReason",
			"typeLabel", "symptomKo", "stage", "reason", "urgency", "urgencyReason", "issueId", "moved", "summary");
	static final List<String> POST_STEPS = List.of("TYPE", "CANDIDATES", "GROUPING", "ISSUE_UPDATE", "IMPACT");

	@LocalServerPort
	int port;
	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	FixedSnapshotProvider snapshots;
	@Autowired
	LlmPort llm;
	@Autowired
	RagSearchPort rag;
	@Autowired
	ResetService resetService;
	@Autowired
	TransactionTemplate tx;

	final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(5)).build();

	@BeforeEach
	void reset() {
		testData.reset();
		insertPostRun(Q_021, 0, "TYPE:DONE:버그 증상 있음: 화면 멈춤 · 긴급 보통",
				"CANDIDATES:DONE:후보 이슈 1개 (비슷한 글에서: '타이틀 복귀 오류')",
				"GROUPING:DONE:기존 이슈에 붙임", "ISSUE_UPDATE:DONE:요약 갱신", "IMPACT:DONE:증가");
		insertPostRun(Q_022, 0, "TYPE:DONE:버그 증상 있음: 상점 멈춤 · 긴급 보통", "CANDIDATES:DONE:후보 이슈 0개",
				"GROUPING:DONE:새 이슈", "ISSUE_UPDATE:DONE:새 이슈 만듦", "IMPACT:DONE:판단 보류");
	}

	// ---------------------------------------------------------------- helpers

	/** steps: "STEP:STATUS:summary". 모든 단계의 gap_ms는 gapMs. */
	void insertPostRun(String postId, int gapMs, String... steps) {
		String runId = "RUN-post-" + postId;
		// 개발용 고정 데이터에 같은 ID의 실행이 있으면 지우고, 이 테스트가 값을 아는 실행을 넣는다.
		jdbc.update("delete from run_step where run_id = ?", runId);
		jdbc.update("delete from run where id = ?", runId);
		jdbc.update("""
				insert into run (id, kind, post_id, prep_card_id, model, executed_at, input_tokens, output_tokens)
				values (?, 'POST', ?, null, 'claude-opus-5-5', now(), 10, 20)""", runId, postId);
		for (int i = 0; i < steps.length; i++) {
			String[] parts = steps[i].split(":", 3);
			jdbc.update("insert into run_step (run_id, seq, step, status, summary, gap_ms) values (?, ?, ?, ?, ?, ?)",
					runId, i + 1, parts[0], parts[1], parts[2], gapMs);
		}
	}

	record SseEvent(String name, JsonNode data) {
	}

	record SseResult(int status, String contentType, String body, List<SseEvent> events) {

		List<String> names() {
			return events.stream().map(SseEvent::name).toList();
		}

		SseEvent last() {
			return events.getLast();
		}

		List<SseEvent> named(String name) {
			return events.stream().filter(e -> e.name().equals(name)).toList();
		}
	}

	HttpRequest eventsRequest(String runId, String visitor) {
		String query = visitor == null ? "" : "?visitorId=" + visitor;
		return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/runs/" + runId + "/events" + query))
				.header("Accept", "text/event-stream")
				.timeout(Duration.ofSeconds(20))
				.GET().build();
	}

	static SseResult parse(HttpResponse<String> res) {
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
		return new SseResult(res.statusCode(), res.headers().firstValue("Content-Type").orElse(""), res.body(), events);
	}

	SseResult stream(String runId, String visitor) throws Exception {
		return parse(http.send(eventsRequest(runId, visitor), HttpResponse.BodyHandlers.ofString()));
	}

	CompletableFuture<SseResult> streamAsync(String runId, String visitor) {
		return http.sendAsync(eventsRequest(runId, visitor), HttpResponse.BodyHandlers.ofString())
				.thenApply(ReplayApiTests::parse);
	}

	/**
	 * 되돌리기가 스트림 도중에 커밋되게 한다: 방문자 잠금을 쥔 트랜잭션에서 되돌린 뒤(아직 커밋 전) 스트림을 열고, 커밋한 다음 끝까지 읽는다.
	 * 스트림의 반영 트랜잭션은 이 잠금이 풀릴 때까지 기다리므로 시간에 기대지 않는다.
	 */
	SseResult streamWithResetMidway(String runId, String visitor) {
		AtomicReference<HttpResponse<Stream<String>>> opened = new AtomicReference<>();
		tx.executeWithoutResult(status -> {
			resetService.reset(visitor);
			try {
				opened.set(http.send(eventsRequest(runId, visitor), HttpResponse.BodyHandlers.ofLines()));
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
		HttpResponse<Stream<String>> res = opened.get();
		String body;
		try (Stream<String> lines = res.body()) {
			body = String.join("\n", lines.toList()) + "\n";
		}
		List<SseEvent> events = new ArrayList<>();
		String name = null;
		StringBuilder data = new StringBuilder();
		for (String line : body.split("\n", -1)) {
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
		return new SseResult(res.statusCode(), res.headers().firstValue("Content-Type").orElse(""), body, events);
	}

	MockHttpServletResponse play(String postId, String visitor) throws Exception {
		return mvc.perform(post("/api/v1/pending-posts/" + postId + "/play").header("X-Visitor-Id", visitor))
				.andReturn().getResponse();
	}

	JsonNode playOk(String postId, String visitor) throws Exception {
		MockHttpServletResponse res = play(postId, visitor);
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		return JSON.readTree(res.getContentAsString());
	}

	/** play로 runId를 받고 스트림을 끝까지 듣는다. */
	SseResult replay(String postId, String visitor) throws Exception {
		JsonNode played = playOk(postId, visitor);
		return stream(played.get("runId").asString(), visitor);
	}

	JsonNode getJson(String url, String visitor) throws Exception {
		MockHttpServletResponse res = mvc.perform(get(url).header("X-Visitor-Id", visitor)).andReturn().getResponse();
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		return JSON.readTree(res.getContentAsString());
	}

	JsonNode issue(String id, String visitor) throws Exception {
		return getJson("/api/v1/issues/" + id, visitor);
	}

	JsonNode pendingPost(String postId, String visitor) throws Exception {
		for (JsonNode p : getJson("/api/v1/apps/" + LIVLY + "/timeline", visitor).get("pendingPosts")) {
			if (p.get("id").asString().equals(postId)) {
				return p;
			}
		}
		throw new AssertionError("no pending post " + postId);
	}

	int replayRows(String visitor) {
		return jdbc.queryForObject("select count(*) from visitor_replay where visitor_id = ?", Integer.class, visitor);
	}

	static Set<String> keys(JsonNode node) {
		Set<String> keys = new HashSet<>();
		node.properties().forEach(e -> keys.add(e.getKey()));
		return keys;
	}

	static void assertNotFoundWithoutStream(SseResult res) {
		assertThat(res.status()).isEqualTo(404);
		assertThat(res.contentType()).startsWith("application/json");
		assertThat(res.body()).doesNotContain("event:");
		assertThat(JSON.readTree(res.body()).get("code").asString()).isEqualTo("NOT_FOUND");
	}

	void insertPendingHoldPost(String id) {
		jdbc.update("""
				insert into post (id, channel, package_id, market, lang, posted_on, rating, app_version, body, source_ref,
				  seed_role, seed_order, answerable, synthetic, excerpt_ko)
				values (?, 'INQUIRY', ?, null, 'ko', '2026-11-21'::date, null, null, '개발용 지어낸 문의', null,
				  'PENDING', null, true, true, null)""", id, LIVLY);
		jdbc.update("insert into post_judgment (post_id, result, hold_reason) values (?, 'HOLD', 'PROCESS_FAILED')", id);
		snapshots.invalidateAll();
	}

	// ---------------------------------------------------------------- FR-20, NFR-11

	@Test
	void fr20_replayTwiceAddsInquiryOnce() throws Exception {
		int before = issue(DevFixture.ISS_001, A).get("channelCounts").get("inquiry").asInt();

		JsonNode first = playOk(Q_021, A);
		assertThat(first.get("runId").asString()).isEqualTo(RUN_Q_021);
		assertThat(first.get("alreadyApplied").asBoolean()).isFalse();
		assertThat(stream(RUN_Q_021, A).last().data().get("applied").asBoolean()).isTrue();
		assertThat(issue(DevFixture.ISS_001, A).get("channelCounts").get("inquiry").asInt()).isEqualTo(before + 1);

		JsonNode second = playOk(Q_021, A);
		assertThat(second.get("alreadyApplied").asBoolean()).isTrue();
		SseResult again = stream(RUN_Q_021, A);
		assertThat(again.named("step.completed")).hasSize(5);
		assertThat(again.last().data().get("applied").asBoolean()).isFalse();
		assertThat(issue(DevFixture.ISS_001, A).get("channelCounts").get("inquiry").asInt()).isEqualTo(before + 1);
		assertThat(replayRows(A)).isEqualTo(1);
		// 다른 방문자에게는 보이지 않는다.
		assertThat(issue(DevFixture.ISS_001, B).get("channelCounts").get("inquiry").asInt()).isEqualTo(before);
	}

	@Test
	void nfr11_sameRunReplaysSameStepsAndResults() throws Exception {
		SseResult a = replay(Q_021, A);
		SseResult b = replay(Q_021, B);
		SseResult a2 = stream(RUN_Q_021, A);
		assertThat(a.named("step.completed")).isEqualTo(b.named("step.completed"));
		assertThat(a2.named("step.completed")).isEqualTo(a.named("step.completed"));
		assertThat(a.named("run.started")).isEqualTo(b.named("run.started"));
		assertThat(a.last().data().get("post")).isEqualTo(b.last().data().get("post"));
		assertThat(a2.last().data().get("post")).isEqualTo(a.last().data().get("post"));
		assertThat(a.last().data().get("affectedIssueIds")).isEqualTo(b.last().data().get("affectedIssueIds"));
		// 저장된 문구를 그대로 보낸다.
		assertThat(a.named("step.completed").get(1).data().get("summary").asString())
				.isEqualTo("후보 이슈 1개 (비슷한 글에서: '타이틀 복귀 오류')");
	}

	// ---------------------------------------------------------------- 대상 검사

	@Test
	void initialPostRunReturns404WithoutStream() throws Exception {
		insertPostRun(DevFixture.MOVABLE_REVIEW, 0, "TYPE:DONE:초기 글 과정");
		assertNotFoundWithoutStream(stream("RUN-post-" + DevFixture.MOVABLE_REVIEW, A));
		assertThat(replayRows(A)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from visitor", Integer.class)).isZero();
	}

	@Test
	void unknownRunReturns404() throws Exception {
		assertNotFoundWithoutStream(stream("RUN-post-NOPE", A));
		assertNotFoundWithoutStream(stream("RUN-prc-001", A));
	}

	@Test
	void playOnInitialOrUnknownPostReturns404() throws Exception {
		for (String postId : List.of(DevFixture.MOVABLE_REVIEW, "Q-999")) {
			MockHttpServletResponse res = play(postId, A);
			assertThat(res.getStatus()).isEqualTo(404);
			JsonNode body = JSON.readTree(res.getContentAsString());
			assertThat(body.get("code").asString()).isEqualTo("NOT_FOUND");
			assertThat(body.has("runId")).isFalse();
		}
		// 과정이 저장되지 않은 재생 대기 글도 재생할 실행이 없으므로 404.
		jdbc.update("delete from run_step where run_id = ?", RUN_Q_022);
		jdbc.update("delete from run where id = ?", RUN_Q_022);
		assertThat(play(Q_022, A).getStatus()).isEqualTo(404);
		assertThat(replayRows(A)).isZero();
	}

	/**
	 * 추가 적재(load-pending) 직후처럼 판정이 없는 재생 대기 글, 또는 판정과 과정은 저장됐지만 백엔드가 아직 예전 스냅샷을 쓰는 글은 재생도
	 * 스트림도 404다. 반영 없이 "재생함"만 남지 않는다. 스냅샷을 새로 읽으면(백엔드 재시작) 재생된다(기능명세서 3.5).
	 */
	@Test
	void pendingPostNotInServedSnapshotIsNotPlayable() throws Exception {
		snapshots.get(LIVLY); // 백엔드가 쓰는 스냅샷을 먼저 읽어 둔다
		jdbc.update("""
				insert into post (id, channel, package_id, market, lang, posted_on, rating, app_version, body, source_ref,
				  seed_role, seed_order, answerable, synthetic, excerpt_ko)
				values ('Q-030', 'INQUIRY', ?, null, 'ko', '2026-11-21'::date, null, null, '개발용 지어낸 문의', null,
				  'PENDING', null, true, true, null)""", LIVLY);
		// 처리 전: 과정도 판정도 없다.
		assertThat(play("Q-030", A).getStatus()).isEqualTo(404);

		// 처리 뒤(과정·판정 저장), 스냅샷은 그대로: 여전히 404, 스트림도 404.
		insertPostRun("Q-030", 0, "TYPE:DONE:버그 증상 있음 · 긴급 보통");
		jdbc.update("insert into post_judgment (post_id, result, hold_reason) values ('Q-030', 'HOLD', 'PROCESS_FAILED')");
		assertThat(play("Q-030", A).getStatus()).isEqualTo(404);
		assertNotFoundWithoutStream(stream("RUN-post-Q-030", A));
		assertThat(replayRows(A)).isZero();

		// 스냅샷을 새로 읽으면 재생된다.
		snapshots.invalidateAll();
		assertThat(playOk("Q-030", A).get("runId").asString()).isEqualTo("RUN-post-Q-030");
		assertThat(stream("RUN-post-Q-030", A).last().data().get("applied").asBoolean()).isTrue();
	}

	@Test
	void sseMissingVisitorIdReturns400() throws Exception {
		for (String visitor : new String[] {null, "not-a-uuid"}) {
			SseResult res = stream(RUN_Q_021, visitor);
			assertThat(res.status()).isEqualTo(400);
			assertThat(res.contentType()).startsWith("application/json");
			assertThat(res.body()).doesNotContain("event:");
			assertThat(JSON.readTree(res.body()).get("code").asString()).isEqualTo("VISITOR_ID_REQUIRED");
		}
		assertThat(jdbc.queryForObject("select count(*) from visitor_replay", Integer.class)).isZero();
	}

	@Test
	void visitorIdQueryParamIsNotAcceptedOutsideSse() throws Exception {
		MockHttpServletResponse res = mvc.perform(post("/api/v1/pending-posts/" + Q_021 + "/play").param("visitorId", A))
				.andReturn().getResponse();
		assertThat(res.getStatus()).isEqualTo(400);
		assertThat(JSON.readTree(res.getContentAsString()).get("code").asString()).isEqualTo("VISITOR_ID_REQUIRED");
	}

	// ---------------------------------------------------------------- 간격

	@Test
	void gapIsCappedByReplayGapMax() throws Exception {
		assertThat(RunStreamer.effectiveGapMs(60_000, 40)).isEqualTo(40);
		assertThat(RunStreamer.effectiveGapMs(15, 40)).isEqualTo(15);
		assertThat(RunStreamer.effectiveGapMs(0, 40)).isZero();

		jdbc.update("update run_step set gap_ms = 60000 where run_id = ?", RUN_Q_021);
		long start = System.nanoTime();
		SseResult res = replay(Q_021, A);
		long elapsedMs = (System.nanoTime() - start) / 1_000_000;
		assertThat(res.named("step.completed")).hasSize(5);
		assertThat(elapsedMs).isGreaterThanOrEqualTo(5 * 40).isLessThan(10_000);
	}

	// ---------------------------------------------------------------- 이벤트

	@Test
	void sseEventsMatchApiShape() throws Exception {
		SseResult res = replay(Q_021, A);
		assertThat(res.status()).isEqualTo(200);
		assertThat(res.contentType()).startsWith("text/event-stream");
		assertThat(res.names()).containsExactly("run.started", "step.completed", "step.completed", "step.completed",
				"step.completed", "step.completed", "run.completed");

		JsonNode started = res.events().getFirst().data();
		assertThat(keys(started)).isEqualTo(Set.of("runId", "kind", "replay", "label", "steps"));
		assertThat(started.get("runId").asString()).isEqualTo(RUN_Q_021);
		assertThat(started.get("kind").asString()).isEqualTo("POST");
		assertThat(started.get("replay").asBoolean()).isTrue();
		assertThat(started.get("label").asString()).isEqualTo("저장된 실행 재생(고정 데이터 기준)");
		List<String> steps = new ArrayList<>();
		started.get("steps").forEach(s -> steps.add(s.asString()));
		assertThat(steps).isEqualTo(POST_STEPS);

		List<SseEvent> stepEvents = res.named("step.completed");
		List<String> labels = List.of("유형 판단", "후보 검색", "묶기 판단", "이슈 갱신", "영향 판단");
		for (int i = 0; i < stepEvents.size(); i++) {
			JsonNode d = stepEvents.get(i).data();
			assertThat(keys(d)).isEqualTo(Set.of("seq", "step", "label", "status", "summary"));
			assertThat(d.get("seq").asInt()).isEqualTo(i + 1);
			assertThat(d.get("step").asString()).isEqualTo(POST_STEPS.get(i));
			assertThat(d.get("label").asString()).isEqualTo(labels.get(i));
			assertThat(d.get("status").asString()).isEqualTo("DONE");
		}
		assertThat(stepEvents.getFirst().data().get("summary").asString()).isEqualTo("버그 증상 있음: 화면 멈춤 · 긴급 보통");

		JsonNode completed = res.last().data();
		assertThat(keys(completed)).isEqualTo(Set.of("runId", "applied", "affectedIssueIds", "post"));
		assertThat(keys(completed.get("post"))).isEqualTo(POST_KEYS);
	}

	@Test
	void runCompletedCarriesAppliedAndAffectedIssues() throws Exception {
		JsonNode attached = replay(Q_021, A).last().data();
		assertThat(attached.get("runId").asString()).isEqualTo(RUN_Q_021);
		assertThat(attached.get("applied").asBoolean()).isTrue();
		assertThat(attached.get("affectedIssueIds").toString()).isEqualTo("[\"ISS-001\"]");
		assertThat(attached.get("post").get("id").asString()).isEqualTo(Q_021);
		assertThat(attached.get("post").get("result").asString()).isEqualTo("ATTACHED");
		assertThat(attached.get("post").get("issueId").asString()).isEqualTo(DevFixture.ISS_001);
		assertThat(attached.get("post").get("excerpt").asString()).isNotEmpty();

		JsonNode created = replay(Q_022, A).last().data();
		assertThat(created.get("applied").asBoolean()).isTrue();
		assertThat(created.get("affectedIssueIds").toString()).isEqualTo("[\"ISS-004\"]");
		assertThat(created.get("post").get("result").asString()).isEqualTo("NEW_ISSUE");
		// 재생한 방문자에게만 PENDING_REPLAY 이슈가 보인다.
		assertThat(issue(DevFixture.ISS_004, A).get("id").asString()).isEqualTo(DevFixture.ISS_004);
		assertThat(mvc.perform(get("/api/v1/issues/" + DevFixture.ISS_004).header("X-Visitor-Id", B))
				.andReturn().getResponse().getStatus()).isEqualTo(404);
	}

	@Test
	void failedStoredStepStillEndsWithRunCompletedHold() throws Exception {
		insertPendingHoldPost("Q-090");
		insertPostRun("Q-090", 0, "TYPE:FAILED:" + FAILED_SUMMARY, "CANDIDATES:SKIPPED:건너뜀",
				"GROUPING:SKIPPED:건너뜀", "ISSUE_UPDATE:SKIPPED:건너뜀", "IMPACT:SKIPPED:건너뜀");

		SseResult res = replay("Q-090", A);
		assertThat(res.names()).doesNotContain("run.failed");
		assertThat(res.names().getLast()).isEqualTo("run.completed");
		JsonNode first = res.named("step.completed").getFirst().data();
		assertThat(first.get("status").asString()).isEqualTo("FAILED");
		assertThat(first.get("summary").asString()).isEqualTo(FAILED_SUMMARY);
		assertThat(res.named("step.completed").get(1).data().get("status").asString()).isEqualTo("SKIPPED");
		JsonNode completed = res.last().data();
		assertThat(completed.get("applied").asBoolean()).isTrue();
		assertThat(completed.get("affectedIssueIds").size()).isZero();
		assertThat(completed.get("post").get("result").asString()).isEqualTo("HOLD");
		assertThat(completed.get("post").get("holdReason").asString()).isEqualTo("PROCESS_FAILED");
	}

	@Test
	void connectionClosedAfterRunCompleted() throws Exception {
		playOk(Q_021, A);
		// 서버가 연결을 닫아야 본문 읽기가 끝난다.
		HttpResponse<String> res = http.sendAsync(eventsRequest(RUN_Q_021, A), HttpResponse.BodyHandlers.ofString())
				.get(15, java.util.concurrent.TimeUnit.SECONDS);
		SseResult parsed = parse(res);
		assertThat(parsed.names().getLast()).isEqualTo("run.completed");
		assertThat(parsed.named("run.completed")).hasSize(1);
		assertThat(res.body().strip()).endsWith("}");
	}

	// ---------------------------------------------------------------- 반영

	@Test
	void disconnectBeforeLastStepDoesNotApply(CapturedOutput output) throws Exception {
		jdbc.update("update run_step set gap_ms = 60000 where run_id = ?", RUN_Q_021);
		playOk(Q_021, A);
		try (Socket socket = new Socket("localhost", port)) {
			OutputStream out = socket.getOutputStream();
			out.write(("GET /api/v1/runs/" + RUN_Q_021 + "/events?visitorId=" + A + " HTTP/1.1\r\n"
					+ "Host: localhost\r\nAccept: text/event-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
			out.flush();
			BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
			String line;
			while ((line = in.readLine()) != null && !line.startsWith("event:step.completed")) {
				// 첫 단계가 올 때까지 읽는다.
			}
			assertThat(line).isNotNull();
		}
		String marker = "runId=" + RUN_Q_021 + " outcome=DISCONNECTED";
		long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
		while (!output.getAll().contains(marker) && System.nanoTime() < deadline) {
			Thread.sleep(10);
		}
		assertThat(output.getAll()).contains(marker);
		assertThat(output.getAll()).doesNotContain(DevFixture.Q_021_BODY);
		assertThat(replayRows(A)).isZero();
		assertThat(pendingPost(Q_021, A).get("played").asBoolean()).isFalse();
	}

	@Test
	void pingCommentSentBeforeRunCompleted() throws Exception {
		SseResult res = replay(Q_021, A);
		int ping = res.body().indexOf(":ping\n");
		assertThat(ping).isPositive();
		assertThat(ping).isGreaterThan(res.body().lastIndexOf("event:step.completed"))
				.isLessThan(res.body().indexOf("event:run.completed"));
	}

	@Test
	void fr37_resetDuringStreamDoesNotApply() throws Exception {
		playOk(Q_021, A);

		SseResult res = streamWithResetMidway(RUN_Q_021, A);

		assertThat(res.names().getLast()).isEqualTo("run.completed");
		assertThat(res.named("step.completed")).hasSize(5);
		JsonNode completed = res.last().data();
		assertThat(completed.get("applied").asBoolean()).isFalse();
		assertThat(completed.get("post").isNull()).isTrue();
		assertThat(completed.get("affectedIssueIds").size()).isZero();
		assertThat(replayRows(A)).isZero();
		assertThat(pendingPost(Q_021, A).get("played").asBoolean()).isFalse();
		assertThat(jdbc.queryForObject("select reset_count from visitor where id = ?", Integer.class, A)).isEqualTo(1);

		// 되돌린 뒤 새로 연 스트림은 반영한다.
		assertThat(stream(RUN_Q_021, A).last().data().get("applied").asBoolean()).isTrue();
		assertThat(pendingPost(Q_021, A).get("played").asBoolean()).isTrue();
	}

	@Test
	void concurrentStreamsApplyOnce() throws Exception {
		playOk(Q_021, A);
		List<CompletableFuture<SseResult>> futures = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			futures.add(streamAsync(RUN_Q_021, A));
		}
		List<Boolean> applied = new ArrayList<>();
		for (CompletableFuture<SseResult> f : futures) {
			SseResult res = f.get(20, java.util.concurrent.TimeUnit.SECONDS);
			assertThat(res.names().getLast()).isEqualTo("run.completed");
			applied.add(res.last().data().get("applied").asBoolean());
		}
		assertThat(applied).containsOnlyOnce(true);
		assertThat(replayRows(A)).isEqualTo(1);
	}

	@Test
	void timelinePlayedTrueAfterReplay() throws Exception {
		assertThat(pendingPost(Q_021, A).get("played").asBoolean()).isFalse();
		replay(Q_021, A);
		assertThat(pendingPost(Q_021, A).get("played").asBoolean()).isTrue();
		assertThat(pendingPost(Q_022, A).get("played").asBoolean()).isFalse();
		assertThat(pendingPost(Q_021, B).get("played").asBoolean()).isFalse();
	}

	@Test
	void replayedIssueSummaryIsSummaryAfter() throws Exception {
		jdbc.update("update post_judgment set issue_summary_after = ? where post_id = ?", "재생 뒤 요약", Q_021);
		snapshots.invalidateAll();
		String fixed = issue(DevFixture.ISS_001, A).get("summary").asString();
		assertThat(fixed).isNotEqualTo("재생 뒤 요약");

		replay(Q_021, A);
		assertThat(issue(DevFixture.ISS_001, A).get("summary").asString()).isEqualTo("재생 뒤 요약");
		assertThat(issue(DevFixture.ISS_001, B).get("summary").asString()).isEqualTo(fixed);
	}

	@Test
	void fr35_approvedTicketShowsCountAtDecisionAndNow() throws Exception {
		String ticket = DevFixture.DRAFT_ISS_001_TICKET;
		JsonNode draft = getJson("/api/v1/drafts/" + ticket, A);
		ObjectNode body = JSON.createObjectNode();
		body.put("action", "APPROVE");
		body.putObject("editable");
		body.put("countsVersion", draft.get("countsVersion").asString());
		body.putNull("rejectReasonCode");
		body.putNull("rejectReasonText");
		MockHttpServletResponse decided = mvc.perform(post("/api/v1/drafts/" + ticket + "/decision")
				.header("X-Visitor-Id", A).contentType(MediaType.APPLICATION_JSON).content(body.toString()))
				.andReturn().getResponse();
		assertThat(decided.getStatus()).as(decided.getContentAsString()).isEqualTo(200);
		int inquiryAtDecision = issue(DevFixture.ISS_001, A).get("channelCounts").get("inquiry").asInt();

		replay(Q_021, A);

		JsonNode approval = getJson("/api/v1/drafts/" + ticket, A).get("approval");
		assertThat(approval.get("channelCountsAtDecision").get("inquiry").asInt()).isEqualTo(inquiryAtDecision);
		assertThat(approval.get("postCountNow").asInt()).isEqualTo(approval.get("postCountAtDecision").asInt() + 1);
		assertThat(issue(DevFixture.ISS_001, A).get("channelCounts").get("inquiry").asInt())
				.isEqualTo(inquiryAtDecision + 1);
	}

	@Test
	void nfr06_replayCreatesNoApprovalRecord() throws Exception {
		replay(Q_021, A);
		replay(Q_022, A);
		assertThat(jdbc.queryForObject("select count(*) from approval_record", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from visitor_release_note", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from visitor_resolution", Integer.class)).isZero();
	}

	@Test
	void publicReplayMakesZeroPortCalls() throws Exception {
		replay(Q_021, A);
		replay(Q_022, A);
		stream(RUN_Q_021, A);
		assertThat(((ForbiddenLlmAdapter) llm).callCount()).isZero();
		assertThat(((ForbiddenRagAdapter) rag).callCount()).isZero();
	}
}
