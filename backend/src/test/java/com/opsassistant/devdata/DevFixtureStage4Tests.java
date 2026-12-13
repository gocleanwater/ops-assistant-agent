package com.opsassistant.devdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 작업 4-F: 개발용 고정 데이터에 4단계 화면(재생, 보류함, 준비 카드)을 눌러 볼 행이 들어 있는지 확인한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "ops.replay-gap-max-ms=20")
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
class DevFixtureStage4Tests {

	static final String VISITOR = "cccccccc-cccc-cccc-cccc-cccccccccccc";
	static final JsonMapper JSON = JsonMapper.builder().build();
	static final List<String> PENDING = List.of(DevFixture.Q_021, DevFixture.Q_022, DevFixture.Q_023_ATTACHED,
			DevFixture.Q_024_HOLD);

	@LocalServerPort
	int port;
	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;

	final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(5)).build();

	@BeforeEach
	void reset() {
		testData.reset();
	}

	JsonNode getJson(String url) throws Exception {
		MockHttpServletResponse res = mvc.perform(get(url).header("X-Visitor-Id", VISITOR)).andReturn().getResponse();
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		return JSON.readTree(res.getContentAsString());
	}

	@Test
	void timelineShowsPendingPostsAndPlannedUpdate() throws Exception {
		JsonNode timeline = getJson("/api/v1/apps/" + DevFixture.LIVLY + "/timeline");
		List<String> pendingIds = new ArrayList<>();
		timeline.get("pendingPosts").forEach(p -> pendingIds.add(p.get("id").asString()));
		assertThat(pendingIds).containsAll(PENDING);
		JsonNode planned = null;
		for (JsonNode u : timeline.get("updates")) {
			if (u.get("id").asString().equals(DevFixture.UPD_3_3_0)) {
				planned = u;
			}
		}
		assertThat(planned).isNotNull();
		assertThat(planned.get("status").asString()).isEqualTo("PLANNED");
	}

	@Test
	void holdsListReturnsHoldPostsWithDifferentUrgencies() throws Exception {
		JsonNode holds = getJson("/api/v1/apps/" + DevFixture.LIVLY + "/holds");
		assertThat(holds.get("total").asInt()).isPositive();
		List<String> urgencies = new ArrayList<>();
		holds.get("items").forEach(p -> urgencies.add(p.get("urgency").asString()));
		assertThat(urgencies).contains("HIGH", "NORMAL");
	}

	@Test
	void bothPendingPostsReplayToRunCompleted() throws Exception {
		for (String postId : PENDING) {
			MockHttpServletResponse res = mvc
					.perform(post("/api/v1/pending-posts/" + postId + "/play").header("X-Visitor-Id", VISITOR))
					.andReturn().getResponse();
			assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
			String runId = JSON.readTree(res.getContentAsString()).get("runId").asString();
			assertThat(runId).isNotBlank();

			HttpRequest req = HttpRequest
					.newBuilder(URI.create("http://localhost:" + port + "/api/v1/runs/" + runId + "/events?visitorId="
							+ VISITOR))
					.header("Accept", "text/event-stream").timeout(Duration.ofSeconds(20)).GET().build();
			HttpResponse<String> sse = http.send(req, HttpResponse.BodyHandlers.ofString());
			assertThat(sse.statusCode()).isEqualTo(200);
			List<String> names = sse.body().lines().filter(l -> l.startsWith("event:")).map(l -> l.substring(6).strip())
					.toList();
			assertThat(names).first().isEqualTo("run.started");
			assertThat(names).last().isEqualTo("run.completed");
			assertThat(names.stream().filter("step.completed"::equals)).hasSize(5);
		}
	}

	@Test
	void pendingPostsAreSyntheticWithJudgmentRunAndFiveSteps() {
		for (String postId : PENDING) {
			assertThat(jdbc.queryForObject("select synthetic and seed_role = 'PENDING' from post where id = ?",
					Boolean.class, postId)).isTrue();
			assertThat(jdbc.queryForObject("select count(*) from post_judgment where post_id = ?", Integer.class,
					postId)).isEqualTo(1);
			assertThat(jdbc.queryForObject("select count(*) from run_step where run_id = ?", Integer.class,
					"RUN-post-" + postId)).isEqualTo(5);
		}
		Map<String, Object> attached = jdbc.queryForMap(
				"select result, issue_id, issue_summary_after from post_judgment where post_id = ?",
				DevFixture.Q_023_ATTACHED);
		assertThat(attached.get("result")).isEqualTo("ATTACHED");
		assertThat(attached.get("issue_summary_after")).isNotNull();
		assertThat(jdbc.queryForObject("select count(*) from post_info_check where post_id = ?", Integer.class,
				DevFixture.Q_023_ATTACHED)).isPositive();
		assertThat(jdbc.queryForObject("select result from post_judgment where post_id = ?", String.class,
				DevFixture.Q_024_HOLD)).isEqualTo("HOLD");
	}

	@Test
	void q022EndsAsNewPendingReplayIssueWithTicketDraft() {
		Map<String, Object> created = jdbc.queryForMap("select result, issue_id from post_judgment where post_id = ?",
				DevFixture.Q_022);
		assertThat(created.get("result")).isEqualTo("NEW_ISSUE");
		assertThat(created.get("issue_id")).isEqualTo(DevFixture.ISS_004);
		assertThat(jdbc.queryForObject("select origin from issue where id = ?", String.class, DevFixture.ISS_004))
				.isEqualTo("PENDING_REPLAY");
		assertThat(jdbc.queryForObject("select count(*) from draft where id = ? and kind = 'TICKET' and issue_id = ?",
				Integer.class, "DRF-" + DevFixture.ISS_004 + "-TICKET", DevFixture.ISS_004)).isEqualTo(1);
		assertThat(jdbc.queryForList("select step || ':' || status from run_step where run_id = ? order by seq",
				String.class, "RUN-post-" + DevFixture.Q_022)).containsExactly("TYPE:DONE", "CANDIDATES:DONE",
						"GROUPING:DONE", "ISSUE_UPDATE:DONE", "IMPACT:DONE");
		assertThat(jdbc.queryForObject("select count(*) from post_info_check where post_id = ?", Integer.class,
				DevFixture.Q_021)).isPositive();
	}

	/** SeedVerifier ⑥과 같은 검사. */
	@Test
	void prepCardPassesSeedVerifierChecks() {
		assertThat(jdbc.queryForObject("select count(*) from prep_card where id = ?", Integer.class,
				DevFixture.PREP_CARD_3_3_0)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from prep_card_item where card_id = ?", Integer.class,
				DevFixture.PREP_CARD_3_3_0)).isEqualTo(2);
		assertThat(jdbc.queryForList("select basis_type from prep_card_item where card_id = ? order by seq",
				String.class, DevFixture.PREP_CARD_3_3_0)).containsExactly("PAST_ISSUE", "NONE");
		assertThat(jdbc.queryForObject("select basis_issue_id from prep_card_item where card_id = ? and seq = 1",
				String.class, DevFixture.PREP_CARD_3_3_0)).isEqualTo(DevFixture.ISS_001);
		assertThat(jdbc.queryForObject(
				"select count(*) from run r join run_step s on s.run_id = r.id where r.prep_card_id = ?",
				Integer.class, DevFixture.PREP_CARD_3_3_0)).isEqualTo(4);
		assertThat(jdbc.queryForObject("select count(*) from prep_card_item i where i.narrative::text like '%예측%' "
				+ "or coalesce(i.basis_reason, '') like '%예측%'", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from run_step where summary like '%예측%'", Integer.class))
				.isZero();
		assertThat(jdbc.queryForObject("select count(*) from run where kind = 'PREP_CARD' and prep_card_id = ? "
				+ "and id = ?", Integer.class, DevFixture.PREP_CARD_3_3_0, "RUN-" + DevFixture.PREP_CARD_3_3_0))
				.isEqualTo(1);
	}
}
