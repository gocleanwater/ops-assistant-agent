package com.opsassistant.issue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.devdata.DevFixture;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 작업 3-5: 이슈 상세, 묶인 글, 기준 스냅샷, 조항 조회 (API 1.3). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
class IssueQueryApiTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	static final String VISITOR_ISSUE = "ISS-V-test01";
	static final JsonMapper JSON = JsonMapper.builder().build();

	static final Set<String> POST_KEYS = Set.of("id", "channel", "market", "lang", "postedOn", "rating", "appVersion",
			"excerpt", "excerptTruncated", "excerptKo", "synthetic", "result", "holdReason", "typeLabel", "symptomKo",
			"stage", "reason", "urgency", "urgencyReason", "issueId", "moved", "summary");
	static final Set<String> ISSUE_KEYS = Set.of("id", "packageId", "title", "typeLabel", "urgency", "origin",
			"status", "empty", "hasSynthetic", "summary", "summaryStale", "impact", "channelCounts", "affectedVersions",
			"missingInfo", "actions", "manualStale", "drafts", "preparedBy", "resolution", "countsVersion");

	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	LlmPort llm;
	@Autowired
	RagSearchPort rag;
	@Autowired
	FixedSnapshotProvider snapshots;

	@BeforeEach
	void reset() {
		testData.reset();
	}

	// ---------- 도우미 ----------

	JsonNode getJson(String url, String visitor) throws Exception {
		String body = mvc.perform(get(url).header("X-Visitor-Id", visitor))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return JSON.readTree(body);
	}

	String getRaw(String url, String visitor) throws Exception {
		return mvc.perform(get(url).header("X-Visitor-Id", visitor))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
	}

	JsonNode issue(String issueId, String visitor) throws Exception {
		return getJson("/api/v1/issues/" + issueId, visitor);
	}

	JsonNode posts(String issueId, String query, String visitor) throws Exception {
		return getJson("/api/v1/issues/" + issueId + "/posts" + (query.isEmpty() ? "" : "?" + query), visitor);
	}

	JsonNode snapshot(String issueId, String visitor) throws Exception {
		return getJson("/api/v1/issues/" + issueId + "/snapshot?at=basis", visitor);
	}

	static List<String> ids(JsonNode array) {
		List<String> result = new ArrayList<>();
		for (JsonNode n : array) {
			result.add(n.get("id").asString());
		}
		return result;
	}

	static Set<String> keys(JsonNode node) {
		return Set.copyOf(node.propertyNames());
	}

	static JsonNode byId(JsonNode array, String id) {
		for (JsonNode n : array) {
			if (n.get("id").asString().equals(id)) {
				return n;
			}
		}
		throw new AssertionError("없음: " + id);
	}

	void ensureVisitor(String id) {
		jdbc.update("insert into visitor values (?, now(), now()) on conflict do nothing", id);
	}

	void replay(String visitor, String postId) {
		ensureVisitor(visitor);
		jdbc.update("insert into visitor_replay values (?, ?, now())", visitor, postId);
	}

	void move(String visitor, String postId, String from, String to, String movedAt) {
		ensureVisitor(visitor);
		jdbc.update("""
				insert into visitor_post_move (visitor_id, post_id, from_issue_id, to_issue_id, to_state, moved_at)
				values (?, ?, ?, ?, 'ISSUE', ?::timestamptz)""", visitor, postId, from, to, movedAt);
	}

	void createVisitorIssue(String visitor) {
		ensureVisitor(visitor);
		jdbc.update("""
				insert into issue (id, package_id, title, summary, origin, visitor_id, created_at)
				values (?, ?, '방문자가 만든 이슈', null, 'VISITOR', ?, now())""", VISITOR_ISSUE, DevFixture.LIVLY, visitor);
	}

	static String repeat(String s, int n) {
		return s.repeat(n);
	}

	// ---------- 이슈 상세 ----------

	@Test
	void issueDetailMatchesApiShape() throws Exception {
		JsonNode root = issue(DevFixture.ISS_001, A);
		assertThat(keys(root)).isEqualTo(ISSUE_KEYS);
		assertThat(root.get("id").asString()).isEqualTo(DevFixture.ISS_001);
		assertThat(root.get("packageId").asString()).isEqualTo(DevFixture.LIVLY);
		assertThat(root.get("title").asString()).isEqualTo("타이틀 복귀 오류");
		assertThat(root.get("typeLabel").asString()).isEqualTo("BUG");
		assertThat(root.get("urgency").asString()).isEqualTo("HIGH");
		assertThat(root.get("origin").asString()).isEqualTo("FIXED");
		assertThat(root.get("status").asString()).isEqualTo("OPEN");
		assertThat(root.get("empty").asBoolean()).isFalse();
		assertThat(root.get("hasSynthetic").asBoolean()).isTrue();
		assertThat(root.get("summary").asString()).isEqualTo("개발용 요약: 특정 구역에 들어가면 타이틀로 돌아간다.");
		assertThat(root.get("summaryStale").asBoolean()).isFalse();
		assertThat(root.get("manualStale").asBoolean()).isFalse();
		assertThat(root.get("preparedBy").isNull()).isTrue();
		assertThat(root.get("resolution").isNull()).isTrue();
		assertThat(root.get("countsVersion").asString()).matches("[0-9a-f]{64}");

		JsonNode impact = root.get("impact");
		assertThat(keys(impact)).isEqualTo(Set.of("baseUpdate", "counts", "overlaps", "relatedChangeItem", "reason",
				"evidenceInsufficient", "stale"));
		assertThat(keys(impact.get("baseUpdate"))).isEqualTo(Set.of("id", "label", "baseDate", "baseDateEstimated"));
		assertThat(impact.get("baseUpdate").get("id").asString()).isEqualTo(DevFixture.UPD_3_1_0);
		assertThat(impact.get("baseUpdate").get("baseDate").asString()).isEqualTo("2026-11-17");
		assertThat(impact.get("baseUpdate").get("baseDateEstimated").asBoolean()).isTrue();
		assertThat(impact.get("counts")).hasSize(2);
		assertThat(impact.get("counts").get(0).get("market").asString()).isEqualTo("JP");
		assertThat(keys(impact.get("counts").get(0))).isEqualTo(Set.of("market", "before", "after", "verdict",
				"outOfRangeReason"));
		assertThat(impact.get("counts").get(0).get("after").get("related").asInt()).isEqualTo(10);
		assertThat(impact.get("overlaps")).isNotEmpty();
		assertThat(keys(impact.get("overlaps").get(0))).isEqualTo(Set.of("id", "label", "baseDate"));
		assertThat(keys(impact.get("relatedChangeItem"))).isEqualTo(Set.of("id", "kind", "title", "synthetic"));
		assertThat(impact.get("relatedChangeItem").get("id").asString()).isEqualTo("CHG-livly-3.1.0-01");
		assertThat(impact.get("relatedChangeItem").get("kind").asString()).isEqualTo("EVENT");
		assertThat(impact.get("relatedChangeItem").get("synthetic").asBoolean()).isTrue();
		assertThat(impact.get("reason").asString()).isNotBlank();
		assertThat(impact.get("evidenceInsufficient").asBoolean()).isFalse();
		assertThat(impact.get("stale").asBoolean()).isFalse();

		assertThat(keys(root.get("channelCounts"))).isEqualTo(Set.of("review", "inquiry"));
		JsonNode versions = root.get("affectedVersions");
		assertThat(keys(versions.get(0))).isEqualTo(Set.of("version", "count"));

		JsonNode missing = root.get("missingInfo");
		assertThat(missing).hasSize(4);
		assertThat(keys(missing.get(0))).isEqualTo(Set.of("infoKey", "label", "required", "missing", "clause"));
		assertThat(missing.get(0).get("infoKey").asString()).isEqualTo("DEVICE");
		assertThat(missing.get(0).get("label").asString()).isEqualTo("기기 정보");
		assertThat(missing.get(0).get("required").asInt()).isEqualTo(12);
		assertThat(missing.get(0).get("missing").asInt()).isEqualTo(11);
		JsonNode clause = missing.get(0).get("clause");
		assertThat(keys(clause)).isEqualTo(Set.of("id", "number", "title", "synthetic"));
		assertThat(clause.get("id").asString()).isEqualTo("bug-report#M-01");
		assertThat(clause.get("number").asString()).isEqualTo("M-01");
		assertThat(clause.get("synthetic").asBoolean()).isTrue();

		JsonNode actions = root.get("actions");
		assertThat(actions).hasSize(2);
		assertThat(keys(actions.get(0))).isEqualTo(Set.of("kind", "text", "clause", "owner", "due", "done"));
		assertThat(actions.get(0).get("kind").asString()).isEqualTo("QUESTION");
		assertThat(actions.get(0).get("owner").isNull()).isTrue();
		assertThat(actions.get(1).get("kind").asString()).isEqualTo("NEXT_STEP");
		assertThat(actions.get(1).get("owner").asString()).isEqualTo("개발팀");
		assertThat(actions.get(1).get("due").isNull()).isTrue();
		assertThat(actions.get(1).get("done").isNull()).isTrue();
		assertThat(actions.get(1).get("clause").get("number").asString()).isEqualTo("M-05");

		JsonNode drafts = root.get("drafts");
		assertThat(drafts).hasSize(2);
		assertThat(keys(drafts.get(0))).isEqualTo(Set.of("id", "kind", "status"));
		assertThat(ids(drafts)).containsExactly(DevFixture.DRAFT_ISS_001_TICKET, DevFixture.DRAFT_ISS_001_QUESTION);
		assertThat(drafts.get(0).get("status").asString()).isEqualTo("PENDING");
	}

	@Test
	void issueDetailRequiresVisitorId() throws Exception {
		for (String url : List.of("/api/v1/issues/ISS-001", "/api/v1/issues/ISS-001/posts",
				"/api/v1/issues/ISS-001/snapshot?at=basis", "/api/v1/manual/clauses/bug-report%23M-01")) {
			mvc.perform(get(URI.create(url))).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VISITOR_ID_REQUIRED"));
		}
	}

	@Test
	void visitorIssueHasNullSummaryAndEmptyActions() throws Exception {
		createVisitorIssue(A);
		move(A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001, VISITOR_ISSUE, "2026-12-05T00:00:00Z");
		JsonNode root = issue(VISITOR_ISSUE, A);
		assertThat(keys(root)).isEqualTo(ISSUE_KEYS);
		assertThat(root.get("origin").asString()).isEqualTo("VISITOR");
		assertThat(root.get("summary").isNull()).isTrue();
		assertThat(root.get("impact").get("relatedChangeItem").isNull()).isTrue();
		assertThat(root.get("impact").get("reason").isNull()).isTrue();
		assertThat(root.get("actions")).isEmpty();
		assertThat(root.get("drafts")).isEmpty();
		assertThat(root.get("summaryStale").asBoolean()).isFalse();
		assertThat(root.get("channelCounts").get("review").asInt()).isEqualTo(1);
		assertThat(root.get("urgency").asString()).isEqualTo("NORMAL");
	}

	@Test
	void fr30_visitorIssueHasNoDrafts() throws Exception {
		createVisitorIssue(A);
		assertThat(issue(VISITOR_ISSUE, A).get("drafts")).isEmpty();
		assertThat(issue(VISITOR_ISSUE, A).get("empty").asBoolean()).isTrue();
		assertThat(issue(DevFixture.ISS_001, A).get("drafts")).hasSize(2);
	}

	@Test
	void staleFlagsTrueAfterMoveAndFalseAfterMoveBack() throws Exception {
		move(A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001, DevFixture.ISS_002, "2026-12-05T00:00:00Z");
		for (String id : List.of(DevFixture.ISS_001, DevFixture.ISS_002)) {
			JsonNode root = issue(id, A);
			assertThat(root.get("summaryStale").asBoolean()).as(id).isTrue();
			assertThat(root.get("manualStale").asBoolean()).as(id).isTrue();
			assertThat(root.get("impact").get("stale").asBoolean()).as(id).isTrue();
		}
		// 다른 방문자는 그대로다.
		assertThat(issue(DevFixture.ISS_001, B).get("summaryStale").asBoolean()).isFalse();

		move(A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_002, DevFixture.ISS_001, "2026-12-05T01:00:00Z");
		for (String id : List.of(DevFixture.ISS_001, DevFixture.ISS_002)) {
			JsonNode root = issue(id, A);
			assertThat(root.get("summaryStale").asBoolean()).as(id).isFalse();
			assertThat(root.get("manualStale").asBoolean()).as(id).isFalse();
			assertThat(root.get("impact").get("stale").asBoolean()).as(id).isFalse();
		}
	}

	@Test
	void countsVersionChangesAfterMove() throws Exception {
		String before = issue(DevFixture.ISS_001, A).get("countsVersion").asString();
		assertThat(issue(DevFixture.ISS_001, B).get("countsVersion").asString()).isEqualTo(before);
		move(A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001, DevFixture.ISS_002, "2026-12-05T00:00:00Z");
		assertThat(issue(DevFixture.ISS_001, A).get("countsVersion").asString()).isNotEqualTo(before);
		assertThat(issue(DevFixture.ISS_001, B).get("countsVersion").asString()).isEqualTo(before);
	}

	@Test
	void replayedPendingPostReplacesSummary() throws Exception {
		replay(A, DevFixture.Q_021);
		assertThat(issue(DevFixture.ISS_001, A).get("summary").asString()).isEqualTo("개발용 갱신 요약");
		assertThat(issue(DevFixture.ISS_001, A).get("summaryStale").asBoolean()).isFalse();
		assertThat(issue(DevFixture.ISS_001, B).get("summary").asString())
				.isEqualTo("개발용 요약: 특정 구역에 들어가면 타이틀로 돌아간다.");
	}

	// ---------- 묶인 글 ----------

	@Test
	void fr21_postListCountEqualsChannelCounts() throws Exception {
		replay(A, DevFixture.Q_021);
		JsonNode root = issue(DevFixture.ISS_001, A);
		int review = root.get("channelCounts").get("review").asInt();
		int inquiry = root.get("channelCounts").get("inquiry").asInt();
		JsonNode list = posts(DevFixture.ISS_001, "", A);
		assertThat(keys(list)).isEqualTo(Set.of("items", "page", "size", "total"));
		assertThat(list.get("total").asInt()).isEqualTo(review + inquiry).isEqualTo(13);
		int r = 0;
		int q = 0;
		for (JsonNode p : list.get("items")) {
			if (p.get("channel").asString().equals("REVIEW")) {
				r++;
			} else {
				q++;
			}
			assertThat(p.get("issueId").asString()).isEqualTo(DevFixture.ISS_001);
		}
		assertThat(r).isEqualTo(review);
		assertThat(q).isEqualTo(inquiry);
	}

	@Test
	void issuePostsSortedByDateDescThenId() throws Exception {
		JsonNode list = posts(DevFixture.ISS_001, "", A);
		assertThat(ids(list.get("items"))).containsExactly("R-0109", "R-0110", "R-0107", "R-0108", "Q-002", "R-0105",
				"R-0106", "Q-001", "R-0103", "R-0104", "R-0101", "R-0102");
		JsonNode page = posts(DevFixture.ISS_001, "page=1&size=5", A);
		assertThat(page.get("page").asInt()).isEqualTo(1);
		assertThat(page.get("size").asInt()).isEqualTo(5);
		assertThat(page.get("total").asInt()).isEqualTo(12);
		assertThat(ids(page.get("items"))).containsExactly("R-0105", "R-0106", "Q-001", "R-0103", "R-0104");
		assertThat(posts(DevFixture.ISS_001, "size=50", A).get("size").asInt()).isEqualTo(20);
	}

	@Test
	void issuePostMatchesPostShape() throws Exception {
		JsonNode list = posts(DevFixture.ISS_001, "", A);
		JsonNode review = byId(list.get("items"), "R-0101");
		assertThat(keys(review)).isEqualTo(POST_KEYS);
		assertThat(review.get("channel").asString()).isEqualTo("REVIEW");
		assertThat(review.get("market").asString()).isEqualTo("JP");
		assertThat(review.get("lang").asString()).isEqualTo("ja");
		assertThat(review.get("postedOn").asString()).isEqualTo("2026-11-18");
		assertThat(review.get("rating").asInt()).isEqualTo(2);
		assertThat(review.get("appVersion").asString()).isEqualTo("3.1.0");
		assertThat(review.get("excerptKo").isNull()).isTrue();
		assertThat(review.get("synthetic").asBoolean()).isFalse();
		assertThat(review.get("result").asString()).isEqualTo("NEW_ISSUE");
		assertThat(review.get("holdReason").isNull()).isTrue();
		assertThat(review.get("typeLabel").asString()).isEqualTo("BUG");
		assertThat(review.get("symptomKo").asString()).isEqualTo("개발용 증상");
		assertThat(review.get("stage").asString()).isEqualTo("개발용 발생 단계");
		assertThat(review.get("reason").asString()).isEqualTo("개발용 소속 이유");
		assertThat(review.get("urgency").asString()).isEqualTo("HIGH");
		assertThat(review.get("urgencyReason").asString()).isEqualTo("개발용 긴급도 이유");
		assertThat(review.get("issueId").asString()).isEqualTo(DevFixture.ISS_001);
		assertThat(review.get("moved").asBoolean()).isFalse();

		JsonNode inquiry = byId(list.get("items"), "Q-002");
		assertThat(keys(inquiry)).isEqualTo(POST_KEYS);
		assertThat(inquiry.get("market").isNull()).isTrue();
		assertThat(inquiry.get("rating").isNull()).isTrue();
		assertThat(inquiry.get("appVersion").isNull()).isTrue();
		assertThat(inquiry.get("synthetic").asBoolean()).isTrue();
		assertThat(inquiry.get("result").asString()).isEqualTo("ATTACHED");

		// 옮긴 글은 moved: true, 시드 처리 때의 reason을 그대로 둔다.
		move(A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001, DevFixture.ISS_002, "2026-12-05T00:00:00Z");
		JsonNode moved = byId(posts(DevFixture.ISS_002, "", A).get("items"), DevFixture.MOVABLE_REVIEW);
		assertThat(moved.get("moved").asBoolean()).isTrue();
		assertThat(moved.get("issueId").asString()).isEqualTo(DevFixture.ISS_002);
		assertThat(moved.get("result").asString()).isEqualTo("ATTACHED");
		assertThat(moved.get("reason").asString()).isEqualTo("개발용 소속 이유");
	}

	@Test
	void fr28_missingInfoNumberOpensThosePosts() throws Exception {
		JsonNode root = issue(DevFixture.ISS_001, A);
		for (JsonNode line : root.get("missingInfo")) {
			String key = line.get("infoKey").asString();
			JsonNode list = posts(DevFixture.ISS_001, "missingInfoKey=" + key, A);
			assertThat(list.get("total").asInt()).as(key).isEqualTo(line.get("missing").asInt());
		}
		JsonNode appVersion = posts(DevFixture.ISS_001, "missingInfoKey=APP_VERSION", A);
		assertThat(ids(appVersion.get("items"))).containsExactly("R-0110", "Q-002", "Q-001");
		JsonNode device = posts(DevFixture.ISS_001, "missingInfoKey=DEVICE", A);
		assertThat(ids(device.get("items"))).hasSize(11).doesNotContain("R-0101");

		// 옮긴 뒤에도 현재 소속 기준으로 같다.
		move(A, "R-0110", DevFixture.ISS_001, DevFixture.ISS_002, "2026-12-05T00:00:00Z");
		JsonNode after = issue(DevFixture.ISS_001, A);
		for (JsonNode line : after.get("missingInfo")) {
			String key = line.get("infoKey").asString();
			assertThat(posts(DevFixture.ISS_001, "missingInfoKey=" + key, A).get("total").asInt()).as(key)
					.isEqualTo(line.get("missing").asInt());
		}
		assertThat(ids(posts(DevFixture.ISS_001, "missingInfoKey=APP_VERSION", A).get("items")))
				.containsExactly("Q-002", "Q-001");
	}

	@Test
	void nfr04_excerptAtMost200AndNoSourceRef() throws Exception {
		String shortBody = repeat("あ", 150);
		String exact = repeat("い", 200);
		String emoji = repeat("う", 199) + "😀" + "えええ";
		jdbc.update("update post set body = ? where id = ?", shortBody, "R-0101");
		jdbc.update("update post set body = ? where id = ?", exact, "R-0102");
		jdbc.update("update post set body = ? where id = ?", emoji, "R-0103");

		String raw = getRaw("/api/v1/issues/ISS-001/posts", A);
		assertThat(raw).doesNotContain("dev-").doesNotContain("sourceRef").doesNotContain("えええ");
		JsonNode items = JSON.readTree(raw).get("items");
		for (JsonNode p : items) {
			String excerpt = p.get("excerpt").asString();
			assertThat(excerpt.codePointCount(0, excerpt.length())).isLessThanOrEqualTo(200);
		}
		assertThat(byId(items, "R-0101").get("excerpt").asString()).isEqualTo(shortBody);
		assertThat(byId(items, "R-0101").get("excerptTruncated").asBoolean()).isFalse();
		assertThat(byId(items, "R-0102").get("excerpt").asString()).isEqualTo(exact);
		assertThat(byId(items, "R-0102").get("excerptTruncated").asBoolean()).isFalse();
		String cut = byId(items, "R-0103").get("excerpt").asString();
		assertThat(cut).isEqualTo(repeat("う", 199) + "😀");
		assertThat(Character.isHighSurrogate(cut.charAt(cut.length() - 1))).isFalse();
		assertThat(byId(items, "R-0103").get("excerptTruncated").asBoolean()).isTrue();

		for (String url : List.of("/api/v1/issues/ISS-001", "/api/v1/issues/ISS-001/snapshot?at=basis",
				"/api/v1/issues/ISS-001/posts?at=basis", "/api/v1/drafts/" + DevFixture.DRAFT_ISS_001_TICKET,
				"/api/v1/drafts/" + DevFixture.DRAFT_ISS_001_QUESTION)) {
			assertThat(getRaw(url, A)).as(url).doesNotContain("dev-").doesNotContain("sourceRef")
					.doesNotContain("えええ");
		}
	}

	@Test
	void nfr04_unprocessedReviewBodyNeverReturned() throws Exception {
		List<String> unprocessed = jdbc.queryForList("""
				select p.body from post p left join post_judgment j on j.post_id = p.id
				where p.channel = 'REVIEW' and j.post_id is null""", String.class);
		assertThat(unprocessed).isNotEmpty();
		replay(A, DevFixture.Q_021);
		replay(A, DevFixture.Q_022);
		List<String> urls = new ArrayList<>();
		for (String issueId : List.of(DevFixture.ISS_001, DevFixture.ISS_002, DevFixture.ISS_003, DevFixture.ISS_004)) {
			urls.add("/api/v1/issues/" + issueId);
			urls.add("/api/v1/issues/" + issueId + "/posts");
			urls.add("/api/v1/issues/" + issueId + "/posts?at=basis");
			urls.add("/api/v1/issues/" + issueId + "/snapshot?at=basis");
		}
		urls.add("/api/v1/drafts/" + DevFixture.DRAFT_ISS_001_TICKET);
		urls.add("/api/v1/drafts/" + DevFixture.DRAFT_ISS_001_QUESTION);
		for (String url : urls) {
			String raw = getRaw(url, A);
			for (String body : unprocessed) {
				assertThat(raw).as(url).doesNotContain(body);
			}
		}
	}

	// ---------- 기준 스냅샷 ----------

	@Test
	void snapshotHasEmptyDraftsNullCountsVersionAndNoStale() throws Exception {
		move(A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001, DevFixture.ISS_002, "2026-12-05T00:00:00Z");
		replay(A, DevFixture.Q_021);
		JsonNode root = snapshot(DevFixture.ISS_001, A);
		assertThat(keys(root)).isEqualTo(ISSUE_KEYS);
		assertThat(root.get("drafts")).isEmpty();
		assertThat(root.get("countsVersion").isNull()).isTrue();
		assertThat(root.get("summaryStale").asBoolean()).isFalse();
		assertThat(root.get("manualStale").asBoolean()).isFalse();
		assertThat(root.get("impact").get("stale").asBoolean()).isFalse();
		// 고정 데이터의 초기 소속으로 센 값.
		assertThat(root.get("channelCounts").get("review").asInt()).isEqualTo(10);
		assertThat(root.get("channelCounts").get("inquiry").asInt()).isEqualTo(2);
		assertThat(root.get("impact").get("counts").get(0).get("after").get("related").asInt()).isEqualTo(10);
		assertThat(root.get("urgency").asString()).isEqualTo("HIGH");
		assertThat(root.get("summary").asString()).isEqualTo("개발용 요약: 특정 구역에 들어가면 타이틀로 돌아간다.");
		assertThat(root.get("actions")).hasSize(2);
		assertThat(root.get("missingInfo").get(0).get("required").asInt()).isEqualTo(12);
	}

	@Test
	void snapshotStatusIsVisitorCurrent() throws Exception {
		ensureVisitor(A);
		jdbc.update("""
				insert into approval_record (visitor_id, target_type, draft_id, action, edited, body_snapshot,
				  basis_snapshot, counts_snapshot, counts_version, decided_at, superseded)
				values (?, 'DRAFT', ?, 'APPROVE', false, '{}'::jsonb, '{}'::jsonb, '{}'::jsonb, 'v1', now(), false)""",
				A, DevFixture.DRAFT_ISS_001_TICKET);
		assertThat(snapshot(DevFixture.ISS_001, A).get("status").asString()).isEqualTo("TICKET_APPROVED");
		assertThat(snapshot(DevFixture.ISS_001, B).get("status").asString()).isEqualTo("OPEN");
	}

	@Test
	void basisPostsShowFixedResultAndMovedFalse() throws Exception {
		move(A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001, DevFixture.ISS_002, "2026-12-05T00:00:00Z");
		replay(A, DevFixture.Q_021);

		JsonNode basis = posts(DevFixture.ISS_001, "at=basis", A);
		assertThat(basis.get("total").asInt()).isEqualTo(12);
		assertThat(ids(basis.get("items"))).contains(DevFixture.MOVABLE_REVIEW).doesNotContain(DevFixture.Q_021);
		JsonNode moved = byId(basis.get("items"), DevFixture.MOVABLE_REVIEW);
		assertThat(moved.get("issueId").asString()).isEqualTo(DevFixture.ISS_001);
		assertThat(moved.get("result").asString()).isEqualTo("ATTACHED");
		assertThat(moved.get("moved").asBoolean()).isFalse();
		for (JsonNode p : basis.get("items")) {
			assertThat(p.get("moved").asBoolean()).isFalse();
		}
		assertThat(ids(posts(DevFixture.ISS_002, "at=basis", A).get("items"))).doesNotContain(DevFixture.MOVABLE_REVIEW);

		JsonNode current = posts(DevFixture.ISS_001, "", A);
		assertThat(ids(current.get("items"))).doesNotContain(DevFixture.MOVABLE_REVIEW).contains(DevFixture.Q_021);

		JsonNode basisMissing = posts(DevFixture.ISS_001, "missingInfoKey=APP_VERSION&at=basis", A);
		assertThat(ids(basisMissing.get("items"))).containsExactly("R-0110", "Q-002", "Q-001");
	}

	// ---------- 조항 ----------

	@Test
	void clauseIdWithEncodedHashResolves() throws Exception {
		String body = mvc.perform(get(URI.create("/api/v1/manual/clauses/bug-report%23M-01")).header("X-Visitor-Id", A))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		JsonNode root = JSON.readTree(body);
		assertThat(keys(root)).isEqualTo(Set.of("id", "number", "kind", "title", "body", "synthetic"));
		assertThat(root.get("id").asString()).isEqualTo("bug-report#M-01");
		assertThat(root.get("number").asString()).isEqualTo("M-01");
		assertThat(root.get("kind").asString()).isEqualTo("REQUIRED_INFO");
		assertThat(root.get("title").asString()).isEqualTo("기기 정보");
		assertThat(root.get("body").asString()).isNotBlank();
		assertThat(root.get("synthetic").asBoolean()).isTrue();

		mvc.perform(get(URI.create("/api/v1/manual/clauses/bug-report%23M-99")).header("X-Visitor-Id", A))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
		mvc.perform(get(URI.create("/api/v1/manual/clauses/no-such")).header("X-Visitor-Id", A))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	// ---------- 오류 ----------

	@Test
	void invalidAtOrMissingInfoKeyReturns400() throws Exception {
		for (String url : List.of("/api/v1/issues/ISS-001/posts?at=current", "/api/v1/issues/ISS-001/posts?at=",
				"/api/v1/issues/ISS-001/posts?missingInfoKey=FOO", "/api/v1/issues/ISS-001/posts?missingInfoKey=",
				"/api/v1/issues/ISS-001/posts?missingInfoKey=device", "/api/v1/issues/ISS-001/posts?page=-1",
				"/api/v1/issues/ISS-001/posts?size=abc", "/api/v1/issues/ISS-001/posts?size=0",
				"/api/v1/issues/ISS-001/snapshot", "/api/v1/issues/ISS-001/snapshot?at=current")) {
			mvc.perform(get(URI.create(url)).header("X-Visitor-Id", A))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}
	}

	@Test
	void invisibleIssueReturns404() throws Exception {
		createVisitorIssue(A);
		Set<String> urls = new HashSet<>();
		for (String issueId : List.of(DevFixture.ISS_004, VISITOR_ISSUE, "ISS-999")) {
			urls.add("/api/v1/issues/" + issueId);
			urls.add("/api/v1/issues/" + issueId + "/posts");
			urls.add("/api/v1/issues/" + issueId + "/posts?at=basis");
			urls.add("/api/v1/issues/" + issueId + "/snapshot?at=basis");
		}
		for (String url : urls) {
			mvc.perform(get(URI.create(url)).header("X-Visitor-Id", B))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		}
		// 재생한 방문자에게는 보인다.
		replay(B, DevFixture.Q_022);
		assertThat(issue(DevFixture.ISS_004, B).get("origin").asString()).isEqualTo("PENDING_REPLAY");
		assertThat(issue(VISITOR_ISSUE, A).get("origin").asString()).isEqualTo("VISITOR");
	}

	@Test
	void publicQueryApisMakeZeroPortCalls() throws Exception {
		replay(A, DevFixture.Q_022);
		for (String url : List.of("/api/v1/issues/ISS-001", "/api/v1/issues/ISS-001/posts",
				"/api/v1/issues/ISS-001/posts?missingInfoKey=DEVICE", "/api/v1/issues/ISS-001/posts?at=basis",
				"/api/v1/issues/ISS-001/snapshot?at=basis", "/api/v1/issues/ISS-004",
				"/api/v1/manual/clauses/bug-report%23M-01", "/api/v1/drafts/" + DevFixture.DRAFT_ISS_001_TICKET,
				"/api/v1/drafts/" + DevFixture.DRAFT_ISS_001_QUESTION)) {
			mvc.perform(get(URI.create(url)).header("X-Visitor-Id", A)).andExpect(status().isOk());
		}
		assertThat(((ForbiddenLlmAdapter) llm).callCount()).isZero();
		assertThat(((ForbiddenRagAdapter) rag).callCount()).isZero();
	}
}
