package com.opsassistant.replay;

import static com.opsassistant.devdata.DevFixture.ISS_001;
import static com.opsassistant.devdata.DevFixture.LIVLY;
import static com.opsassistant.devdata.DevFixture.Q_021;
import static com.opsassistant.devdata.DevFixture.Q_022;
import static com.opsassistant.seed.process.ProcessFixture.attach;
import static com.opsassistant.seed.process.ProcessFixture.bug;
import static com.opsassistant.seed.process.ProcessFixture.newIssue;
import static com.opsassistant.seed.process.ProcessFixture.summary;
import static com.opsassistant.seed.process.ProcessFixture.type;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
		"ops.live-play.enabled=true",
		"ops.live-play.visitor-daily-limit=1",
		"ops.live-play.global-daily-limit=2",
		"ops.live-play.timeout-ms=2000",
		"ops.live-play.concurrency=1",
		"ops.replay-gap-max-ms=1"
})
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
class LivePlayApiTests {

	private static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	private static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	private static final String C = "cccccccc-cccc-cccc-cccc-cccccccccccc";
	private static final Instant BEFORE_KST_MIDNIGHT = Instant.parse("2026-12-12T14:59:59Z");
	private static final Instant KST_MIDNIGHT = BEFORE_KST_MIDNIGHT.plusSeconds(1);
	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;
	@MockitoBean
	Clock clock;
	@MockitoBean(name = "liveLlmPort")
	LlmPort llm;
	@MockitoBean(name = "liveRagSearchPort")
	RagSearchPort rag;

	@BeforeEach
	void reset() {
		when(clock.instant()).thenReturn(BEFORE_KST_MIDNIGHT);
		jdbc.execute("truncate live_play_daily_usage");
		testData.reset();
		when(rag.health()).thenReturn(new RagHealth("ok", 100, 10, "scripted", Instant.EPOCH));
		doAnswer(call -> noSymptomReply(call.getArgument(0))).when(llm).call(any());
	}

	@Test
	void liveJudgmentChangesTheVisitorsResultButLeavesFixedRowsAndOtherVisitorsUntouched() throws Exception {
		Map<String, List<String>> before = fixedRows();

		List<Event> events = play(Q_021, A);
		assertLive(events);
		assertPost(events, "NOT_GROUPED");
		assertThat(played(Q_021, A)).isTrue();
		assertThat(played(Q_021, B)).isFalse();

		// Another visitor falling back on the same post must see the fixed ATTACHED judgment.
		when(rag.health()).thenReturn(new RagHealth("unavailable", 0, 0, "scripted", Instant.EPOCH));
		List<Event> fallback = play(Q_021, B);
		assertSaved(fallback);
		assertPost(fallback, "ATTACHED");
		assertThat(postIds("/api/v1/issues/" + ISS_001 + "/posts", A)).doesNotContain(Q_021);
		assertThat(postIds("/api/v1/issues/" + ISS_001 + "/posts", B)).contains(Q_021);
		assertThat(fixedRows()).isEqualTo(before);
	}

	@Test
	void attachedLiveResultUsesTheRagCandidateAndVisitorSummary() throws Exception {
		when(rag.searchPosts(any(), eq(LIVLY), anyInt(), eq(List.of(Q_021))))
				.thenReturn(List.of(new PostHit("Q-001", 0.99)));
		String generatedSummary = "실시간 요약: GLL 구역 진입시 타이틀 화면으로 돌아감";
		doAnswer(invocation -> {
			LlmCall call = invocation.getArgument(0);
			return switch (call.type()) {
				case TYPE_JUDGE -> reply(bug("GLL 구역 입장 뒤 타이틀 복귀"));
				case GROUPING -> reply(attach(ISS_001));
				case SUMMARY -> reply(summary(generatedSummary));
				default -> throw new AssertionError("Unexpected call: " + call.type());
			};
		}).when(llm).call(any());

		List<Event> events = play(Q_021, A);

		assertLive(events);
		assertPost(events, "ATTACHED");
		assertThat(completed(events).path("post").path("issueId").asString()).isEqualTo(ISS_001);
		assertThat(getJson("/api/v1/issues/" + ISS_001, A).path("summary").asString())
				.isEqualTo(generatedSummary);
		assertThat(getJson("/api/v1/issues/" + ISS_001, B).path("summary").asString())
				.isNotEqualTo(generatedSummary);
		verify(rag).searchPosts(any(), eq(LIVLY), anyInt(), eq(List.of(Q_021)));
		verify(llm, times(3)).call(any());
	}

