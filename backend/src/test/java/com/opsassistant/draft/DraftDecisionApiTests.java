package com.opsassistant.draft;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.devdata.DevFixture;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import tools.jackson.databind.node.ObjectNode;

/** 작업 3-6: 초안 결정 (API 1.4 POST /drafts/{draftId}/decision). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
class DraftDecisionApiTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	static final String C = "cccccccc-cccc-cccc-cccc-cccccccccccc";
	static final String TICKET = DevFixture.DRAFT_ISS_001_TICKET;
	static final String QUESTION = DevFixture.DRAFT_ISS_001_QUESTION;
	static final JsonMapper JSON = JsonMapper.builder().build();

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

	@BeforeEach
	void reset() {
		testData.reset();
	}

	// ---------------------------------------------------------------- helpers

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

	String version(String draftId, String visitor) throws Exception {
		return draft(draftId, visitor).get("countsVersion").asString();
	}

	static ObjectNode approveBody(String countsVersion, Map<String, Object> editable) {
		ObjectNode body = JSON.createObjectNode();
		body.put("action", "APPROVE");
		ObjectNode ed = body.putObject("editable");
		editable.forEach((k, v) -> ed.set(k, JSON.valueToTree(v)));
		body.put("countsVersion", countsVersion);
		body.putNull("rejectReasonCode");
		body.putNull("rejectReasonText");
		return body;
	}

	static ObjectNode rejectBody(String countsVersion, String code, String text) {
		ObjectNode body = JSON.createObjectNode();
		body.put("action", "REJECT");
		body.putObject("editable");
		body.put("countsVersion", countsVersion);
		if (code == null) {
			body.putNull("rejectReasonCode");
		} else {
			body.put("rejectReasonCode", code);
		}
		if (text == null) {
			body.putNull("rejectReasonText");
		} else {
			body.put("rejectReasonText", text);
		}
		return body;
	}

	MockHttpServletResponse decide(String draftId, String visitor, JsonNode body) throws Exception {
		return mvc.perform(post("/api/v1/drafts/" + draftId + "/decision")
				.header("X-Visitor-Id", visitor)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body.toString()))
				.andReturn().getResponse();
	}

	JsonNode decideOk(String draftId, String visitor, JsonNode body) throws Exception {
		MockHttpServletResponse res = decide(draftId, visitor, body);
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		return JSON.readTree(res.getContentAsString());
	}

	void expectError(String draftId, String visitor, JsonNode body, int httpStatus, String code) throws Exception {
		MockHttpServletResponse res = decide(draftId, visitor, body);
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(httpStatus);
		assertThat(JSON.readTree(res.getContentAsString()).get("code").asString()).isEqualTo(code);
	}

	int recordCount(String visitor) {
		return jdbc.queryForObject("select count(*) from approval_record where visitor_id = ?", Integer.class, visitor);
	}

	int activeRecordCount(String visitor, String draftId) {
		return jdbc.queryForObject(
				"select count(*) from approval_record where visitor_id = ? and draft_id = ? and superseded = false",
				Integer.class, visitor, draftId);
	}

	void ensureVisitor(String id) {
		jdbc.update("insert into visitor values (?, now(), now()) on conflict do nothing", id);
	}

	void move(String visitor, String postId, String from, String to) {
		ensureVisitor(visitor);
		jdbc.update("""
				insert into visitor_post_move (visitor_id, post_id, from_issue_id, to_issue_id, to_state, moved_at)
				values (?, ?, ?, ?, 'ISSUE', now())""", visitor, postId, from, to);
	}

	// ---------------------------------------------------------------- FR-33

	@Test
	void fr33_noCompletionRecordBeforeApproval() throws Exception {
		// 결정 전: 기록 0건, 초안은 PENDING, 이슈는 OPEN.
		assertThat(recordCount(A)).isZero();
		assertThat(issue(DevFixture.ISS_001, A).get("status").asString()).isEqualTo("OPEN");
		assertThat(draft(TICKET, A).get("status").asString()).isEqualTo("PENDING");

		// 실패한 승인 요청(옛 countsVersion)은 아무것도 남기지 않는다.
		expectError(TICKET, A, approveBody("0".repeat(64), Map.of()), 409, "COUNTS_CHANGED");
		assertThat(recordCount(A)).isZero();

		// 반려도 "완료"가 아니다.
		decideOk(TICKET, A, rejectBody(version(TICKET, A), "NOT_NEEDED", null));
		assertThat(issue(DevFixture.ISS_001, A).get("status").asString()).isEqualTo("OPEN");
		assertThat(draft(TICKET, A).get("approval").get("recordLabel").asString()).isNotEqualTo("티켓 생성됨");

		// 승인해야만 "티켓 생성됨"과 TICKET_APPROVED가 된다.
		JsonNode res = decideOk(TICKET, A, approveBody(version(TICKET, A), Map.of()));
		assertThat(res.get("issueStatus").asString()).isEqualTo("TICKET_APPROVED");
		assertThat(res.get("draft").get("approval").get("recordLabel").asString()).isEqualTo("티켓 생성됨");
	}

	@Test
	void fr33_ticketRejectKeepsIssueOpen() throws Exception {
		JsonNode res = decideOk(TICKET, A, rejectBody(version(TICKET, A), "WRONG_CONTENT", null));
		assertThat(res.get("issueStatus").asString()).isEqualTo("OPEN");
		assertThat(res.get("draft").get("status").asString()).isEqualTo("REJECTED");
		assertThat(issue(DevFixture.ISS_001, A).get("status").asString()).isEqualTo("OPEN");
	}

	@Test
	void fr33_questionRejectAfterTicketApproveKeepsTicketApproved() throws Exception {
		decideOk(TICKET, A, approveBody(version(TICKET, A), Map.of()));
		JsonNode res = decideOk(QUESTION, A, rejectBody(version(QUESTION, A), "NOT_NEEDED", null));
		assertThat(res.get("issueStatus").asString()).isEqualTo("TICKET_APPROVED");
		assertThat(res.get("draft").get("status").asString()).isEqualTo("REJECTED");
		assertThat(draft(TICKET, A).get("status").asString()).isEqualTo("APPROVED");
		assertThat(issue(DevFixture.ISS_001, A).get("status").asString()).isEqualTo("TICKET_APPROVED");
	}

	@Test
	void fr33_rejectRecordHasReason() throws Exception {
		JsonNode res = decideOk(QUESTION, A, rejectBody(version(QUESTION, A), "OTHER", "직접 쓴 사유"));
		JsonNode approval = res.get("draft").get("approval");
		assertThat(approval.get("action").asString()).isEqualTo("REJECT");
		assertThat(approval.get("recordLabel").asString()).isEqualTo("반려됨");
		assertThat(approval.get("rejectReasonCode").asString()).isEqualTo("OTHER");
		assertThat(approval.get("rejectReasonText").asString()).isEqualTo("직접 쓴 사유");
		Map<String, Object> row = jdbc.queryForMap(
				"select reject_reason_code, reject_reason_text, action from approval_record where visitor_id = ?", A);
		assertThat(row.get("reject_reason_code")).isEqualTo("OTHER");
		assertThat(row.get("reject_reason_text")).isEqualTo("직접 쓴 사유");
		assertThat(row.get("action")).isEqualTo("REJECT");

		// 반려 사유 없는 반려는 400.
		expectError(TICKET, A, rejectBody(version(TICKET, A), null, null), 400, "REJECT_REASON_REQUIRED");
	}

	@Test
	void fr33_editingBeforeAfterIsRejectedWithLockedField() throws Exception {
		String v = version(TICKET, A);
		expectError(TICKET, A, approveBody(v, Map.of("beforeAfter", List.of())), 400, "LOCKED_FIELD");
		expectError(TICKET, A, approveBody(v, Map.of("title", "고친 제목", "affectedVersions", List.of())), 400,
				"LOCKED_FIELD");
		// 확인 질문 초안에서 티켓의 칸(title)은 고칠 수 없는 칸이다.
		expectError(QUESTION, A, approveBody(version(QUESTION, A), Map.of("title", "x")), 400, "LOCKED_FIELD");
		assertThat(recordCount(A)).isZero();
	}

	@Test
	void unknownEditableKeyReturnsLockedField() throws Exception {
		expectError(TICKET, A, approveBody(version(TICKET, A), Map.of("noSuchKey", "x")), 400, "LOCKED_FIELD");
		ObjectNode reject = rejectBody(version(TICKET, A), "NOT_NEEDED", null);
		((ObjectNode) reject.get("editable")).put("noSuchKey", "x");
		expectError(TICKET, A, reject, 400, "LOCKED_FIELD");
		assertThat(recordCount(A)).isZero();
	}

	@Test
	void fr33_staleCountsVersionReturns409ThenSucceedsAfterReload() throws Exception {
		String old = version(TICKET, A);
		move(A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001, DevFixture.ISS_002);

		expectError(TICKET, A, approveBody(old, Map.of("title", "고친 제목")), 409, "COUNTS_CHANGED");
		assertThat(recordCount(A)).isZero();
		assertThat(draft(TICKET, A).get("status").asString()).isEqualTo("PENDING");

		String reloaded = version(TICKET, A);
		assertThat(reloaded).isNotEqualTo(old);
		JsonNode res = decideOk(TICKET, A, approveBody(reloaded, Map.of("title", "고친 제목")));
		assertThat(res.get("draft").get("status").asString()).isEqualTo("APPROVED");
		assertThat(jdbc.queryForObject("select counts_version from approval_record where visitor_id = ?", String.class,
				A)).isEqualTo(reloaded);
	}

	// ---------------------------------------------------------------- FR-34, FR-37, NFR-06

	@Test
	void fr34_approvalRecordUnchangedAfterMove() throws Exception {
		JsonNode decided = decideOk(TICKET, A, approveBody(version(TICKET, A), Map.of()));
		JsonNode approvalBefore = decided.get("draft").get("approval");
		assertThat(approvalBefore.get("postCountAtDecision").asInt()).isEqualTo(12);
		assertThat(approvalBefore.get("postCountNow").asInt()).isEqualTo(12);
		Map<String, Object> rowBefore = jdbc.queryForMap(
				"select body_snapshot::text b, counts_snapshot::text c, basis_snapshot::text s from approval_record");

		move(A, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001, DevFixture.ISS_002);

		JsonNode after = draft(TICKET, A);
		JsonNode approvalAfter = after.get("approval");
		assertThat(approvalAfter.get("countsAtDecision")).isEqualTo(approvalBefore.get("countsAtDecision"));
		assertThat(approvalAfter.get("channelCountsAtDecision"))
				.isEqualTo(approvalBefore.get("channelCountsAtDecision"));
		assertThat(approvalAfter.get("body")).isEqualTo(approvalBefore.get("body"));
		assertThat(approvalAfter.get("postCountAtDecision").asInt()).isEqualTo(12);
		assertThat(approvalAfter.get("postCountNow").asInt()).isEqualTo(11);
		// 고정 칸(locked)은 현재 값으로 다시 센다.
		assertThat(after.get("locked").get("beforeAfter")).isNotEqualTo(approvalBefore.get("countsAtDecision"));
		assertThat(jdbc.queryForMap(
				"select body_snapshot::text b, counts_snapshot::text c, basis_snapshot::text s from approval_record"))
				.isEqualTo(rowBefore);
	}

	@Test
	void fr37_visitorAApprovalInvisibleToVisitorB() throws Exception {
		decideOk(TICKET, A, approveBody(version(TICKET, A), Map.of("title", "A가 고친 제목")));
		JsonNode forB = draft(TICKET, B);
		assertThat(forB.get("status").asString()).isEqualTo("PENDING");
		assertThat(forB.get("approval").isNull()).isTrue();
		assertThat(forB.get("editable").get("title").asString()).isEqualTo("개발용 티켓 제목: 특정 구역 진입 시 타이틀 복귀");
		assertThat(issue(DevFixture.ISS_001, B).get("status").asString()).isEqualTo("OPEN");
		assertThat(recordCount(B)).isZero();
		// B도 따로 승인할 수 있다(A의 기록과 별개).
		decideOk(TICKET, B, approveBody(version(TICKET, B), Map.of()));
		assertThat(activeRecordCount(A, TICKET)).isEqualTo(1);
		assertThat(activeRecordCount(B, TICKET)).isEqualTo(1);
	}

	@Test
	void nfr06_firstVisitHasZeroRecordsAndAllPending() throws Exception {
		decideOk(TICKET, A, approveBody(version(TICKET, A), Map.of()));
		decideOk(QUESTION, A, approveBody(version(QUESTION, A), Map.of()));

		// 처음 온 방문자 C: 기록 0건, 모든 초안 PENDING, 이슈 OPEN.
		JsonNode issueForC = issue(DevFixture.ISS_001, C);
		assertThat(issueForC.get("status").asString()).isEqualTo("OPEN");
		for (JsonNode ref : issueForC.get("drafts")) {
			assertThat(ref.get("status").asString()).isEqualTo("PENDING");
		}
		for (String id : List.of(TICKET, QUESTION)) {
			JsonNode d = draft(id, C);
			assertThat(d.get("status").asString()).isEqualTo("PENDING");
			assertThat(d.get("approval").isNull()).isTrue();
		}
		assertThat(recordCount(C)).isZero();
	}

	// ---------------------------------------------------------------- 다시 결정

	@Test
	void approvedDraftCannotBeDecidedAgain() throws Exception {
		decideOk(TICKET, A, approveBody(version(TICKET, A), Map.of()));
		expectError(TICKET, A, approveBody(version(TICKET, A), Map.of()), 409, "ALREADY_DECIDED");
		expectError(TICKET, A, rejectBody(version(TICKET, A), "NOT_NEEDED", null), 409, "ALREADY_DECIDED");
		assertThat(recordCount(A)).isEqualTo(1);
	}

	@Test
	void rejectedDraftCanBeApprovedLater() throws Exception {
		decideOk(TICKET, A, rejectBody(version(TICKET, A), "WRONG_CONTENT", null));
		JsonNode res = decideOk(TICKET, A, approveBody(version(TICKET, A), Map.of("symptom", "고친 증상")));
		assertThat(res.get("draft").get("status").asString()).isEqualTo("APPROVED");
		assertThat(res.get("issueStatus").asString()).isEqualTo("TICKET_APPROVED");

		List<Map<String, Object>> rows = jdbc.queryForList(
				"select action, superseded from approval_record where visitor_id = ? order by id", A);
		assertThat(rows).hasSize(2);
		assertThat(rows.get(0).get("action")).isEqualTo("REJECT");
		assertThat(rows.get(0).get("superseded")).isEqualTo(true);
		assertThat(rows.get(1).get("action")).isEqualTo("APPROVE");
		assertThat(rows.get(1).get("superseded")).isEqualTo(false);
	}

	@Test
	void rejectOtherWithoutTextReturns400() throws Exception {
		String v = version(TICKET, A);
		expectError(TICKET, A, rejectBody(v, "OTHER", null), 400, "REJECT_REASON_REQUIRED");
		expectError(TICKET, A, rejectBody(v, "OTHER", "   "), 400, "REJECT_REASON_REQUIRED");
		assertThat(recordCount(A)).isZero();
	}

	// ---------------------------------------------------------------- SC-4, FR-32

	@Test
	void sc4_approvalRecordContainsEditedBodyAndSurvivesReload() throws Exception {
		JsonNode res = decideOk(TICKET, A,
				approveBody(version(TICKET, A), Map.of("title", "고친 제목", "severity", "MEDIUM")));
		assertThat(List.copyOf(res.propertyNames())).containsExactlyInAnyOrder("draft", "issueStatus");
		JsonNode d = res.get("draft");
		assertThat(d.get("status").asString()).isEqualTo("APPROVED");
		assertThat(d.get("editable").get("title").asString()).isEqualTo("고친 제목");
		assertThat(d.get("editable").get("severity").asString()).isEqualTo("MEDIUM");
		// 고치지 않은 칸은 원본 그대로.
		assertThat(d.get("editable").get("symptom").asString()).isEqualTo("개발용 증상: 특정 구역에 들어가면 타이틀 화면으로 돌아간다.");
		JsonNode approval = d.get("approval");
		assertThat(approval.get("edited").asBoolean()).isTrue();
		assertThat(approval.get("recordLabel").asString()).isEqualTo("티켓 생성됨");
		JsonNode body = approval.get("body");
		assertThat(body.get("editable").get("title").asString()).isEqualTo("고친 제목");
		assertThat(body.get("editable").get("symptom").asString()).isEqualTo("개발용 증상: 특정 구역에 들어가면 타이틀 화면으로 돌아간다.");
		assertThat(body.get("locked").get("beforeAfter")).isEqualTo(d.get("locked").get("beforeAfter"));
		assertThat(body.get("locked").get("representativePosts")).isEqualTo(d.get("locked").get("representativePosts"));
		assertThat(approval.get("countsAtDecision")).isEqualTo(d.get("locked").get("beforeAfter"));
		assertThat(approval.get("channelCountsAtDecision"))
				.isEqualTo(issue(DevFixture.ISS_001, A).get("channelCounts"));
		assertThat(approval.get("postCountAtDecision").asInt()).isEqualTo(12);

		// 다시 불러와도 같다.
		JsonNode reloaded = draft(TICKET, A);
		assertThat(reloaded).isEqualTo(d);

		// 근거 ID 목록과 건수 스냅샷이 저장되었다.
		JsonNode basis = JSON.readTree(jdbc.queryForObject("select basis_snapshot::text from approval_record",
				String.class));
		assertThat(basis.get("issueId").asString()).isEqualTo(DevFixture.ISS_001);
		assertThat(basis.get("clauseIds").size()).isEqualTo(2);
		assertThat(basis.get("changeItemId").asString()).isEqualTo("CHG-livly-3.1.0-01");
		assertThat(basis.get("representativePostIds").size()).isEqualTo(3);
		JsonNode counts = JSON.readTree(jdbc.queryForObject("select counts_snapshot::text from approval_record",
				String.class));
		assertThat(List.copyOf(counts.propertyNames())).containsExactlyInAnyOrder("counts", "channelCounts", "postCount", "missingInfo");

		// 원본과 같은 값만 보내면 수정이 아니다.
		decideOk(QUESTION, A, approveBody(version(QUESTION, A),
				Map.of("body", "개발용 질문 초안: 사용하시는 기기와 OS 버전을 알려 주세요.")));
		assertThat(draft(QUESTION, A).get("approval").get("edited").asBoolean()).isFalse();
	}

	@Test
	void fr32_questionApprovalLeavesRecordedLabel() throws Exception {
		JsonNode res = decideOk(QUESTION, A, approveBody(version(QUESTION, A), Map.of("body", "고친 질문")));
		JsonNode approval = res.get("draft").get("approval");
		assertThat(approval.get("recordLabel").asString()).isEqualTo("기록됨");
		assertThat(approval.get("edited").asBoolean()).isTrue();
		assertThat(approval.get("body").get("editable").get("body").asString()).isEqualTo("고친 질문");
		assertThat(approval.get("body").get("locked").get("missingSummary"))
				.isEqualTo(res.get("draft").get("locked").get("missingSummary"));
		// 확인 질문 결정은 이슈 상태를 바꾸지 않는다.
		assertThat(res.get("issueStatus").asString()).isEqualTo("OPEN");
		JsonNode counts = JSON.readTree(jdbc.queryForObject("select counts_snapshot::text from approval_record",
				String.class));
		assertThat(counts.get("missingInfo").get(0).get("infoKey").asString()).isEqualTo("DEVICE");
		assertThat(counts.get("missingInfo").get(0).get("missing").asInt()).isEqualTo(11);
	}

	// ---------------------------------------------------------------- 겹친 요청, 오류, 포트

	@Test
	void concurrentApprovalsCreateOneRecord() throws Exception {
		// 같은 방문자·같은 초안에 승인 두 개를 동시에. 겹치는 순간을 만들기 위해 여러 번 돌린다. 짝수 회차는 이미 있는
		// 방문자(행 잠금만으로 줄을 선다), 홀수 회차는 처음 보는 방문자(행을 만드는 것도 겹친다).
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			for (int round = 0; round < 10; round++) {
				String visitor = String.format("dddddddd-dddd-dddd-dddd-%012d", round);
				if (round % 2 == 0) {
					ensureVisitor(visitor);
				}
				String body = approveBody(version(TICKET, visitor), Map.of()).toString();
				CountDownLatch start = new CountDownLatch(1);
				Callable<MockHttpServletResponse> call = () -> {
					start.await();
					return mvc.perform(post("/api/v1/drafts/" + TICKET + "/decision")
							.header("X-Visitor-Id", visitor)
							.contentType(MediaType.APPLICATION_JSON)
							.content(body))
							.andReturn().getResponse();
				};
				Future<MockHttpServletResponse> f1 = pool.submit(call);
				Future<MockHttpServletResponse> f2 = pool.submit(call);
				start.countDown();
				List<Integer> statuses = new ArrayList<>();
				for (MockHttpServletResponse r : List.of(f1.get(), f2.get())) {
					statuses.add(r.getStatus());
					if (r.getStatus() == 409) {
						assertThat(JSON.readTree(r.getContentAsString()).get("code").asString())
								.isEqualTo("ALREADY_DECIDED");
					}
				}
				assertThat(statuses).as("round " + round).containsExactlyInAnyOrder(200, 409);
				assertThat(activeRecordCount(visitor, TICKET)).isEqualTo(1);
				assertThat(recordCount(visitor)).isEqualTo(1);
				assertThat(jdbc.queryForObject("select count(*) from visitor where id = ?", Integer.class, visitor))
						.isEqualTo(1);
			}
		} finally {
			pool.shutdownNow();
		}
	}

	@Test
	void decisionOnInvisibleOrUnknownDraftReturns404AndBadRequestsReturn400() throws Exception {
		// ISS-004의 티켓 초안은 개발용 고정 데이터에 있다(Q-022를 재생한 방문자에게만 보인다).
		for (String id : List.of("DRF-ISS-004-TICKET", "DRF-NO-SUCH")) {
			expectError(id, A, approveBody("0".repeat(64), Map.of()), 404, "NOT_FOUND");
		}
		String v = version(TICKET, A);
		ObjectNode noAction = approveBody(v, Map.of());
		noAction.putNull("action");
		expectError(TICKET, A, noAction, 400, "INVALID_REQUEST");
		ObjectNode noVersion = approveBody(v, Map.of());
		noVersion.putNull("countsVersion");
		expectError(TICKET, A, noVersion, 400, "INVALID_REQUEST");
		ObjectNode badSeverity = approveBody(v, Map.of("severity", "URGENT"));
		expectError(TICKET, A, badSeverity, 400, "INVALID_REQUEST");
		mvc.perform(post("/api/v1/drafts/" + TICKET + "/decision").contentType(MediaType.APPLICATION_JSON)
				.content(approveBody(v, Map.of()).toString()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VISITOR_ID_REQUIRED"));
		assertThat(recordCount(A)).isZero();
	}

	@Test
	void missingOrUnsupportedContentTypeAndUnreadableBodyReturn400InvalidRequest() throws Exception {
		String body = approveBody(version(TICKET, A), Map.of()).toString();
		mvc.perform(post("/api/v1/drafts/" + TICKET + "/decision").header("X-Visitor-Id", A).content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mvc.perform(post("/api/v1/drafts/" + TICKET + "/decision").header("X-Visitor-Id", A)
				.contentType(MediaType.TEXT_PLAIN).content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mvc.perform(post("/api/v1/drafts/" + TICKET + "/decision").header("X-Visitor-Id", A)
				.contentType(MediaType.APPLICATION_JSON).content("{not json"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		assertThat(recordCount(A)).isZero();
	}

	@Test
	void publicDecisionApiMakesZeroPortCalls() throws Exception {
		decideOk(TICKET, A, rejectBody(version(TICKET, A), "WRONG_CONTENT", null));
		decideOk(TICKET, A, approveBody(version(TICKET, A), Map.of("title", "고친 제목")));
		decideOk(QUESTION, A, approveBody(version(QUESTION, A), Map.of()));
		assertThat(((ForbiddenLlmAdapter) llm).callCount()).isZero();
		assertThat(((ForbiddenRagAdapter) rag).callCount()).isZero();
	}

	@Test
	void tooLongTextReturns400InvalidRequestAndStoresNothing() throws Exception {
		String v = version(TICKET, A);
		expectError(TICKET, A, rejectBody(v, "OTHER", "가".repeat(501)), 400, "INVALID_REQUEST");
		expectError(TICKET, A, approveBody(v, Map.of("title", "가".repeat(4001))), 400, "INVALID_REQUEST");
		assertThat(recordCount(A)).isZero();

		// 상한까지는 받는다. 글자 수는 코드 포인트 기준이라 이모지 4000자도 받는다.
		decideOk(TICKET, A, rejectBody(v, "OTHER", "가".repeat(500)));
		decideOk(TICKET, A, approveBody(version(TICKET, A), Map.of("title", "😀".repeat(4000))));
	}
}
