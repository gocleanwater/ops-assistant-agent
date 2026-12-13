package com.opsassistant.update;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.common.type.IssueStatus;
import com.opsassistant.devdata.DevFixture;
import com.opsassistant.issue.IssueStatusResolver;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import com.opsassistant.common.type.UpdateKind;
import java.time.LocalDate;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
class TimelineApiTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	static final String TIMELINE = "/api/v1/apps/" + DevFixture.LIVLY + "/timeline";
	static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	IssueStatusResolver statusResolver;
	@Autowired
	LlmPort llm;
	@Autowired
	RagSearchPort rag;
	@Autowired
	AppUpdateRepository updateRepository;
	@Autowired
	FixedSnapshotProvider snapshotProvider;

	@BeforeEach
	void reset() {
		testData.reset();
	}

	// ---------- 도우미 ----------

	JsonNode timeline(String visitor) throws Exception {
		return timeline(DevFixture.LIVLY, visitor);
	}

	JsonNode timeline(String packageId, String visitor) throws Exception {
		String body = mvc.perform(get("/api/v1/apps/" + packageId + "/timeline").header("X-Visitor-Id", visitor))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return JSON.readTree(body);
	}

	static JsonNode update(JsonNode timeline, String updateId) {
		for (JsonNode u : timeline.get("updates")) {
			if (u.get("id").asString().equals(updateId)) {
				return u;
			}
		}
		throw new AssertionError("업데이트 없음: " + updateId);
	}

	static JsonNode issueUnder(JsonNode timeline, String updateId, String issueId) {
		for (JsonNode i : update(timeline, updateId).get("issues")) {
			if (i.get("id").asString().equals(issueId)) {
				return i;
			}
		}
		throw new AssertionError("이슈 없음: " + updateId + "/" + issueId);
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

	static JsonNode line(JsonNode issue, String market) {
		for (JsonNode c : issue.get("counts")) {
			if (c.get("market").asString().equals(market)) {
				return c;
			}
		}
		throw new AssertionError("마켓 줄 없음: " + market);
	}

	void ensureVisitor(String id) {
		jdbc.update("insert into visitor values (?, now(), now()) on conflict do nothing", id);
	}

	void replay(String visitor, String postId) {
		ensureVisitor(visitor);
		jdbc.update("insert into visitor_replay values (?, ?, now())", visitor, postId);
	}

	// ---------- 모양 ----------

	@Test
	void timelineMatchesApiShape() throws Exception {
		JsonNode root = timeline(A);
		assertThat(keys(root)).isEqualTo(Set.of("packageId", "holdCounts", "ungroupedHighCounts", "notGroupedCounts",
				"pendingPosts",
				"updates", "unboundIssues"));
		assertThat(root.get("packageId").asString()).isEqualTo(DevFixture.LIVLY);
		assertThat(keys(root.get("holdCounts"))).isEqualTo(Set.of("review", "inquiry"));
		assertThat(keys(root.get("ungroupedHighCounts"))).isEqualTo(Set.of("review", "inquiry"));
		assertThat(keys(root.get("notGroupedCounts"))).isEqualTo(Set.of("review", "inquiry"));

		JsonNode pending = root.get("pendingPosts").get(0);
		assertThat(keys(pending)).isEqualTo(Set.of("id", "channel", "lang", "preview", "played", "synthetic"));

		JsonNode updateNode = update(root, DevFixture.UPD_3_1_0);
		assertThat(keys(updateNode)).isEqualTo(Set.of("id", "kind", "label", "baseDate", "baseDateEstimated", "status",
				"synthetic", "releaseNoteRegistered", "prepCardStatus", "issues"));

		JsonNode issue = issueUnder(root, DevFixture.UPD_3_1_0, DevFixture.ISS_001);
		assertThat(keys(issue)).isEqualTo(Set.of("id", "title", "typeLabel", "urgency", "status", "empty",
				"hasSynthetic", "counts", "channelCounts"));
		assertThat(keys(issue.get("channelCounts"))).isEqualTo(Set.of("review", "inquiry"));
		JsonNode count = issue.get("counts").get(0);
		assertThat(keys(count)).isEqualTo(Set.of("market", "before", "after", "verdict", "outOfRangeReason"));
		assertThat(keys(count.get("before"))).isEqualTo(Set.of("related", "total", "versionUnknown", "from", "to"));
		assertThat(keys(count.get("after"))).isEqualTo(Set.of("related", "total", "versionUnknown", "from", "to"));

		assertThat(issue.get("typeLabel").asString()).isEqualTo("BUG");
		assertThat(issue.get("urgency").asString()).isEqualTo("HIGH");
		assertThat(issue.get("status").asString()).isEqualTo("OPEN");
		assertThat(issue.get("empty").asBoolean()).isFalse();
		assertThat(issue.get("hasSynthetic").asBoolean()).isTrue();
		assertThat(count.get("outOfRangeReason").isNull()).isTrue();
		assertThat(count.get("before").get("from").asString()).isEqualTo("2026-11-03");
		assertThat(count.get("after").get("to").asString()).isEqualTo("2026-11-30");
	}

	// ---------- 업데이트 순서와 상태 ----------

	@Test
	void fr01_updatesOrderedPlannedThenLatestThenUnknown() throws Exception {
		assertThat(ids(timeline(A).get("updates"))).containsExactly(DevFixture.UPD_3_3_0, DevFixture.UPD_3_2_0,
				DevFixture.UPD_3_1_1, DevFixture.UPD_3_1_0, DevFixture.UPD_3_0_0, DevFixture.UPD_2_99_0);
	}

	@Test
	void fr01_multiplePlannedUpdatesLatestFirst() throws Exception {
		updateRepository.saveAndFlush(new AppUpdate("UPD-livly-3.4.0", DevFixture.LIVLY, UpdateKind.VERSION,
				"3.4.0 (예정)", LocalDate.parse("2026-12-24"), false, null, true, true));
		snapshotProvider.invalidateAll();
		assertThat(ids(timeline(A).get("updates")).subList(0, 3)).containsExactly("UPD-livly-3.4.0",
				DevFixture.UPD_3_3_0, DevFixture.UPD_3_2_0);
	}

	@Test
	void fr04_statusByDemoDate() throws Exception {
		JsonNode root = timeline(A);
		assertThat(update(root, DevFixture.UPD_3_3_0).get("status").asString()).isEqualTo("PLANNED");
		assertThat(update(root, DevFixture.UPD_3_2_0).get("status").asString()).isEqualTo("WATCHING");
		assertThat(update(root, DevFixture.UPD_3_1_0).get("status").asString()).isEqualTo("CLOSED");
		JsonNode unknown = update(root, DevFixture.UPD_2_99_0);
		assertThat(unknown.get("status").asString()).isEqualTo("DATE_UNKNOWN");
		assertThat(unknown.get("baseDate").isNull()).isTrue();
		JsonNode planned = update(root, DevFixture.UPD_3_3_0);
		assertThat(planned.get("label").asString()).isEqualTo("3.3.0 (예정)");
		assertThat(planned.get("baseDateEstimated").asBoolean()).isFalse();
		assertThat(planned.get("synthetic").asBoolean()).isTrue();
		assertThat(update(root, DevFixture.UPD_3_1_0).get("baseDateEstimated").asBoolean()).isTrue();
		assertThat(update(root, DevFixture.UPD_3_1_0).get("synthetic").asBoolean()).isFalse();
	}

	// ---------- 이슈 배치 ----------

	@Test
	void timelineIssuesUnderBaseUpdateOnly() throws Exception {
		JsonNode root = timeline(A);
		for (JsonNode u : root.get("updates")) {
			boolean has = ids(u.get("issues")).contains(DevFixture.ISS_001);
			assertThat(has).as(u.get("id").asString()).isEqualTo(u.get("id").asString().equals(DevFixture.UPD_3_1_0));
		}
	}

	@Test
	void timelineCase310CountsJpIncreaseKrLowSample() throws Exception {
		JsonNode issue = issueUnder(timeline(A), DevFixture.UPD_3_1_0, DevFixture.ISS_001);
		assertThat(issue.get("counts")).hasSize(2);
		assertThat(issue.get("counts").get(0).get("market").asString()).isEqualTo("JP");
		assertThat(issue.get("counts").get(1).get("market").asString()).isEqualTo("KR");

		JsonNode jp = line(issue, "JP");
		assertThat(jp.get("before").get("related").asInt()).isZero();
		assertThat(jp.get("before").get("total").asInt()).isEqualTo(23);
		assertThat(jp.get("after").get("related").asInt()).isEqualTo(10);
		assertThat(jp.get("after").get("total").asInt()).isEqualTo(28);
		assertThat(jp.get("after").get("versionUnknown").asInt()).isEqualTo(1);
		assertThat(jp.get("verdict").asString()).isEqualTo("INCREASE");

		JsonNode kr = line(issue, "KR");
		assertThat(kr.get("before").get("total").asInt()).isEqualTo(4);
		assertThat(kr.get("after").get("total").asInt()).isEqualTo(3);
		assertThat(kr.get("verdict").asString()).isEqualTo("LOW_SAMPLE");

		assertThat(issue.get("channelCounts").get("review").asInt()).isEqualTo(10);
		assertThat(issue.get("channelCounts").get("inquiry").asInt()).isEqualTo(2);
	}

	@Test
	void unboundIssuesHaveEmptyCounts() throws Exception {
		JsonNode unbound = timeline(A).get("unboundIssues");
		assertThat(ids(unbound)).containsExactly(DevFixture.ISS_003);
		JsonNode issue = unbound.get(0);
		assertThat(issue.get("counts")).isEmpty();
		assertThat(issue.get("urgency").asString()).isEqualTo("LOW");
		assertThat(issue.get("channelCounts").get("inquiry").asInt()).isEqualTo(1);
		assertThat(keys(issue)).isEqualTo(Set.of("id", "title", "typeLabel", "urgency", "status", "empty",
				"hasSynthetic", "counts", "channelCounts"));
		assertThat(ids(update(timeline(A), DevFixture.UPD_3_1_0).get("issues"))).doesNotContain(DevFixture.ISS_003);
	}

	@Test
	void fr48_issuesSortedByUrgencyThenPostCountThenId() throws Exception {
		// 재생 전: ISS-001(HIGH) → ISS-002(NORMAL).
		assertThat(ids(update(timeline(A), DevFixture.UPD_3_1_0).get("issues")))
				.containsExactly(DevFixture.ISS_001, DevFixture.ISS_002);
		// Q-022 재생 뒤 ISS-004(NORMAL, 글 1건)가 ISS-002(NORMAL, 글 3건) 뒤에 온다.
		replay(A, DevFixture.Q_022);
		assertThat(ids(update(timeline(A), DevFixture.UPD_3_1_0).get("issues")))
				.containsExactly(DevFixture.ISS_001, DevFixture.ISS_002, DevFixture.ISS_004);
	}

	@Test
	void fr48_ungroupedHighCountsOnlyHighNotGrouped() throws Exception {
		JsonNode counts = timeline(A).get("ungroupedHighCounts");
		assertThat(counts.get("review").asInt()).isEqualTo(1);
		assertThat(counts.get("inquiry").asInt()).isEqualTo(1);
	}

	@Test
	void timelineHoldCountsByChannel() throws Exception {
		JsonNode counts = timeline(A).get("holdCounts");
		assertThat(counts.get("review").asInt()).isEqualTo(2);
		assertThat(counts.get("inquiry").asInt()).isEqualTo(1);
	}

	// ---------- 재생 대기 글 ----------

	@Test
	void pendingPostPreviewIs40Chars() throws Exception {
		JsonNode pending = timeline(A).get("pendingPosts");
		assertThat(ids(pending)).containsExactly(DevFixture.Q_021, DevFixture.Q_022,
				DevFixture.Q_023_ATTACHED, DevFixture.Q_024_HOLD);
		String body = DevFixture.Q_021_BODY;
		assertThat(body.codePointCount(0, body.length())).isGreaterThan(40);
		String expected = body.substring(0, body.offsetByCodePoints(0, 40));
		JsonNode q021 = pending.get(0);
		assertThat(q021.get("preview").asString()).isEqualTo(expected);
		assertThat(q021.get("channel").asString()).isEqualTo("INQUIRY");
		assertThat(q021.get("lang").asString()).isEqualTo("ko");
		assertThat(q021.get("synthetic").asBoolean()).isTrue();
	}

	/** 추가 적재(load-pending)로 나중에 들어온 재생 대기 글은 글 ID 순이라 기존 대기 글 뒤에 온다(기능명세서 3.5). */
	@Test
	void pendingPostAddedLaterComesAfterExistingOnes() throws Exception {
		jdbc.update("insert into post (id, channel, package_id, market, lang, posted_on, body, seed_role, answerable, "
				+ "synthetic) values ('Q-030', 'INQUIRY', ?, null, 'ja', '2026-12-03', '後から足した問い合わせです', "
				+ "'PENDING', true, true)", DevFixture.LIVLY);
		jdbc.update("insert into post_judgment (post_id, result, hold_reason) values ('Q-030', 'HOLD', 'PROCESS_FAILED')");
		snapshotProvider.invalidateAll();

		JsonNode pending = timeline(A).get("pendingPosts");

		assertThat(ids(pending)).containsExactly(DevFixture.Q_021, DevFixture.Q_022,
				DevFixture.Q_023_ATTACHED, DevFixture.Q_024_HOLD, "Q-030");
		assertThat(pending.get(4).get("played").asBoolean()).isFalse();
		assertThat(pending.get(4).get("lang").asString()).isEqualTo("ja");
	}

	/**
	 * 추가 적재 직후(판정 없음)이거나, 판정은 저장됐지만 백엔드가 예전 스냅샷을 쓰는 동안의 재생 대기 글은 목록에 없다. 스냅샷을 새로 읽으면
	 * (백엔드 재시작) 보인다(기능명세서 3.5). 재생해도 404이거나 반영되지 않는 글을 수집함에 내지 않기 위해서다.
	 */
	@Test
	void pendingPostWithoutJudgmentInServedSnapshotIsHidden() throws Exception {
		List<String> existing = ids(timeline(A).get("pendingPosts"));
		jdbc.update("insert into post (id, channel, package_id, market, lang, posted_on, body, seed_role, answerable, "
				+ "synthetic) values ('Q-030', 'INQUIRY', ?, null, 'ko', '2026-12-03', '나중에 더한 문의', "
				+ "'PENDING', true, true)", DevFixture.LIVLY);
		snapshotProvider.invalidateAll();
		assertThat(ids(timeline(A).get("pendingPosts"))).isEqualTo(existing); // 처리 전

		jdbc.update("insert into post_judgment (post_id, result, hold_reason) values ('Q-030', 'HOLD', 'PROCESS_FAILED')");
		assertThat(ids(timeline(A).get("pendingPosts"))).isEqualTo(existing); // 처리 뒤, 스냅샷은 예전 것

		snapshotProvider.invalidateAll();
		assertThat(ids(timeline(A).get("pendingPosts"))).endsWith("Q-030");
	}

	@Test
	void pendingPostsPlayedFalseByDefault_trueAfterReplayRow() throws Exception {
		JsonNode before = timeline(A).get("pendingPosts");
		assertThat(before.get(0).get("played").asBoolean()).isFalse();
		assertThat(before.get(1).get("played").asBoolean()).isFalse();
		replay(A, DevFixture.Q_021);
		JsonNode after = timeline(A).get("pendingPosts");
		assertThat(after.get(0).get("played").asBoolean()).isTrue();
		assertThat(after.get(1).get("played").asBoolean()).isFalse();
	}

	@Test
	void pendingReplayIssueHiddenUntilReplayed() throws Exception {
		String issuesUrl = "/api/v1/apps/" + DevFixture.LIVLY + "/issues";
		assertThat(ids(update(timeline(A), DevFixture.UPD_3_1_0).get("issues"))).doesNotContain(DevFixture.ISS_004);
		JsonNode list = JSON.readTree(mvc.perform(get(issuesUrl).header("X-Visitor-Id", A))
				.andReturn().getResponse().getContentAsString());
		assertThat(ids(list.get("items"))).doesNotContain(DevFixture.ISS_004);

		replay(A, DevFixture.Q_022);

		assertThat(ids(update(timeline(A), DevFixture.UPD_3_1_0).get("issues"))).contains(DevFixture.ISS_004);
		list = JSON.readTree(mvc.perform(get(issuesUrl).header("X-Visitor-Id", A))
				.andReturn().getResponse().getContentAsString());
		assertThat(ids(list.get("items"))).contains(DevFixture.ISS_004);
		// 다른 방문자에게는 여전히 안 보인다.
		assertThat(ids(update(timeline(B), DevFixture.UPD_3_1_0).get("issues"))).doesNotContain(DevFixture.ISS_004);
	}

	@Test
	void replayedInquiryRaisesInquiryCountNotBeforeAfter() throws Exception {
		JsonNode before = issueUnder(timeline(A), DevFixture.UPD_3_1_0, DevFixture.ISS_001);
		replay(A, DevFixture.Q_021);
		JsonNode after = issueUnder(timeline(A), DevFixture.UPD_3_1_0, DevFixture.ISS_001);
		assertThat(after.get("channelCounts").get("inquiry").asInt())
				.isEqualTo(before.get("channelCounts").get("inquiry").asInt() + 1);
		assertThat(after.get("channelCounts").get("review").asInt()).isEqualTo(10);
		assertThat(after.get("counts")).isEqualTo(before.get("counts"));
	}

	// ---------- 릴리스 노트, 준비 카드 ----------

	@Test
	void releaseNoteRegisteredNullForNonPlanned() throws Exception {
		JsonNode root = timeline(A);
		assertThat(update(root, DevFixture.UPD_3_1_0).get("releaseNoteRegistered").isNull()).isTrue();
		assertThat(update(root, DevFixture.UPD_2_99_0).get("releaseNoteRegistered").isNull()).isTrue();
		assertThat(update(root, DevFixture.UPD_3_3_0).get("releaseNoteRegistered").isBoolean()).isTrue();
		assertThat(update(root, DevFixture.UPD_3_3_0).get("releaseNoteRegistered").asBoolean()).isFalse();

		ensureVisitor(A);
		jdbc.update("insert into visitor_release_note values (?, ?, ?, now())", A, DevFixture.UPD_3_3_0,
				DevFixture.RELEASE_NOTE_3_3_0);
		root = timeline(A);
		assertThat(update(root, DevFixture.UPD_3_3_0).get("releaseNoteRegistered").asBoolean()).isTrue();
		assertThat(update(timeline(B), DevFixture.UPD_3_3_0).get("releaseNoteRegistered").asBoolean()).isFalse();
	}

	@Test
	void prepCardStatusIsNullForNow() throws Exception {
		for (JsonNode u : timeline(A).get("updates")) {
			assertThat(u.get("prepCardStatus").isNull()).as(u.get("id").asString()).isTrue();
		}
	}

	// ---------- 방문자별 상태 ----------

	@Test
	void fr37_visitorBDoesNotSeeVisitorAState() throws Exception {
		replay(A, DevFixture.Q_021);
		replay(A, DevFixture.Q_022);
		ensureVisitor(B);
		jdbc.update("""
				insert into visitor_post_move (visitor_id, post_id, from_issue_id, to_issue_id, to_state, moved_at)
				values (?, ?, ?, ?, 'ISSUE', now())""", A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001,
				DevFixture.ISS_002);

		JsonNode forB = timeline(B);
		assertThat(forB.get("pendingPosts").get(0).get("played").asBoolean()).isFalse();
		assertThat(ids(update(forB, DevFixture.UPD_3_1_0).get("issues"))).doesNotContain(DevFixture.ISS_004);
		JsonNode iss1 = issueUnder(forB, DevFixture.UPD_3_1_0, DevFixture.ISS_001);
		assertThat(iss1.get("channelCounts").get("inquiry").asInt()).isEqualTo(2);
		assertThat(line(iss1, "JP").get("after").get("related").asInt()).isEqualTo(10);
	}

	@Test
	void movedPostChangesCountsForThatVisitorOnly() throws Exception {
		ensureVisitor(A);
		jdbc.update("""
				insert into visitor_post_move (visitor_id, post_id, from_issue_id, to_issue_id, to_state, moved_at)
				values (?, ?, ?, ?, 'ISSUE', now())""", A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001,
				DevFixture.ISS_002);

		JsonNode forA = timeline(A);
		assertThat(line(issueUnder(forA, DevFixture.UPD_3_1_0, DevFixture.ISS_001), "JP").get("after").get("related")
				.asInt()).isEqualTo(9);
		assertThat(line(issueUnder(forA, DevFixture.UPD_3_1_0, DevFixture.ISS_002), "JP").get("after").get("related")
				.asInt()).isEqualTo(4);

		JsonNode forB = timeline(B);
		assertThat(line(issueUnder(forB, DevFixture.UPD_3_1_0, DevFixture.ISS_001), "JP").get("after").get("related")
				.asInt()).isEqualTo(10);
		assertThat(line(issueUnder(forB, DevFixture.UPD_3_1_0, DevFixture.ISS_002), "JP").get("after").get("related")
				.asInt()).isEqualTo(3);
	}

	// ---------- 이슈 상태 ----------

	@Test
	void issueStatusTicketApprovedAfterApprovalRecord() throws Exception {
		assertThat(statusResolver.resolve(DevFixture.ISS_001, A)).isEqualTo(IssueStatus.OPEN);
		ensureVisitor(A);
		jdbc.update("""
				insert into approval_record (visitor_id, target_type, draft_id, action, edited, body_snapshot,
				  basis_snapshot, counts_snapshot, counts_version, decided_at, superseded)
				values (?, 'DRAFT', ?, 'APPROVE', false, '{}'::jsonb, '{}'::jsonb, '[]'::jsonb, 'v1', now(), false)""",
				A, DevFixture.DRAFT_ISS_001_TICKET);

		assertThat(statusResolver.resolve(DevFixture.ISS_001, A)).isEqualTo(IssueStatus.TICKET_APPROVED);
		assertThat(statusResolver.resolve(DevFixture.ISS_001, B)).isEqualTo(IssueStatus.OPEN);
		assertThat(statusResolver.resolve(DevFixture.ISS_002, A)).isEqualTo(IssueStatus.OPEN);
		assertThat(statusResolver.resolveAll(List.of(DevFixture.ISS_001, DevFixture.ISS_002), A)).isEqualTo(
				Map.of(DevFixture.ISS_001, IssueStatus.TICKET_APPROVED, DevFixture.ISS_002, IssueStatus.OPEN));
		assertThat(issueUnder(timeline(A), DevFixture.UPD_3_1_0, DevFixture.ISS_001).get("status").asString())
				.isEqualTo("TICKET_APPROVED");
		assertThat(issueUnder(timeline(B), DevFixture.UPD_3_1_0, DevFixture.ISS_001).get("status").asString())
				.isEqualTo("OPEN");

		// 대체된(superseded) 승인 기록, 질문 초안 승인, 반려는 TICKET_APPROVED가 아니다.
		jdbc.update("update approval_record set superseded = true");
		assertThat(statusResolver.resolve(DevFixture.ISS_001, A)).isEqualTo(IssueStatus.OPEN);
		jdbc.update("""
				insert into approval_record (visitor_id, target_type, draft_id, action, edited, body_snapshot,
				  basis_snapshot, counts_snapshot, counts_version, decided_at, superseded)
				values (?, 'DRAFT', ?, 'APPROVE', false, '{}'::jsonb, '{}'::jsonb, '[]'::jsonb, 'v1', now(), false)""",
				A, DevFixture.DRAFT_ISS_001_QUESTION);
		assertThat(statusResolver.resolve(DevFixture.ISS_001, A)).isEqualTo(IssueStatus.OPEN);
	}

	// ---------- 오류, 빈 앱 ----------

	@Test
	void unknownAppReturns404() throws Exception {
		mvc.perform(get("/api/v1/apps/no.such.app/timeline").header("X-Visitor-Id", A))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		mvc.perform(get("/api/v1/apps/no.such.app/issues").header("X-Visitor-Id", A))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void unprocessedAppTimelineIsEmptyButOk() throws Exception {
		JsonNode root = timeline(DevFixture.POKECOLO, A);
		assertThat(root.get("packageId").asString()).isEqualTo(DevFixture.POKECOLO);
		assertThat(root.get("updates")).isEmpty();
		assertThat(root.get("unboundIssues")).isEmpty();
		assertThat(root.get("pendingPosts")).isEmpty();
		assertThat(root.get("holdCounts").get("review").asInt()).isZero();
		assertThat(root.get("holdCounts").get("inquiry").asInt()).isZero();
		assertThat(root.get("ungroupedHighCounts").get("review").asInt()).isZero();
		assertThat(root.get("ungroupedHighCounts").get("inquiry").asInt()).isZero();
	}

	@Test
	void requestsWithoutVisitorIdReturn400() throws Exception {
		mvc.perform(get(TIMELINE)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VISITOR_ID_REQUIRED"));
		mvc.perform(get("/api/v1/apps/" + DevFixture.LIVLY + "/issues")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VISITOR_ID_REQUIRED"));
	}

	@Test
	void appIssuesMatchesApiShape() throws Exception {
		String body = mvc.perform(get("/api/v1/apps/" + DevFixture.LIVLY + "/issues").header("X-Visitor-Id", A))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		JsonNode root = JSON.readTree(body);
		assertThat(keys(root)).isEqualTo(Set.of("items"));
		assertThat(ids(root.get("items"))).containsExactly(DevFixture.ISS_001, DevFixture.ISS_002, DevFixture.ISS_003);
		JsonNode first = root.get("items").get(0);
		assertThat(keys(first)).isEqualTo(Set.of("id", "title", "origin", "empty"));
		assertThat(first.get("title").asString()).isEqualTo("타이틀 복귀 오류");
		assertThat(first.get("origin").asString()).isEqualTo("FIXED");
		assertThat(first.get("empty").asBoolean()).isFalse();
	}

	// ---------- 본문 보호, 포트, 방문자 행 ----------

	@Test
	void timelineNeverContainsFullBodyOrSourceRef() throws Exception {
		String body = mvc.perform(get(TIMELINE).header("X-Visitor-Id", A)).andReturn().getResponse()
				.getContentAsString();
		String q021 = DevFixture.Q_021_BODY;
		String tail = q021.substring(q021.offsetByCodePoints(0, 40));
		assertThat(tail).isNotBlank();
		assertThat(body).doesNotContain("dev-").doesNotContain(tail).doesNotContain(q021);
		replay(A, DevFixture.Q_021);
		String afterReplay = mvc.perform(get(TIMELINE).header("X-Visitor-Id", A)).andReturn().getResponse()
				.getContentAsString();
		assertThat(afterReplay).doesNotContain("dev-").doesNotContain(tail);
		String issues = mvc.perform(get("/api/v1/apps/" + DevFixture.LIVLY + "/issues").header("X-Visitor-Id", A))
				.andReturn().getResponse().getContentAsString();
		assertThat(issues).doesNotContain("dev-").doesNotContain(tail);
	}

	@Test
	void publicApisMakeZeroPortCalls() throws Exception {
		mvc.perform(get("/api/v1/meta").header("X-Visitor-Id", A)).andExpect(status().isOk());
		mvc.perform(get(TIMELINE).header("X-Visitor-Id", A)).andExpect(status().isOk());
		mvc.perform(get("/api/v1/apps/" + DevFixture.LIVLY + "/issues").header("X-Visitor-Id", A))
				.andExpect(status().isOk());
		assertThat(((ForbiddenLlmAdapter) llm).callCount()).isZero();
		assertThat(((ForbiddenRagAdapter) rag).callCount()).isZero();
	}

	@Test
	void getRequestsDoNotCreateVisitorRows() throws Exception {
		mvc.perform(get("/api/v1/meta").header("X-Visitor-Id", A)).andExpect(status().isOk());
		mvc.perform(get(TIMELINE).header("X-Visitor-Id", A)).andExpect(status().isOk());
		mvc.perform(get("/api/v1/apps/" + DevFixture.LIVLY + "/issues").header("X-Visitor-Id", A))
				.andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select count(*) from visitor", Integer.class)).isZero();
	}
}
