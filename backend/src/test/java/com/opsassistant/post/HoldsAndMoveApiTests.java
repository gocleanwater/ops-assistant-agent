package com.opsassistant.post;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 작업 4-4: 보류함(GET /apps/{packageId}/holds)과 글 옮기기(POST /posts/{postId}/move). API 1.3. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
class HoldsAndMoveApiTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	static final String LIVLY = DevFixture.LIVLY;
	static final String ISS_001 = DevFixture.ISS_001;
	static final String ISS_002 = DevFixture.ISS_002;
	static final String ISS_003 = DevFixture.ISS_003;
	static final String ISS_004 = DevFixture.ISS_004;
	static final String MOVABLE = DevFixture.MOVABLE_REVIEW;
	static final String HIGH_HOLD_REVIEW = "R-0301";
	static final JsonMapper JSON = JsonMapper.builder().build();

	static final Set<String> POST_KEYS = Set.of("id", "channel", "market", "lang", "postedOn", "rating",
			"appVersion", "excerpt", "excerptTruncated", "excerptKo", "synthetic", "result", "holdReason",
			"typeLabel", "symptomKo", "stage", "reason", "urgency", "urgencyReason", "issueId", "moved", "summary");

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
	MoveService moveService;

	@BeforeEach
	void reset() {
		testData.reset();
	}

	// ---------------------------------------------------------------- helpers

	JsonNode getJson(String url, String visitor) throws Exception {
		MockHttpServletResponse res = mvc.perform(get(url).header("X-Visitor-Id", visitor)).andReturn().getResponse();
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		return JSON.readTree(res.getContentAsString());
	}

	JsonNode holds(String visitor) throws Exception {
		return getJson("/api/v1/apps/" + LIVLY + "/holds", visitor);
	}

	JsonNode issue(String id, String visitor) throws Exception {
		return getJson("/api/v1/issues/" + id, visitor);
	}

	JsonNode timeline(String visitor) throws Exception {
		return getJson("/api/v1/apps/" + LIVLY + "/timeline", visitor);
	}

	MockHttpServletResponse move(String postId, String visitor, String body) throws Exception {
		return mvc.perform(post("/api/v1/posts/" + postId + "/move")
				.header("X-Visitor-Id", visitor)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
				.andReturn().getResponse();
	}

	JsonNode moveOk(String postId, String visitor, String body) throws Exception {
		MockHttpServletResponse res = move(postId, visitor, body);
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		return JSON.readTree(res.getContentAsString());
	}

	void expectError(String postId, String visitor, String body, int httpStatus, String code) throws Exception {
		MockHttpServletResponse res = move(postId, visitor, body);
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(httpStatus);
		assertThat(JSON.readTree(res.getContentAsString()).get("code").asString()).isEqualTo(code);
	}

	static String toIssue(String issueId) {
		return "{\"target\":\"ISSUE\",\"issueId\":\"" + issueId + "\"}";
	}

	static String newIssue(String title) {
		return JSON.createObjectNode().put("target", "NEW_ISSUE").put("title", title).toString();
	}

	static final String OTHER = "{\"target\":\"OTHER\"}";

	static JsonNode count(JsonNode issue, String market) {
		for (JsonNode c : issue.get("impact").get("counts")) {
			if (c.get("market").asString().equals(market)) {
				return c;
			}
		}
		throw new AssertionError("no count line for " + market);
	}

	static List<String> ids(JsonNode page) {
		List<String> ids = new ArrayList<>();
		page.get("items").forEach(p -> ids.add(p.get("id").asString()));
		return ids;
	}

	int moveRows() {
		return jdbc.queryForObject("select count(*) from visitor_post_move", Integer.class);
	}

	void insertHoldPost(String id, String channel, String market, String lang, String date) {
		boolean review = channel.equals("REVIEW");
		jdbc.update("""
				insert into post (id, channel, package_id, market, lang, posted_on, rating, app_version, body, source_ref,
				  seed_role, seed_order, answerable, synthetic, excerpt_ko)
				values (?, ?, ?, ?, ?, ?::date, ?, ?, ?, ?, 'INITIAL', null, ?, ?, null)""",
				id, channel, LIVLY, market, lang, date, review ? 2 : null, review ? "3.1.0" : null,
				"개발용 지어낸 보류 글 " + id, review ? "dev-" + id : null, !review, !review);
		jdbc.update("""
				insert into post_judgment (post_id, type_label, bug_symptom, urgency, urgency_reason, result, hold_reason)
				values (?, 'BUG', 'UNKNOWN', 'NORMAL', '개발용', 'HOLD', 'SYMPTOM_UNKNOWN')""", id);
		snapshots.invalidateAll();
	}

	// ---------------------------------------------------------------- FR-18

	@Test
	void fr18_holdReviewAndInquiryDenominatorGrowsByReviewOnly() throws Exception {
		JsonNode before = issue(ISS_001, A);
		long holdsBefore = holds(A).get("total").asLong();

		insertHoldPost("R-0901", "REVIEW", "JP", "ja", "2026-11-27");
		insertHoldPost("Q-0901", "INQUIRY", null, "ko", "2026-11-27");

		JsonNode after = issue(ISS_001, A);
		JsonNode page = holds(A);
		assertThat(page.get("total").asLong()).isEqualTo(holdsBefore + 2);
		assertThat(ids(page)).contains("R-0901", "Q-0901");
		page.get("items").forEach(p -> {
			assertThat(p.get("result").asString()).isEqualTo("HOLD");
			assertThat(p.get("holdReason").isNull()).isFalse();
		});

		assertThat(count(after, "JP").get("after").get("total").asInt())
				.isEqualTo(count(before, "JP").get("after").get("total").asInt() + 1);
		assertThat(count(after, "JP").get("after").get("related").asInt())
				.isEqualTo(count(before, "JP").get("after").get("related").asInt());
		assertThat(count(after, "KR").get("after").get("total").asInt())
				.isEqualTo(count(before, "KR").get("after").get("total").asInt());
		assertThat(after.get("channelCounts")).isEqualTo(before.get("channelCounts"));
	}

	@Test
	void fr18_movingHoldReviewIntoIssueRaisesNumeratorLowersHoldCount() throws Exception {
		JsonNode before = issue(ISS_001, A);
		int holdReviewsBefore = timeline(A).get("holdCounts").get("review").asInt();

		JsonNode res = moveOk(HIGH_HOLD_REVIEW, A, toIssue(ISS_001));
		assertThat(res.get("fromIssueId").isNull()).isTrue();
		assertThat(res.get("toIssueId").asString()).isEqualTo(ISS_001);

		JsonNode after = issue(ISS_001, A);
		assertThat(count(after, "JP").get("after").get("related").asInt())
				.isEqualTo(count(before, "JP").get("after").get("related").asInt() + 1);
		assertThat(count(after, "JP").get("after").get("total").asInt())
				.isEqualTo(count(before, "JP").get("after").get("total").asInt());
		assertThat(timeline(A).get("holdCounts").get("review").asInt()).isEqualTo(holdReviewsBefore - 1);
		assertThat(ids(holds(A))).doesNotContain(HIGH_HOLD_REVIEW);
	}

	// ---------------------------------------------------------------- FR-19

	@Test
	void fr19_moveChangesBothIssuesNumeratorsNotDenominator() throws Exception {
		JsonNode a0 = issue(ISS_001, A);
		JsonNode b0 = issue(ISS_002, A);

		moveOk(MOVABLE, A, toIssue(ISS_002));

		JsonNode a1 = issue(ISS_001, A);
		JsonNode b1 = issue(ISS_002, A);
		assertThat(count(a1, "JP").get("after").get("related").asInt())
				.isEqualTo(count(a0, "JP").get("after").get("related").asInt() - 1);
		assertThat(count(b1, "JP").get("after").get("related").asInt())
				.isEqualTo(count(b0, "JP").get("after").get("related").asInt() + 1);
		assertThat(count(a1, "JP").get("after").get("total")).isEqualTo(count(a0, "JP").get("after").get("total"));
		assertThat(count(b1, "JP").get("after").get("total")).isEqualTo(count(b0, "JP").get("after").get("total"));
		assertThat(count(a1, "JP").get("before").get("total")).isEqualTo(count(a0, "JP").get("before").get("total"));
	}

	@Test
	void fr19_moveIsRecorded() throws Exception {
		moveOk(MOVABLE, A, toIssue(ISS_002));

		List<Map<String, Object>> rows = jdbc.queryForList(
				"select visitor_id, post_id, from_issue_id, to_issue_id, to_state, moved_at from visitor_post_move");
		assertThat(rows).hasSize(1);
		Map<String, Object> row = rows.get(0);
		assertThat(row.get("visitor_id")).isEqualTo(A);
		assertThat(row.get("post_id")).isEqualTo(MOVABLE);
		assertThat(row.get("from_issue_id")).isEqualTo(ISS_001);
		assertThat(row.get("to_issue_id")).isEqualTo(ISS_002);
		assertThat(row.get("to_state")).isEqualTo("ISSUE");
		assertThat(row.get("moved_at")).isNotNull();

		moveOk(HIGH_HOLD_REVIEW, A, OTHER);
		Map<String, Object> other = jdbc.queryForMap(
				"select from_issue_id, to_issue_id, to_state from visitor_post_move where post_id = ?",
				HIGH_HOLD_REVIEW);
		assertThat(other.get("from_issue_id")).isNull();
		assertThat(other.get("to_issue_id")).isNull();
		assertThat(other.get("to_state")).isEqualTo("OTHER");
	}

	@Test
	void fr19_otherVisitorUnaffected() throws Exception {
		JsonNode bIssue1 = issue(ISS_001, B);
		JsonNode bIssue2 = issue(ISS_002, B);
		JsonNode bHolds = holds(B);
		JsonNode bTimeline = timeline(B);

		moveOk(MOVABLE, A, toIssue(ISS_002));
		moveOk(HIGH_HOLD_REVIEW, A, newIssue("새 이슈"));
		moveOk("R-0302", A, OTHER);

		assertThat(issue(ISS_001, B)).isEqualTo(bIssue1);
		assertThat(issue(ISS_002, B)).isEqualTo(bIssue2);
		assertThat(holds(B)).isEqualTo(bHolds);
		assertThat(timeline(B)).isEqualTo(bTimeline);
	}

	@Test
	void fr19_staleFlagsSetAndLlmNeverCalled() throws Exception {
		int llmBefore = ((ForbiddenLlmAdapter) llm).callCount();
		int ragBefore = ((ForbiddenRagAdapter) rag).callCount();
		JsonNode a0 = issue(ISS_001, A);
		assertThat(a0.get("summaryStale").asBoolean()).isFalse();

		moveOk(MOVABLE, A, toIssue(ISS_002));

		for (String id : List.of(ISS_001, ISS_002)) {
			JsonNode i = issue(id, A);
			assertThat(i.get("summaryStale").asBoolean()).as(id).isTrue();
			assertThat(i.get("manualStale").asBoolean()).as(id).isTrue();
			assertThat(i.get("impact").get("stale").asBoolean()).as(id).isTrue();
		}
		assertThat(issue(ISS_001, A).get("summary")).isEqualTo(a0.get("summary"));
		assertThat(issue(ISS_001, B).get("summaryStale").asBoolean()).isFalse();
		assertThat(((ForbiddenLlmAdapter) llm).callCount()).isEqualTo(llmBefore);
		assertThat(((ForbiddenRagAdapter) rag).callCount()).isEqualTo(ragBefore);
	}

	// ---------------------------------------------------------------- FR-42 글 요약

	@Test
	void fr42_postsCarryStoredSummaryOrNull() throws Exception {
		JsonNode page = holds(A);
		assertThat(ids(page)).containsExactly("R-0301", "Q-004", "R-0302");
		// 요약이 저장된 글: 세 언어 값이 있는 객체.
		JsonNode summary = page.get("items").get(0).get("summary");
		assertThat(Set.copyOf(summary.propertyNames())).isEqualTo(Set.of("ko", "ja", "en"));
		assertThat(summary.get("ko").asString()).isEqualTo("개발용 요약: 글 R-0301의 글쓴이가 겪은 문제를 적었다.");
		assertThat(summary.get("ja").asString()).contains("R-0301").startsWith("開発用の要約");
		assertThat(summary.get("en").asString()).contains("R-0301").startsWith("Dev summary");
		assertThat(page.get("items").get(1).get("summary").isObject()).isTrue();
		// 요약이 없는 글(DevFixture.POST_WITHOUT_SUMMARY): 키는 있고 값은 null.
		JsonNode without = page.get("items").get(2);
		assertThat(without.get("id").asString()).isEqualTo(DevFixture.POST_WITHOUT_SUMMARY);
		assertThat(without.has("summary")).isTrue();
		assertThat(without.get("summary").isNull()).isTrue();
	}

	// ---------------------------------------------------------------- FR-48

	@Test
	void fr48_holdsSortedByUrgency() throws Exception {
		JsonNode page = holds(A);
		// R-0301 HIGH 11-24, Q-004 NORMAL 11-25, R-0302 NORMAL 11-25 (같은 긴급도·날짜는 글 ID 순).
		assertThat(ids(page)).containsExactly("R-0301", "Q-004", "R-0302");
		assertThat(page.get("page").asInt()).isZero();
		assertThat(page.get("size").asInt()).isEqualTo(20);
		assertThat(page.get("total").asInt()).isEqualTo(3);
		assertThat(page.get("items").get(0).get("urgency").asString()).isEqualTo("HIGH");
	}

	@Test
	void fr48_closingHighHoldRaisesOnlyThatVisitorsCount() throws Exception {
		JsonNode a0 = timeline(A).get("ungroupedHighCounts");
		JsonNode b0 = timeline(B).get("ungroupedHighCounts");

		JsonNode res = moveOk(HIGH_HOLD_REVIEW, A, OTHER);
		assertThat(res.get("post").get("result").asString()).isEqualTo("NOT_GROUPED");
		assertThat(res.get("toIssueId").isNull()).isTrue();
		assertThat(res.get("affectedIssueIds").size()).isZero();

		JsonNode a1 = timeline(A).get("ungroupedHighCounts");
		assertThat(a1.get("review").asInt()).isEqualTo(a0.get("review").asInt() + 1);
		assertThat(a1.get("inquiry").asInt()).isEqualTo(a0.get("inquiry").asInt());
		assertThat(timeline(B).get("ungroupedHighCounts")).isEqualTo(b0);
		assertThat(ids(holds(A))).doesNotContain(HIGH_HOLD_REVIEW);
	}

	// ---------------------------------------------------------------- 오류

	@Test
	void moveToSameIssueIs409() throws Exception {
		expectError(MOVABLE, A, toIssue(ISS_001), 409, "INVALID_MOVE");
		assertThat(moveRows()).isZero();
	}

	@Test
	void moveToOtherAppIssueIs409() throws Exception {
		jdbc.update("""
				insert into issue (id, package_id, title, summary, origin, visitor_id, created_at)
				values ('ISS-901', ?, '다른 앱 이슈', null, 'FIXED', null, now())""", DevFixture.POKECOLO);
		snapshots.invalidateAll();

		expectError(MOVABLE, A, toIssue("ISS-901"), 409, "INVALID_MOVE");
		assertThat(moveRows()).isZero();
	}

	@Test
	void otherOnNonHoldIs409() throws Exception {
		expectError(MOVABLE, A, OTHER, 409, "INVALID_MOVE");
		assertThat(moveRows()).isZero();
	}

	@Test
	void moveUngroupedOrUnplayedPendingIs404() throws Exception {
		for (String postId : List.of("R-0401", DevFixture.Q_021, "R-0001", "R-9999")) {
			MockHttpServletResponse res = move(postId, A, toIssue(ISS_002));
			assertThat(res.getStatus()).as(postId).isEqualTo(404);
			JsonNode body = JSON.readTree(res.getContentAsString());
			assertThat(body.get("code").asString()).isEqualTo("NOT_FOUND");
			assertThat(body.has("post")).isFalse();
		}
		// 그 외로 닫은 글(묶이지 않음으로 보임)도 더 옮길 수 없다.
		moveOk(HIGH_HOLD_REVIEW, A, OTHER);
		expectError(HIGH_HOLD_REVIEW, A, toIssue(ISS_001), 404, "NOT_FOUND");
		assertThat(moveRows()).isEqualTo(1);
	}

	@Test
	void newIssueIdCollisionDrawsAgainWithoutOverwriting() throws Exception {
		moveOk("R-0302", B, newIssue("B의 이슈"));
		String taken = jdbc.queryForObject("select id from issue where visitor_id = ?", String.class, B);
		String suffix = taken.substring(MoveService.VISITOR_ISSUE_PREFIX.length());
		java.util.Iterator<String> draws = List.of(suffix, "0000beef").iterator();
		moveService.useIdSuffixes(draws::next);
		try {
			JsonNode res = moveOk(HIGH_HOLD_REVIEW, A, newIssue("A의 이슈"));

			assertThat(res.get("toIssueId").asString()).isEqualTo(MoveService.VISITOR_ISSUE_PREFIX + "0000beef");
			assertThat(jdbc.queryForMap("select title, visitor_id from issue where id = ?", taken))
					.containsEntry("title", "B의 이슈").containsEntry("visitor_id", B);
		} finally {
			moveService.useIdSuffixes(null);
		}
	}

	@Test
	void newIssueTitleLengthValidated() throws Exception {
		expectError(HIGH_HOLD_REVIEW, A, newIssue(""), 400, "INVALID_REQUEST");
		expectError(HIGH_HOLD_REVIEW, A, newIssue("   "), 400, "INVALID_REQUEST");
		expectError(HIGH_HOLD_REVIEW, A, newIssue("가".repeat(61)), 400, "INVALID_REQUEST");
		expectError(HIGH_HOLD_REVIEW, A, "{\"target\":\"NEW_ISSUE\"}", 400, "INVALID_REQUEST");
		expectError(HIGH_HOLD_REVIEW, A, "{\"target\":\"ELSEWHERE\"}", 400, "INVALID_REQUEST");
		expectError(HIGH_HOLD_REVIEW, A, "{\"target\":\"ISSUE\"}", 400, "INVALID_REQUEST");
		assertThat(moveRows()).isZero();

		JsonNode res = moveOk(HIGH_HOLD_REVIEW, A, newIssue("가".repeat(60)));
		assertThat(issue(res.get("toIssueId").asString(), A).get("title").asString()).isEqualTo("가".repeat(60));
		JsonNode one = moveOk("R-0302", A, newIssue("가"));
		assertThat(issue(one.get("toIssueId").asString(), A).get("title").asString()).isEqualTo("가");
	}

	@Test
	void emptiedIssueShowsEmptyTrue() throws Exception {
		moveOk("Q-003", A, toIssue(ISS_001));

		JsonNode emptied = issue(ISS_003, A);
		assertThat(emptied.get("empty").asBoolean()).isTrue();
		assertThat(emptied.get("channelCounts").get("inquiry").asInt()).isZero();
		JsonNode list = getJson("/api/v1/apps/" + LIVLY + "/issues", A);
		boolean found = false;
		for (JsonNode item : list.get("items")) {
			if (item.get("id").asString().equals(ISS_003)) {
				assertThat(item.get("empty").asBoolean()).isTrue();
				found = true;
			}
		}
		assertThat(found).isTrue();
		assertThat(issue(ISS_003, B).get("empty").asBoolean()).isFalse();
	}

	@Test
	void moveToInvisibleTargetIs404() throws Exception {
		// 재생하지 않은 재생 대기 이슈, 다른 방문자가 만든 이슈, 없는 이슈.
		expectError(MOVABLE, A, toIssue(ISS_004), 404, "NOT_FOUND");
		String bIssue = moveOk(HIGH_HOLD_REVIEW, B, newIssue("B의 이슈")).get("toIssueId").asString();
		expectError(MOVABLE, A, toIssue(bIssue), 404, "NOT_FOUND");
		expectError(MOVABLE, A, toIssue("ISS-999"), 404, "NOT_FOUND");
		assertThat(jdbc.queryForObject("select count(*) from visitor_post_move where visitor_id = ?", Integer.class, A))
				.isZero();
	}

	@Test
	void moveResponseMatchesApiShape() throws Exception {
		JsonNode res = moveOk(MOVABLE, A, newIssue("새 이슈 제목"));
		assertThat(Set.copyOf(res.propertyNames()))
				.isEqualTo(Set.of("post", "fromIssueId", "toIssueId", "affectedIssueIds"));
		assertThat(Set.copyOf(res.get("post").propertyNames())).isEqualTo(POST_KEYS);

		String newId = res.get("toIssueId").asString();
		assertThat(newId).matches("ISS-V-[0-9a-f]+");
		assertThat(res.get("fromIssueId").asString()).isEqualTo(ISS_001);
		List<String> affected = new ArrayList<>();
		res.get("affectedIssueIds").forEach(n -> affected.add(n.asString()));
		assertThat(affected).containsExactly(ISS_001, newId);

		JsonNode post = res.get("post");
		assertThat(post.get("id").asString()).isEqualTo(MOVABLE);
		assertThat(post.get("result").asString()).isEqualTo("ATTACHED");
		assertThat(post.get("issueId").asString()).isEqualTo(newId);
		assertThat(post.get("moved").asBoolean()).isTrue();
		assertThat(post.get("holdReason").isNull()).isTrue();

		JsonNode created = issue(newId, A);
		assertThat(created.get("origin").asString()).isEqualTo("VISITOR");
		assertThat(created.get("summary").isNull()).isTrue();
		assertThat(created.get("drafts").size()).isZero();
		assertThat(created.get("channelCounts").get("review").asInt()).isEqualTo(1);
	}

	@Test
	void holdsUnknownAppIs404AndBadPageIs400() throws Exception {
		MockHttpServletResponse res = mvc.perform(get("/api/v1/apps/no.such.app/holds").header("X-Visitor-Id", A))
				.andReturn().getResponse();
		assertThat(res.getStatus()).isEqualTo(404);
		res = mvc.perform(get("/api/v1/apps/" + LIVLY + "/holds?page=-1").header("X-Visitor-Id", A))
				.andReturn().getResponse();
		assertThat(res.getStatus()).isEqualTo(400);
		JsonNode paged = getJson("/api/v1/apps/" + LIVLY + "/holds?page=1&size=2", A);
		assertThat(ids(paged)).containsExactly("R-0302");
		assertThat(paged.get("size").asInt()).isEqualTo(2);
		assertThat(paged.get("total").asInt()).isEqualTo(3);
	}
}
