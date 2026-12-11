package com.opsassistant.draft;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.devdata.DevFixture;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.util.ArrayList;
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

/** 작업 3-5: 초안 조회 (API 1.4 GET /drafts/{draftId}). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
class DraftQueryApiTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	static final JsonMapper JSON = JsonMapper.builder().build();

	static final Set<String> POST_KEYS = Set.of("id", "channel", "market", "lang", "postedOn", "rating", "appVersion",
			"excerpt", "excerptTruncated", "excerptKo", "synthetic", "result", "holdReason", "typeLabel", "symptomKo",
			"stage", "reason", "urgency", "urgencyReason", "issueId", "moved");
	static final Set<String> DRAFT_KEYS = Set.of("id", "kind", "issueId", "status", "editable", "locked",
			"narrativeStale", "countsVersion", "approval");

	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	FixedSnapshotProvider snapshots;

	@BeforeEach
	void reset() {
		testData.reset();
	}

	JsonNode getJson(String url, String visitor) throws Exception {
		String body = mvc.perform(get(url).header("X-Visitor-Id", visitor))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return JSON.readTree(body);
	}

	JsonNode draft(String id, String visitor) throws Exception {
		return getJson("/api/v1/drafts/" + id, visitor);
	}

	JsonNode issue(String id, String visitor) throws Exception {
		return getJson("/api/v1/issues/" + id, visitor);
	}

	static Set<String> keys(JsonNode node) {
		return Set.copyOf(node.propertyNames());
	}

	static List<String> ids(JsonNode array) {
		List<String> result = new ArrayList<>();
		for (JsonNode n : array) {
			result.add(n.get("id").asString());
		}
		return result;
	}

	void ensureVisitor(String id) {
		jdbc.update("insert into visitor values (?, now(), now()) on conflict do nothing", id);
	}

	void replay(String visitor, String postId) {
		ensureVisitor(visitor);
		jdbc.update("insert into visitor_replay values (?, ?, now())", visitor, postId);
	}

	void move(String visitor, String postId, String from, String to) {
		ensureVisitor(visitor);
		jdbc.update("""
				insert into visitor_post_move (visitor_id, post_id, from_issue_id, to_issue_id, to_state, moved_at)
				values (?, ?, ?, ?, 'ISSUE', now())""", visitor, postId, from, to);
	}

	void record(String visitor, String draftId, String action, boolean edited, String body, String counts,
			String rejectCode, String rejectText, String decidedAt, boolean superseded) {
		ensureVisitor(visitor);
		jdbc.update("""
				insert into approval_record (visitor_id, target_type, draft_id, action, edited, body_snapshot,
				  basis_snapshot, counts_snapshot, counts_version, reject_reason_code, reject_reason_text, decided_at,
				  superseded)
				values (?, 'DRAFT', ?, ?, ?, ?::jsonb, '{}'::jsonb, ?::jsonb, 'v1', ?, ?, ?::timestamptz, ?)""",
				visitor, draftId, action, edited, body, counts, rejectCode, rejectText, decidedAt, superseded);
	}

	static final String COUNTS_SNAPSHOT = """
			{"counts":[{"market":"JP",
			  "before":{"related":0,"total":23,"versionUnknown":0,"from":"2026-11-03","to":"2026-11-16"},
			  "after":{"related":9,"total":28,"versionUnknown":1,"from":"2026-11-17","to":"2026-11-30"},
			  "verdict":"INCREASE","outOfRangeReason":null}],
			 "channelCounts":{"review":9,"inquiry":1},"postCount":10,
			 "missingInfo":[{"infoKey":"DEVICE","label":"기기 정보","required":10,"missing":9}]}""";

	// ---------- 모양 ----------

	@Test
	void draftMatchesApiShape() throws Exception {
		JsonNode ticket = draft(DevFixture.DRAFT_ISS_001_TICKET, A);
		assertThat(keys(ticket)).isEqualTo(DRAFT_KEYS);
		assertThat(ticket.get("id").asString()).isEqualTo(DevFixture.DRAFT_ISS_001_TICKET);
		assertThat(ticket.get("kind").asString()).isEqualTo("TICKET");
		assertThat(ticket.get("issueId").asString()).isEqualTo(DevFixture.ISS_001);
		assertThat(ticket.get("status").asString()).isEqualTo("PENDING");
		assertThat(ticket.get("narrativeStale").asBoolean()).isFalse();
		assertThat(ticket.get("countsVersion").asString()).matches("[0-9a-f]{64}");
		assertThat(ticket.get("approval").isNull()).isTrue();
		JsonNode editable = ticket.get("editable");
		assertThat(keys(editable)).isEqualTo(Set.of("title", "symptom", "reproHints", "severity", "severityReason"));
		assertThat(editable.get("severity").asString()).isEqualTo("HIGH");
		JsonNode locked = ticket.get("locked");
		assertThat(keys(locked)).isEqualTo(Set.of("affectedVersions", "beforeAfter", "baseUpdate", "baseDateNote",
				"representativePosts", "relatedChangeItem", "clauses"));
		assertThat(keys(locked.get("baseUpdate"))).isEqualTo(Set.of("id", "label", "baseDate", "baseDateEstimated"));
		assertThat(locked.get("baseUpdate").get("id").asString()).isEqualTo(DevFixture.UPD_3_1_0);
		assertThat(locked.get("baseDateNote").asString()).isEqualTo("추정 출시일 기준 비교");
		assertThat(keys(locked.get("relatedChangeItem"))).isEqualTo(Set.of("id", "kind", "title", "synthetic"));
		assertThat(locked.get("relatedChangeItem").get("id").asString()).isEqualTo("CHG-livly-3.1.0-01");
		assertThat(ids(locked.get("clauses"))).containsExactly("bug-report#M-05", "bug-report#M-01");
		assertThat(keys(locked.get("clauses").get(0))).isEqualTo(Set.of("id", "number", "title", "synthetic"));
		assertThat(locked.get("representativePosts")).hasSize(3);
		assertThat(keys(locked.get("representativePosts").get(0))).isEqualTo(POST_KEYS);
		assertThat(keys(locked.get("beforeAfter").get(0))).isEqualTo(Set.of("market", "before", "after", "verdict",
				"outOfRangeReason"));

		JsonNode question = draft(DevFixture.DRAFT_ISS_001_QUESTION, A);
		assertThat(keys(question)).isEqualTo(DRAFT_KEYS);
		assertThat(question.get("kind").asString()).isEqualTo("QUESTION");
		assertThat(keys(question.get("editable"))).isEqualTo(Set.of("body"));
		assertThat(keys(question.get("locked"))).isEqualTo(Set.of("missingSummary", "clauses"));
		JsonNode summary = question.get("locked").get("missingSummary");
		assertThat(summary).hasSize(4);
		assertThat(keys(summary.get(0))).isEqualTo(Set.of("infoKey", "label", "required", "missing"));
		assertThat(summary.get(0).get("infoKey").asString()).isEqualTo("DEVICE");
		assertThat(summary.get(0).get("required").asInt()).isEqualTo(12);
		assertThat(summary.get(0).get("missing").asInt()).isEqualTo(11);
		// 근거 조항: 빠진 정보가 있는 키의 REQUIRED_INFO 조항.
		assertThat(ids(question.get("locked").get("clauses"))).containsExactly("bug-report#M-01", "bug-report#M-02",
				"bug-report#M-03", "bug-report#M-04");
		assertThat(question.get("countsVersion").asString())
				.isEqualTo(issue(DevFixture.ISS_001, A).get("countsVersion").asString());
	}

	// ---------- 이슈 카드와 같은 숫자 ----------

	@Test
	void fr30_ticketBeforeAfterEqualsIssueCard() throws Exception {
		for (boolean afterMove : List.of(false, true)) {
			if (afterMove) {
				move(A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001, DevFixture.ISS_002);
			}
			JsonNode card = issue(DevFixture.ISS_001, A);
			JsonNode ticket = draft(DevFixture.DRAFT_ISS_001_TICKET, A);
			assertThat(ticket.get("locked").get("beforeAfter")).isEqualTo(card.get("impact").get("counts"));
			assertThat(ticket.get("locked").get("baseUpdate")).isEqualTo(card.get("impact").get("baseUpdate"));
			assertThat(ticket.get("countsVersion").asString()).isEqualTo(card.get("countsVersion").asString());
			assertThat(ticket.get("narrativeStale").asBoolean()).isEqualTo(afterMove);
		}
		assertThat(draft(DevFixture.DRAFT_ISS_001_TICKET, A).get("locked").get("beforeAfter").get(0).get("after")
				.get("related").asInt()).isEqualTo(9);
		assertThat(draft(DevFixture.DRAFT_ISS_001_TICKET, B).get("locked").get("beforeAfter").get(0).get("after")
				.get("related").asInt()).isEqualTo(10);
	}

	@Test
	void fr23_affectedVersionsEqualOnIssueCardAndTicket() throws Exception {
		JsonNode card = issue(DevFixture.ISS_001, A);
		JsonNode ticket = draft(DevFixture.DRAFT_ISS_001_TICKET, A);
		assertThat(ticket.get("locked").get("affectedVersions")).isEqualTo(card.get("affectedVersions"));
		boolean hasUnknown = false;
		for (JsonNode v : card.get("affectedVersions")) {
			if (v.get("version").isNull()) {
				hasUnknown = true;
				assertThat(v.get("count").asInt()).isEqualTo(1);
			}
		}
		assertThat(hasUnknown).isTrue();
	}

	// ---------- 대표 글 ----------

	@Test
	void representativePostsAreAfterPeriodLongestFirstMax3() throws Exception {
		jdbc.update("update post set body = ? where id = ?", "가".repeat(50), "R-0104");
		jdbc.update("update post set body = ? where id = ?", "나".repeat(80), "R-0107");
		jdbc.update("update post set body = ? where id = ?", "다".repeat(80), "R-0102");
		jdbc.update("update post set body = ? where id = ?", "라".repeat(30), "R-0109");
		// 문의는 본문이 길어도 대표 글이 아니다.
		jdbc.update("update post set body = ? where id = ?", "마".repeat(300), "Q-001");
		// 후 기간 밖(전 기간)의 리뷰는 본문이 길어도 대표 글이 아니다.
		jdbc.update("update post set body = ?, posted_on = '2026-11-10' where id = ?", "바".repeat(500), "R-0110");
		snapshots.invalidateAll();

		JsonNode reps = draft(DevFixture.DRAFT_ISS_001_TICKET, A).get("locked").get("representativePosts");
		assertThat(ids(reps)).containsExactly("R-0102", "R-0107", "R-0104");
		for (JsonNode p : reps) {
			assertThat(p.get("channel").asString()).isEqualTo("REVIEW");
			assertThat(p.get("issueId").asString()).isEqualTo(DevFixture.ISS_001);
		}

		// 방문자의 현재 소속 기준: R-0102를 옮기면 빠진다.
		move(A, "R-0102", DevFixture.ISS_001, DevFixture.ISS_002);
		assertThat(ids(draft(DevFixture.DRAFT_ISS_001_TICKET, A).get("locked").get("representativePosts")))
				.containsExactly("R-0107", "R-0104", "R-0109");
		assertThat(ids(draft(DevFixture.DRAFT_ISS_001_TICKET, B).get("locked").get("representativePosts")))
				.containsExactly("R-0102", "R-0107", "R-0104");
	}

	// ---------- 상태와 승인 기록 ----------

	@Test
	void draftStatusAndEditsComeFromVisitorApprovalRecord() throws Exception {
		String body = """
				{"editable":{"title":"고친 제목","symptom":"s","reproHints":"r","severity":"MEDIUM","severityReason":"x"},
				 "locked":{}}""";
		record(A, DevFixture.DRAFT_ISS_001_TICKET, "REJECT", false, body, COUNTS_SNAPSHOT, "WRONG_CONTENT", null,
				"2026-12-05T00:00:00Z", true);
		record(A, DevFixture.DRAFT_ISS_001_TICKET, "APPROVE", true, body, COUNTS_SNAPSHOT, null, null,
				"2026-12-05T01:00:00Z", false);

		JsonNode forA = draft(DevFixture.DRAFT_ISS_001_TICKET, A);
		assertThat(forA.get("status").asString()).isEqualTo("APPROVED");
		assertThat(forA.get("editable").get("title").asString()).isEqualTo("고친 제목");
		assertThat(forA.get("editable").get("severity").asString()).isEqualTo("MEDIUM");
		JsonNode approval = forA.get("approval");
		assertThat(keys(approval)).isEqualTo(Set.of("action", "edited", "decidedAt", "recordLabel", "body",
				"countsAtDecision", "channelCountsAtDecision", "postCountAtDecision", "postCountNow",
				"rejectReasonCode", "rejectReasonText"));
		assertThat(approval.get("action").asString()).isEqualTo("APPROVE");
		assertThat(approval.get("edited").asBoolean()).isTrue();
		assertThat(approval.get("decidedAt").asString()).isEqualTo("2026-12-05T01:00:00Z");
		assertThat(approval.get("recordLabel").asString()).isEqualTo("티켓 생성됨");
		assertThat(approval.get("body").get("editable").get("title").asString()).isEqualTo("고친 제목");
		assertThat(approval.get("countsAtDecision").get(0).get("after").get("related").asInt()).isEqualTo(9);
		assertThat(approval.get("channelCountsAtDecision").get("inquiry").asInt()).isEqualTo(1);
		assertThat(approval.get("postCountAtDecision").asInt()).isEqualTo(10);
		assertThat(approval.get("postCountNow").asInt()).isEqualTo(12);
		assertThat(approval.get("rejectReasonCode").isNull()).isTrue();

		JsonNode issueForA = issue(DevFixture.ISS_001, A);
		assertThat(issueForA.get("drafts").get(0).get("status").asString()).isEqualTo("APPROVED");
		assertThat(issueForA.get("status").asString()).isEqualTo("TICKET_APPROVED");

		// 다른 방문자에게는 기록이 없다: PENDING, 고정 데이터의 내용 그대로.
		JsonNode forB = draft(DevFixture.DRAFT_ISS_001_TICKET, B);
		assertThat(forB.get("status").asString()).isEqualTo("PENDING");
		assertThat(forB.get("editable").get("title").asString()).isEqualTo("개발용 티켓 제목: 특정 구역 진입 시 타이틀 복귀");
		assertThat(forB.get("approval").isNull()).isTrue();

		// 확인 질문 반려.
		record(A, DevFixture.DRAFT_ISS_001_QUESTION, "REJECT", false, "{\"editable\":{\"body\":\"q\"},\"locked\":{}}",
				COUNTS_SNAPSHOT, "OTHER", "직접 쓴 사유", "2026-12-05T02:00:00Z", false);
		JsonNode question = draft(DevFixture.DRAFT_ISS_001_QUESTION, A);
		assertThat(question.get("status").asString()).isEqualTo("REJECTED");
		assertThat(question.get("approval").get("action").asString()).isEqualTo("REJECT");
		assertThat(question.get("approval").get("rejectReasonCode").asString()).isEqualTo("OTHER");
		assertThat(question.get("approval").get("rejectReasonText").asString()).isEqualTo("직접 쓴 사유");
		assertThat(issue(DevFixture.ISS_001, A).get("drafts").get(1).get("status").asString()).isEqualTo("REJECTED");
	}

	// ---------- 보이지 않는 초안 ----------

	@Test
	void invisibleIssueDraftReturns404() throws Exception {
		jdbc.update("""
				insert into draft (id, kind, issue_id, post_id, lang, narrative)
				values ('DRF-ISS-004-TICKET', 'TICKET', 'ISS-004', null, null,
				  '{"title":"t","symptom":"s","reproHints":"r","severity":"LOW","severityReason":"x"}'::jsonb)""");
		for (String id : List.of("DRF-ISS-004-TICKET", "DRF-NO-SUCH")) {
			mvc.perform(get("/api/v1/drafts/" + id).header("X-Visitor-Id", A))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		}
		replay(A, DevFixture.Q_022);
		assertThat(draft("DRF-ISS-004-TICKET", A).get("issueId").asString()).isEqualTo(DevFixture.ISS_004);
		mvc.perform(get("/api/v1/drafts/DRF-ISS-004-TICKET").header("X-Visitor-Id", B))
				.andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/drafts/" + DevFixture.DRAFT_ISS_001_TICKET))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VISITOR_ID_REQUIRED"));
	}
}