	@Test
	void aNewIssueCandidateGoesToHoldWithNoIssueCreated() throws Exception {
		Map<String, List<String>> before = fixedRows();
		doAnswer(invocation -> {
			LlmCall call = invocation.getArgument(0);
			return switch (call.type()) {
				case TYPE_JUDGE -> reply(bug("상점을 열면 화면이 멈춤"));
				case GROUPING -> reply(newIssue("상점이 멈춤"));
				default -> throw new AssertionError("Unexpected call: " + call.type());
			};
		}).when(llm).call(any());

		List<Event> events = play(Q_022, A);

		assertLive(events);
		assertPost(events, "HOLD");
		assertThat(completed(events).path("post").path("holdReason").asString()).isEqualTo("NEW_ISSUE_CANDIDATE");
		assertThat(completed(events).path("post").path("issueId").isNull()).isTrue();
		assertThat(completed(events).path("affectedIssueIds").size()).isZero();
		String holds = "/api/v1/apps/" + LIVLY + "/holds";
		assertThat(postIds(holds, A)).contains(Q_022);
		assertThat(postIds(holds, B)).doesNotContain(Q_022);
		assertThat(fixedRows()).isEqualTo(before);
	}

	@Test
	void dailyQuotasSurviveVisitorResetAndRenewAtKstMidnight() throws Exception {
		assertLive(play(Q_021, A));
		mvc.perform(post("/api/v1/visitor/reset").header("X-Visitor-Id", A))
				.andExpect(status().isNoContent());
		assertThat(played(Q_021, A)).isFalse();

		assertSaved(play(Q_021, A));
		assertLive(play(Q_022, B));
		assertSaved(play(Q_021, C));
		verify(llm, times(2)).call(any());

		when(clock.instant()).thenReturn(KST_MIDNIGHT);
		assertLive(play(Q_022, A));
	}

	@Test
	void occupiedWorkerFallsBackWithoutCallingClaudeForTheSecondVisitor() throws Exception {
		CountDownLatch entered = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		doAnswer(invocation -> {
			LlmCall call = invocation.getArgument(0);
			if (call.type() == CallType.TYPE_JUDGE) {
				entered.countDown();
				assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
			}
			return noSymptomReply(call);
		}).when(llm).call(any());

		MvcResult first = start(Q_021, A);
		try {
			assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
			assertSaved(play(Q_022, B));
			verify(llm).call(any());
		} finally {
			release.countDown();
		}
		assertLive(finish(first));
	}

	@Test
	void resetDuringLiveGroupingPreventsApplyingTheStreamedResult() throws Exception {
		CountDownLatch groupingEntered = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		doAnswer(invocation -> {
			LlmCall call = invocation.getArgument(0);
			if (call.type() == CallType.TYPE_JUDGE) {
				return reply(bug("GLL 구역 입장 뒤 타이틀 복귀"));
			}
			assertThat(call.type()).isEqualTo(CallType.GROUPING);
			groupingEntered.countDown();
			assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
			return reply(newIssue("GLL 구역 오류"));
		}).when(llm).call(any());

		MvcResult stream = start(Q_021, A);
		try {
			assertThat(groupingEntered.await(5, TimeUnit.SECONDS)).isTrue();
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
			String content = "";
			while (System.nanoTime() < deadline && !content.contains("\"step\":\"CANDIDATES\"")) {
				content = stream.getResponse().getContentAsString(StandardCharsets.UTF_8);
				Thread.sleep(5);
			}
			assertThat(content).contains("\"step\":\"CANDIDATES\"").doesNotContain("run.completed");
			mvc.perform(post("/api/v1/visitor/reset").header("X-Visitor-Id", A))
					.andExpect(status().isNoContent());
		} finally {
			release.countDown();
		}

		JsonNode result = completed(finish(stream));
		assertThat(result.path("applied").asBoolean()).isFalse();
		assertThat(result.path("post").isNull()).isTrue();
		assertThat(played(Q_021, A)).isFalse();
		when(clock.instant()).thenReturn(KST_MIDNIGHT);
		assertLive(play(Q_021, A));
	}

	@Test
	void unhealthyRagUsesSavedReplayWithoutCallingClaude() throws Exception {
		when(rag.health()).thenReturn(new RagHealth("unavailable", 0, 0, "scripted", Instant.EPOCH));

		List<Event> events = play(Q_021, A);

		assertSaved(events);
		assertPost(events, "ATTACHED");
		verifyNoInteractions(llm);
	}

	@Test
	void missingRagTokenInsideAnAdapterInitializationFailureHasASafePublicReason() throws Exception {
		when(rag.health()).thenThrow(new IllegalStateException("private diagnostic",
				new com.opsassistant.seed.port.MissingCredential(com.opsassistant.seed.port.MissingCredential.Kind.RAG)));
		List<Event> events = play(Q_021, A);
		assertSaved(events);
		assertThat(events.getFirst().data().path("label").asString())
				.contains("백엔드에 RAG 인증 토큰 미설정").doesNotContain("private diagnostic");
		verifyNoInteractions(llm);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void claudeFailureOrBudgetExhaustionFallsBackAfterLiveProgress(boolean budgetExhausted) throws Exception {
		doAnswer(invocation -> {
			LlmCall call = invocation.getArgument(0);
			if (call.type() == CallType.TYPE_JUDGE) {
				return reply(bug("GLL 구역 입장 뒤 타이틀 복귀"));
			}
			if (budgetExhausted) {
				throw new BudgetExceededException("test budget exhausted");
			}
			throw new PortCallException("test provider failure", null);
		}).when(llm).call(any());

		List<Event> events = play(Q_021, A);

		assertSaved(events);
		assertPost(events, "ATTACHED");
		assertThat(events.stream().filter(e -> e.name().equals("run.started")).toList().getLast()
				.data().path("label").asString()).contains(budgetExhausted ? "예산 초과" : "묶기 판단 실패")
				.doesNotContain("test provider failure");
		assertThat(events.stream().filter(e -> e.name().equals("run.started"))
				.map(e -> e.data().path("replay").asBoolean())).containsExactly(false, true);
	}

	@Test
	void computationTimeoutFallsBackAndAppliesOnlyTheStoredJudgment() throws Exception {
		doAnswer(invocation -> {
			Thread.sleep(10_000);
			return noSymptomReply(invocation.getArgument(0));
		}).when(llm).call(any());

		List<Event> events = play(Q_021, A);

		assertSaved(events);
		assertPost(events, "ATTACHED");
		assertThat(played(Q_021, A)).isTrue();
	}

	private List<Event> play(String id, String visitor) throws Exception {
		return finish(start(id, visitor));
	}

	private MvcResult start(String id, String visitor) throws Exception {
		var result = mvc.perform(post("/api/v1/pending-posts/{id}/play", id).header("X-Visitor-Id", visitor))
				.andExpect(status().isOk()).andReturn();
		String runId = JSON.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("runId").asString();
		assertThat(runId).isNotBlank();
		return mvc.perform(get("/api/v1/runs/{id}/events", runId).param("visitorId", visitor)
				.accept("text/event-stream")).andExpect(request().asyncStarted()).andReturn();
	}

	private List<Event> finish(MvcResult stream) throws Exception {
		stream.getAsyncResult(8_000);
		String sse = mvc.perform(asyncDispatch(stream)).andExpect(status().isOk()).andReturn()
				.getResponse().getContentAsString(StandardCharsets.UTF_8);
		List<Event> result = new ArrayList<>();
		for (String event : sse.split("\\R\\R")) {
			String name = event.lines().filter(line -> line.startsWith("event:")).findFirst().orElse(null);
			if (name != null) {
				String data = event.lines().filter(line -> line.startsWith("data:")).findFirst().orElseThrow();
				result.add(new Event(name.substring(6).strip(), JSON.readTree(data.substring(5))));
			}
		}
		return result;
	}

	private boolean played(String id, String visitor) throws Exception {
		JsonNode timeline = getJson("/api/v1/apps/" + LIVLY + "/timeline", visitor);
		for (JsonNode post : timeline.path("pendingPosts")) {
			if (post.path("id").asString().equals(id)) {
				return post.path("played").asBoolean();
			}
		}
		throw new AssertionError("Pending post missing: " + id);
	}

	private List<String> postIds(String url, String visitor) throws Exception {
		List<String> ids = new ArrayList<>();
		for (JsonNode post : getJson(url, visitor).path("items")) {
			ids.add(post.path("id").asString());
		}
		return ids;
	}

	private JsonNode getJson(String url, String visitor) throws Exception {
		var result = mvc.perform(get(url).header("X-Visitor-Id", visitor))
				.andExpect(status().isOk()).andReturn();
		return JSON.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
	}

	private Map<String, List<String>> fixedRows() {
		return Map.of("post_judgment", rows("post_judgment"), "post_summary", rows("post_summary"),
				"issue", rows("issue"), "issue_membership", rows("issue_membership"),
				"issue_impact", rows("issue_impact"), "run", rows("run"), "run_step", rows("run_step"),
				"draft", rows("draft"), "post", rows("post"), "post_info_check", rows("post_info_check"));
	}

	private List<String> rows(String table) {
		return jdbc.queryForList("select row_to_json(row_data)::text from " + table + " row_data order by 1",
				String.class);
	}

	private static void assertLive(List<Event> events) {
		assertSteps(events);
		assertThat(events.getFirst().data().path("replay").asBoolean()).isFalse();
		assertThat(events.getFirst().data().path("label").asString()).contains("실시간");
		assertThat(events.stream().filter(e -> e.name().equals("run.started"))).hasSize(1);
	}

	private static void assertSaved(List<Event> events) {
		assertSteps(events);
		Event saved = events.stream().filter(e -> e.name().equals("run.started")).reduce((a, b) -> b).orElseThrow();
		assertThat(saved.data().path("replay").asBoolean()).isTrue();
		assertThat(saved.data().path("label").asString()).contains("저장된 실행 재생");
	}

	private static void assertSteps(List<Event> events) {
		assertThat(events.getFirst().name()).isEqualTo("run.started");
		assertThat(events.stream().filter(e -> e.name().equals("step.completed"))
				.map(e -> e.data().path("step").asString()))
				.containsExactly("TYPE", "CANDIDATES", "GROUPING", "ISSUE_UPDATE", "IMPACT");
		assertThat(events.stream().filter(e -> e.name().equals("step.completed"))
				.map(e -> e.data().path("seq").asInt())).containsExactly(1, 2, 3, 4, 5);
		assertThat(events).noneMatch(event -> event.name().equals("run.failed"));
		assertThat(completed(events).path("applied").asBoolean()).isTrue();
	}

	private static void assertPost(List<Event> events, String result) {
		assertThat(completed(events).path("post").path("result").asString()).isEqualTo(result);
	}

	private static JsonNode completed(List<Event> events) {
		assertThat(events.getLast().name()).isEqualTo("run.completed");
		return events.getLast().data();
	}

	private static LlmReply noSymptomReply(LlmCall call) {
		assertThat(call.type()).isEqualTo(CallType.TYPE_JUDGE);
		return reply(type("OTHER", "NONE", "", "LOW", "일반 문의"));
	}

	private static LlmReply reply(String json) {
		return new LlmReply(JSON.readTree(json), 100, 20, "scripted");
	}

	private record Event(String name, JsonNode data) {
	}
}
