package com.opsassistant.seed.process;

import static com.opsassistant.seed.process.ProcessFixture.PKG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.common.type.ActionKind;
import com.opsassistant.common.type.BugSymptom;
import com.opsassistant.common.type.ChangeKind;
import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.DraftKind;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.OutOfRangeReason;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;
import com.opsassistant.common.type.Verdict;
import com.opsassistant.counting.CountLine;
import com.opsassistant.draft.Draft;
import com.opsassistant.draft.DraftRepository;
import com.opsassistant.issue.IssueAction;
import com.opsassistant.issue.IssueActionRepository;
import com.opsassistant.issue.IssueImpact;
import com.opsassistant.issue.IssueImpactRepository;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostInfoCheckId;
import com.opsassistant.post.PostInfoCheckRepository;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.ScriptedLlm;
import com.opsassistant.support.ScriptedRag;
import com.opsassistant.update.ChangeItem;
import com.opsassistant.update.ChangeItemRepository;
import java.net.SocketTimeoutException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** 이슈별 처리 — 영향 해석(3.2), 매뉴얼 대조(3.3), 티켓·확인 질문 초안(3.4). 시드 처리 ④. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, ScriptedPortsConfig.class, ProcessFixture.class})
class IssueStageTests {

	static final String VISITOR = "cccccccc-cccc-cccc-cccc-cccccccccccc";
	static final String M01 = "bug-report#M-01"; // DEVICE, 문의만
	static final String M02 = "bug-report#M-02"; // APP_VERSION, 리뷰·문의
	static final String M04 = "bug-report#M-04"; // REPRO_STEPS, 리뷰·문의
	static final String M05 = "bug-report#M-05"; // HANDOFF
	static final String M06 = "bug-report#M-06"; // CONDITION
	static final List<String> ACCOUNT_WORDS = List.of("계정 기록", "제재", "거래 기록");

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	ProcessFixture data;
	@Autowired
	ScriptedPortsConfig.Scripts scripts;
	@Autowired
	IssueStage stage;
	@Autowired
	PostRepository posts;
	@Autowired
	PostJudgmentRepository judgments;
	@Autowired
	ManualClauseRepository clauses;
	@Autowired
	ChangeItemRepository changeItems;
	@Autowired
	IssueImpactRepository impacts;
	@Autowired
	IssueActionRepository actions;
	@Autowired
	PostInfoCheckRepository infoChecks;
	@Autowired
	DraftRepository drafts;
	@Autowired
	FixedSnapshotProvider snapshots;
	@Autowired
	MockMvc mvc;

	@BeforeEach
	void setUp() {
		scripts.reset();
		data.reset();
		manual();
	}

	private ScriptedLlm llm() {
		return scripts.llm();
	}

	private ScriptedRag rag() {
		return scripts.rag();
	}

	// ---------------------------------------------------------------- 데이터

	private void manual() {
		clauses.saveAll(List.of(
				new ManualClause(M01, "M-01", ClauseKind.REQUIRED_INFO, "기기", "기기 이름을 받는다.", InfoKey.DEVICE,
						List.of("INQUIRY"), true),
				new ManualClause(M02, "M-02", ClauseKind.REQUIRED_INFO, "앱 버전", "앱 버전을 받는다.", InfoKey.APP_VERSION,
						List.of("REVIEW", "INQUIRY"), true),
				new ManualClause(M04, "M-04", ClauseKind.REQUIRED_INFO, "재현 절차", "재현 절차를 받는다.",
						InfoKey.REPRO_STEPS, List.of("REVIEW", "INQUIRY"), true),
				new ManualClause(M05, "M-05", ClauseKind.HANDOFF, "개발팀 전달", "재현되면 개발팀에 전달한다.", null,
						List.of("REVIEW", "INQUIRY"), true),
				new ManualClause(M06, "M-06", ClauseKind.CONDITION, "처리 조건", "같은 증상이 3건이면 확인한다.", null,
						List.of("REVIEW", "INQUIRY"), true)));
		snapshots.invalidateAll();
	}

	/** 업데이트 U-1(11-15, CHG-1·CHG-2)과 겹치는 U-2(11-20, CHG-3). */
	private void updates() {
		data.update("U-1", PKG, "2026-11-15");
		data.update("U-2", PKG, "2026-11-20");
		changeItems.saveAll(List.of(
				new ChangeItem("CHG-1", "U-1", null, ChangeKind.EVENT, "무료 체험 이벤트 시작", "체험 구역을 연다.", true),
				new ChangeItem("CHG-2", "U-1", null, ChangeKind.GACHA, "새 가챠", "가챠를 더한다.", true),
				new ChangeItem("CHG-3", "U-2", null, ChangeKind.FEATURE, "새 화면", "화면을 더한다.", true)));
		snapshots.invalidateAll();
	}

	/** ISS-001: 리뷰 R-1(버전 있음)과 문의 Q-1. */
	private void issue1() {
		data.issue("ISS-001", PKG, "타이틀 복귀 오류", "유료 구역에서 타이틀로 돌아감");
		data.review("R-1", PKG, Market.JP, "2026-11-22", 1, "有料エリアに入るとタイトルに戻る");
		data.inquiry("Q-1", PKG, "2026-11-22", 2, "유료 구역에 들어가면 튕겨요");
		data.member("R-1", "ISS-001");
		data.member("Q-1", "ISS-001");
	}

	/** ISS-002: 문의 Q-2 하나. */
	private void issue2() {
		data.issue("ISS-002", PKG, "로딩 멈춤", "로딩 화면에서 멈춤");
		data.inquiry("Q-2", PKG, "2026-11-23", 3, "로딩에서 멈춰요");
		data.member("Q-2", "ISS-002");
	}

	private void reviewWithoutVersion(String id) {
		posts.save(new Post(id, Channel.REVIEW, PKG, Market.KR, "ko", LocalDate.parse("2026-11-22"), 3, null,
				"버전 없이 쓴 리뷰", null, SeedRole.INITIAL, 9, true, false, null));
		snapshots.invalidateAll();
	}

	// ---------------------------------------------------------------- 대본 JSON

	static String impact(String id, String reason) {
		ObjectNode n = JSON.createObjectNode();
		n.put("relatedChangeItemId", id);
		n.put("reason", reason);
		return JSON.writeValueAsString(n);
	}

	static String info(Map<String, String> statuses) {
		ObjectNode n = JSON.createObjectNode();
		ArrayNode results = n.putArray("results");
		statuses.forEach((k, v) -> results.addObject().put("infoKey", k).put("status", v));
		return JSON.writeValueAsString(n);
	}

	static Map<String, String> keys(String... pairs) {
		Map<String, String> m = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			m.put(pairs[i], pairs[i + 1]);
		}
		return m;
	}

	static ObjectNode action(String kind, String text, String clauseId) {
		ObjectNode n = JSON.createObjectNode();
		n.put("kind", kind);
		n.put("text", text);
		n.put("clauseId", clauseId);
		n.put("owner", "");
		n.put("due", "");
		n.putNull("done");
		return n;
	}

	static String actionList(ObjectNode... items) {
		ObjectNode n = JSON.createObjectNode();
		ArrayNode list = n.putArray("items");
		for (ObjectNode item : items) {
			list.add(item);
		}
		return JSON.writeValueAsString(n);
	}

	static ObjectNode ticketNode() {
		ObjectNode n = JSON.createObjectNode();
		n.put("title", "유료 구역 진입 시 타이틀 복귀");
		n.put("symptom", "유료 구역에 들어가면 타이틀로 돌아간다.");
		n.put("reproHints", "구역 입장 직후 발생");
		n.put("severity", "HIGH");
		n.put("severityReason", "유료 구역을 쓸 수 없다.");
		return n;
	}

	static String ticket() {
		return JSON.writeValueAsString(ticketNode());
	}

	static String question(String body) {
		ObjectNode n = JSON.createObjectNode();
		n.put("body", body);
		return JSON.writeValueAsString(n);
	}

	/**
	 * ISS-001 한 번 처리할 대본. 글 ID 순: Q-1은 DEVICE·APP_VERSION·REPRO_STEPS, R-1은 REPRO_STEPS만 묻는다.
	 * q1Device가 MISSING이면 확인 질문 대본도 넣는다.
	 */
	private void scriptIssue1(String q1Device) {
		rag().manualResult(List.of(new ClauseHit(M05, 0.9), new ClauseHit(M06, 0.8)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 제보가 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", q1Device, "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList(action("NEXT_STEP", "재현되면 개발팀에 전달한다.", M05)));
		llm().enqueue(CallType.TICKET, ticket());
		if ("MISSING".equals(q1Device)) {
			llm().enqueue(CallType.QUESTION, question("사용하시는 기기를 알려 주세요."));
		}
	}

	private void scriptIssue2() {
		llm().enqueue(CallType.IMPACT, impact("", "관련 항목이 보이지 않는다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());
	}

	private IssueImpact impactRow(String issueId) {
		return impacts.findById(issueId).orElseThrow();
	}

	private List<String> infoClausesIn(LlmCall call) {
		return java.util.Arrays.stream(InfoKey.values())
				.filter(k -> call.user().contains("정보 키: " + k.name()))
				.map(Enum::name)
				.toList();
	}

	private LlmCall infoCallFor(String bodyFragment) {
		return llm().calls(CallType.INFO_CHECK).stream().filter(c -> c.user().contains(bodyFragment)).findFirst()
				.orElseThrow();
	}

	private boolean hasAnyRow(String issueId, List<String> postIds) {
		return impacts.existsById(issueId) || !actions.findByIssueIdOrderBySeq(issueId).isEmpty()
				|| !drafts.findByIssueId(issueId).isEmpty()
				|| postIds.stream().anyMatch(p -> !infoChecks.findByIdPostId(p).isEmpty());
	}

	// ---------------------------------------------------------------- 3.2 영향 해석

	@Test
	void fr26_unknownChangeItemIdBecomesNoRelatedItem() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-999", "모르는 항목과 관련이 있다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());

		stage.processIssue("ISS-001");

		IssueImpact row = impactRow("ISS-001");
		assertThat(row.getRelatedChangeItemId()).isNull();
		assertThat(row.getReason()).isEqualTo(IssueStage.NO_RELATED_ITEM);
	}

	@Test
	void fr26_reasonWithWonInIsRetriedThenDropped() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트가 원인이다."));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트가 원인으로 보인다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());

		stage.processIssue("ISS-001");

		List<LlmCall> calls = llm().calls(CallType.IMPACT);
		assertThat(calls).hasSize(2);
		assertThat(calls.get(1).user()).contains("앞 응답에 '원인'이 있었다");
		IssueImpact row = impactRow("ISS-001");
		assertThat(row.getRelatedChangeItemId()).isNull();
		assertThat(row.getReason()).isEqualTo(IssueStage.NO_RELATED_ITEM).doesNotContain("원인");
	}

	@Test
	void fr26_reasonWithWonInRetrySucceedsKeepsSecondAnswer() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트가 원인이다."));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 제보가 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());

		stage.processIssue("ISS-001");

		IssueImpact row = impactRow("ISS-001");
		assertThat(row.getRelatedChangeItemId()).isEqualTo("CHG-1");
		assertThat(row.getReason()).isEqualTo("이벤트 시작 뒤 제보가 늘었다.");
	}

	@Test
	void malformedImpactReplyIsNoRelatedItem() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, "{\"relatedChangeItemId\": 3}");
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());

		stage.processIssue("ISS-001");

		IssueImpact row = impactRow("ISS-001");
		assertThat(row.getRelatedChangeItemId()).isNull();
		assertThat(row.getReason()).isEqualTo(IssueStage.NO_RELATED_ITEM);
	}

	@Test
	void fr26_allMarketsUndecidedSetsEvidenceInsufficient() {
		updates();
		issue1(); // 분모가 작아 모든 마켓이 판단 보류
		scriptIssue1("CONFIRMED");

		stage.processIssue("ISS-001");

		assertThat(impactRow("ISS-001").getEvidenceInsufficient()).isTrue();
		CountLine low = new CountLine(Market.JP, null, null, Verdict.LOW_SAMPLE, null);
		CountLine out = new CountLine(Market.KR, null, null, Verdict.OUT_OF_RANGE, OutOfRangeReason.COLLECTION);
		CountLine up = new CountLine(Market.KR, null, null, Verdict.INCREASE, null);
		assertThat(ImpactStep.evidenceInsufficient(List.of(low, out))).isTrue();
		assertThat(ImpactStep.evidenceInsufficient(List.of(low, up))).isFalse();
	}

	@Test
	void fr26_inputIsBaseUpdateItemsPlusOverlapItems() {
		updates();
		data.update("U-9", PKG, "2026-01-01"); // 겹치지 않는 업데이트
		changeItems.save(new ChangeItem("CHG-9", "U-9", null, ChangeKind.FEATURE, "먼 업데이트", "겹치지 않는다.", true));
		issue1();
		scriptIssue1("CONFIRMED");

		stage.processIssue("ISS-001");

		String input = llm().calls(CallType.IMPACT).get(0).user();
		assertThat(input).contains("ID: CHG-1").contains("ID: CHG-2").contains("ID: CHG-3").doesNotContain("CHG-9");
	}

	@Test
	void fr26_issueWithoutBaseUpdateMakesNoImpactCall() {
		issue1(); // 업데이트 없음
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());

		stage.processIssue("ISS-001");

		assertThat(llm().calls(CallType.IMPACT)).isEmpty();
		IssueImpact row = impactRow("ISS-001");
		assertThat(row.getReason()).isNull();
		assertThat(row.getEvidenceInsufficient()).isNull();
		assertThat(row.getRelatedChangeItemId()).isNull();
		assertThat(row.getClauseIds()).containsExactly(M05);
	}

	// ---------------------------------------------------------------- 3.3 매뉴얼 대조

	@Test
	void fr27_unknownClauseIdFromRagIsDroppedFromImpactAndTicket() throws Exception {
		updates();
		issue1();
		scriptIssue1("CONFIRMED");
		rag().manualResult(List.of(new ClauseHit(M05, 0.9), new ClauseHit("bug-report#M-99", 0.8),
				new ClauseHit(M06, 0.7)));

		stage.processIssue("ISS-001");

		assertThat(rag().manualQueries()).containsExactly("유료 구역에서 타이틀로 돌아감");
		assertThat(impactRow("ISS-001").getClauseIds()).containsExactly(M05, M06);
		assertThat(llm().calls(CallType.ACTIONS).get(0).user()).doesNotContain("M-99");
		mvc.perform(get("/api/v1/drafts/DRF-ISS-001-TICKET").header("X-Visitor-Id", VISITOR))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.locked.clauses.length()").value(2))
				.andExpect(jsonPath("$.locked.clauses[0].id").value(M05))
				.andExpect(jsonPath("$.locked.clauses[1].id").value(M06));
	}

	@Test
	void fr28_infoCheckInvalidValueRetriedThenNoRow() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "MAYBE", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "MISSING")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("DEVICE", "PERHAPS")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());
		llm().enqueue(CallType.QUESTION, question("기기와 재현 절차를 알려 주세요."));

		stage.processIssue("ISS-001");

		List<LlmCall> q1Calls = llm().calls(CallType.INFO_CHECK).stream()
				.filter(c -> c.user().contains("튕겨요")).toList();
		assertThat(q1Calls).hasSize(2);
		assertThat(infoClausesIn(q1Calls.get(1))).containsExactly("DEVICE");
		assertThat(infoChecks.findById(new PostInfoCheckId("Q-1", InfoKey.DEVICE))).isEmpty();
		assertThat(infoChecks.findById(new PostInfoCheckId("Q-1", InfoKey.REPRO_STEPS)).orElseThrow().getStatus())
				.isEqualTo(InfoStatus.MISSING);
		assertThat(infoChecks.findById(new PostInfoCheckId("Q-1", InfoKey.APP_VERSION)).orElseThrow().getClauseId())
				.isEqualTo(M02);
	}

	@Test
	void fr28_infoCheckInvalidValueFixedOnRetryIsSaved() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 늘었다."));
		llm().enqueue(CallType.INFO_CHECK, info(keys("APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("DEVICE", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());

		stage.processIssue("ISS-001");

		assertThat(infoChecks.findById(new PostInfoCheckId("Q-1", InfoKey.DEVICE)).orElseThrow().getStatus())
				.isEqualTo(InfoStatus.CONFIRMED);
		assertThat(llm().calls(CallType.QUESTION)).isEmpty();
	}

	@Test
	void fr28_appVersionConfirmedByCodeForReviewWithVersion() {
		updates();
		issue1();
		reviewWithoutVersion("R-2");
		data.member("R-2", "ISS-001");
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("APP_VERSION", "MISSING", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());
		llm().enqueue(CallType.QUESTION, question("앱 버전을 알려 주세요."));

		stage.processIssue("ISS-001");

		assertThat(infoClausesIn(infoCallFor("タイトルに戻る"))).containsExactly("REPRO_STEPS");
		assertThat(infoClausesIn(infoCallFor("버전 없이"))).containsExactly("APP_VERSION", "REPRO_STEPS");
		assertThat(infoChecks.findById(new PostInfoCheckId("R-1", InfoKey.APP_VERSION)).orElseThrow().getStatus())
				.isEqualTo(InfoStatus.CONFIRMED);
		assertThat(infoChecks.findById(new PostInfoCheckId("R-2", InfoKey.APP_VERSION)).orElseThrow().getStatus())
				.isEqualTo(InfoStatus.MISSING);
	}

	@Test
	void infoCheckSkipsNonTargetChannel() {
		updates();
		issue1();
		scriptIssue1("CONFIRMED");

		stage.processIssue("ISS-001");

		assertThat(infoClausesIn(infoCallFor("タイトルに戻る"))).doesNotContain("DEVICE");
		assertThat(infoClausesIn(infoCallFor("튕겨요"))).contains("DEVICE");
		assertThat(infoChecks.findById(new PostInfoCheckId("R-1", InfoKey.DEVICE))).isEmpty();
		assertThat(infoChecks.findById(new PostInfoCheckId("Q-1", InfoKey.DEVICE)).orElseThrow().getStatus())
				.isEqualTo(InfoStatus.CONFIRMED);
	}

	@Test
	void fr29_actionWithUnknownClauseIsDropped() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9), new ClauseHit(M06, 0.8)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList(
				action("NEXT_STEP", "재현되면 개발팀에 전달한다.", M05),
				action("QUESTION", "받지 않은 조항의 질문", M01),
				action("NEXT_STEP", "없는 조항의 다음 단계", "bug-report#M-77"),
				action("QUESTION", "조건을 확인한다.", M06)));
		llm().enqueue(CallType.TICKET, ticket());

		stage.processIssue("ISS-001");

		List<IssueAction> rows = actions.findByIssueIdOrderBySeq("ISS-001");
		assertThat(rows).extracting(IssueAction::getText).containsExactly("재현되면 개발팀에 전달한다.", "조건을 확인한다.");
		assertThat(rows).extracting(IssueAction::getSeq).containsExactly(1, 2);
		assertThat(rows).extracting(IssueAction::getKind).containsExactly(ActionKind.NEXT_STEP, ActionKind.QUESTION);
	}

	@Test
	void fr29_everyActionHasClause() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		ObjectNode withOwner = action("NEXT_STEP", "개발팀에 전달한다.", M05);
		withOwner.put("owner", "개발팀");
		withOwner.put("due", "당일");
		withOwner.put("done", false);
		llm().enqueue(CallType.ACTIONS, actionList(withOwner, action("QUESTION", "조항 없는 질문", "")));
		llm().enqueue(CallType.TICKET, ticket());

		stage.processIssue("ISS-001");

		List<IssueAction> rows = actions.findByIssueIdOrderBySeq("ISS-001");
		assertThat(rows).hasSize(1);
		assertThat(rows).allSatisfy(r -> assertThat(r.getClauseId()).isNotBlank());
		IssueAction r = rows.get(0);
		assertThat(r.getOwner()).isEqualTo("개발팀");
		assertThat(r.getDue()).isEqualTo("당일");
		assertThat(r.getDone()).isFalse();
	}

	@Test
	void actionsBlankOwnerAndDueAreNull() {
		updates();
		issue1();
		scriptIssue1("CONFIRMED");

		stage.processIssue("ISS-001");

		IssueAction r = actions.findByIssueIdOrderBySeq("ISS-001").get(0);
		assertThat(r.getOwner()).isNull();
		assertThat(r.getDue()).isNull();
		assertThat(r.getDone()).isNull();
	}

	@Test
	void malformedActionsRetriedOnceThenStopsIssue() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList(action("LATER", "목록 밖 종류", M05)));
		llm().enqueue(CallType.ACTIONS, "{\"items\": \"없음\"}");

		assertThatThrownBy(() -> stage.processIssue("ISS-001")).isInstanceOf(PortCallException.class);

		assertThat(llm().calls(CallType.ACTIONS)).hasSize(2);
		assertThat(hasAnyRow("ISS-001", List.of("R-1", "Q-1"))).isFalse();
	}

	// ---------------------------------------------------------------- 3.4 초안

	@Test
	void fr30_claudeValuesForLockedFieldsAreDiscarded() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		ObjectNode t = ticketNode();
		t.putArray("affectedVersions").add("9.9.9");
		t.put("beforeAfter", "전 0건 → 후 100건");
		t.putArray("representativePosts").add("지어낸 글");
		t.put("relatedChangeItem", "CHG-2");
		t.putArray("clauses").add("bug-report#M-99");
		llm().enqueue(CallType.TICKET, JSON.writeValueAsString(t));

		stage.processIssue("ISS-001");

		Draft d = drafts.findById("DRF-ISS-001-TICKET").orElseThrow();
		assertThat(d.getKind()).isEqualTo(DraftKind.TICKET);
		assertThat(d.getPostId()).isNull();
		assertThat(d.getLang()).isNull();
		List<String> keys = new java.util.ArrayList<>();
		d.getNarrative().propertyNames().forEach(keys::add);
		assertThat(keys).containsExactlyInAnyOrder("title", "symptom", "reproHints", "severity", "severityReason");
		assertThat(d.getNarrative().get("severity").asString()).isEqualTo("HIGH");
		assertThat(d.getNarrative().get("title").asString()).isEqualTo("유료 구역 진입 시 타이틀 복귀");
	}

	@Test
	void ticketInputUsesHandoffClausesAndSymptomStages() {
		updates();
		issue1();
		scriptIssue1("CONFIRMED");

		stage.processIssue("ISS-001");

		String input = llm().calls(CallType.TICKET).get(0).user();
		assertThat(input).contains("조항 ID: " + M05).doesNotContain("조항 ID: " + M06)
				.doesNotContain("조항 ID: " + M01);
		assertThat(input).contains("증상: 증상 / 발생 단계: 단계");
	}

	@Test
	void ticketMissingFieldIsRetriedOnceThenStops() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		ObjectNode noTitle = ticketNode();
		noTitle.put("title", "  ");
		ObjectNode badSeverity = ticketNode();
		badSeverity.put("severity", "CRITICAL");
		llm().enqueue(CallType.TICKET, JSON.writeValueAsString(noTitle));
		llm().enqueue(CallType.TICKET, JSON.writeValueAsString(badSeverity));

		assertThatThrownBy(() -> stage.processIssue("ISS-001")).isInstanceOf(PortCallException.class);

		assertThat(hasAnyRow("ISS-001", List.of("R-1", "Q-1"))).isFalse();
	}

	@Test
	void ticketMalformedOnceThenValidIsSaved() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, "{\"title\": \"제목만\"}");
		llm().enqueue(CallType.TICKET, ticket());

		stage.processIssue("ISS-001");

		assertThat(drafts.findById("DRF-ISS-001-TICKET")).isPresent();
	}

	@Test
	void fr32_noQuestionDraftWhenNothingMissing() {
		updates();
		issue1();
		scriptIssue1("CONFIRMED");

		stage.processIssue("ISS-001");

		assertThat(llm().calls(CallType.QUESTION)).isEmpty();
		assertThat(drafts.findById("DRF-ISS-001-QUESTION")).isEmpty();
		assertThat(drafts.findByIssueId("ISS-001")).hasSize(1);
	}

	@Test
	void fr32_oneQuestionDraftWhenOneMissing() {
		updates();
		issue1();
		scriptIssue1("MISSING");

		stage.processIssue("ISS-001");

		Draft q = drafts.findById("DRF-ISS-001-QUESTION").orElseThrow();
		assertThat(q.getKind()).isEqualTo(DraftKind.QUESTION);
		assertThat(q.getNarrative().get("body").asString()).isEqualTo("사용하시는 기기를 알려 주세요.");
		List<String> keys = new java.util.ArrayList<>();
		q.getNarrative().propertyNames().forEach(keys::add);
		assertThat(keys).containsExactly("body");
		assertThat(drafts.findByIssueId("ISS-001")).hasSize(2);
	}

	@Test
	void questionDraftListsOnlyMissingKeys() {
		updates();
		issue1();
		scriptIssue1("MISSING");

		stage.processIssue("ISS-001");

		String input = llm().calls(CallType.QUESTION).get(0).user();
		assertThat(input).contains("- DEVICE(").doesNotContain("- APP_VERSION(").doesNotContain("- REPRO_STEPS(");
		assertThat(input).contains("필요한 제보 1건 중 1건 미확인");
		assertThat(input).contains("조항 ID: " + M01).doesNotContain("조항 ID: " + M02)
				.doesNotContain("조항 ID: " + M04);
	}

	@Test
	void blankQuestionBodyRetriedOnceThenStops() {
		updates();
		issue1();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("CHG-1", "이벤트 시작 뒤 늘었다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "MISSING", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.INFO_CHECK, info(keys("REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());
		llm().enqueue(CallType.QUESTION, question(""));
		llm().enqueue(CallType.QUESTION, "{}");

		assertThatThrownBy(() -> stage.processIssue("ISS-001")).isInstanceOf(PortCallException.class);

		assertThat(hasAnyRow("ISS-001", List.of("R-1", "Q-1"))).isFalse();
	}

	// ---------------------------------------------------------------- 흐름: 재개와 실패

	@Test
	void issueStageSavesOneTicketPerBugIssue() {
		updates();
		issue1();
		issue2();
		data.issue("ISS-003", PKG, "글 없는 이슈", "글이 모두 옮겨진 이슈");
		scriptIssue1("CONFIRMED");
		scriptIssue2();

		stage.processAll(PKG);

		assertThat(drafts.findAll()).filteredOn(d -> d.getKind() == DraftKind.TICKET)
				.extracting(Draft::getId).containsExactlyInAnyOrder("DRF-ISS-001-TICKET", "DRF-ISS-002-TICKET");
		assertThat(impacts.existsById("ISS-003")).isFalse();
	}

	@Test
	void processAllSkipsOtherAppsAndNonFixedIssues() {
		updates();
		issue1();
		data.issue("ISS-010", ProcessFixture.OTHER, "다른 앱", "다른 앱 이슈");
		data.inquiry("Q-9", ProcessFixture.OTHER, "2026-11-22", 9, "다른 앱 글");
		data.member("Q-9", "ISS-010");
		scriptIssue1("CONFIRMED");

		stage.processAll(PKG);

		assertThat(drafts.findById("DRF-ISS-010-TICKET")).isEmpty();
		assertThat(drafts.findById("DRF-ISS-001-TICKET")).isPresent();
	}

	@Test
	void issueStageFailureStopsSeedWithoutEmptyRows() {
		updates();
		issue1();
		issue2();
		scriptIssue1("CONFIRMED");
		llm().enqueue(CallType.IMPACT, impact("", "관련 항목이 보이지 않는다."));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueueFailure(CallType.TICKET, new PortCallException("시간 초과", new SocketTimeoutException()));

		assertThatThrownBy(() -> stage.processAll(PKG)).isInstanceOf(PortCallException.class);

		assertThat(drafts.findById("DRF-ISS-001-TICKET")).isPresent();
		assertThat(hasAnyRow("ISS-002", List.of("Q-2"))).isFalse();
	}

	@Test
	void issueStageBudgetExceededStopsSeedWithoutRows() {
		updates();
		issue2();
		rag().manualResult(List.of(new ClauseHit(M05, 0.9)));
		llm().enqueue(CallType.IMPACT, impact("", "관련 항목이 보이지 않는다."));
		llm().enqueueFailure(CallType.INFO_CHECK, new BudgetExceededException("예산 상한 도달"));

		assertThatThrownBy(() -> stage.processAll(PKG)).isInstanceOf(BudgetExceededException.class);

		assertThat(hasAnyRow("ISS-002", List.of("Q-2"))).isFalse();
	}

	@Test
	void ragFailureStopsIssueWithoutRows() {
		updates();
		issue2();
		rag().failWith(new PortCallException("RAG 시간 초과", new SocketTimeoutException()));
		llm().enqueue(CallType.IMPACT, impact("", "관련 항목이 보이지 않는다."));

		assertThatThrownBy(() -> stage.processAll(PKG)).isInstanceOf(PortCallException.class);

		assertThat(hasAnyRow("ISS-002", List.of("Q-2"))).isFalse();
	}

	@Test
	void issueStageResumesFromIssueWithoutTicket() {
		updates();
		issue1();
		issue2();
		scriptIssue1("CONFIRMED");
		stage.processIssue("ISS-001");
		scripts.reset();
		scriptIssue2();

		stage.processAll(PKG);

		assertThat(llm().calls(CallType.TICKET)).hasSize(1);
		assertThat(llm().calls(CallType.TICKET).get(0).user()).contains("로딩 화면에서 멈춤");
		assertThat(drafts.findById("DRF-ISS-002-TICKET")).isPresent();
	}

	@Test
	void processIssueReplacesPreviousRowsOfThatIssue() {
		updates();
		issue1();
		scriptIssue1("MISSING");
		stage.processIssue("ISS-001");
		scripts.reset();
		scriptIssue1("CONFIRMED");

		stage.processIssue("ISS-001");

		assertThat(drafts.findById("DRF-ISS-001-QUESTION")).isEmpty();
		assertThat(actions.findByIssueIdOrderBySeq("ISS-001")).hasSize(1);
		assertThat(infoChecks.findById(new PostInfoCheckId("Q-1", InfoKey.DEVICE)).orElseThrow().getStatus())
				.isEqualTo(InfoStatus.CONFIRMED);
	}

	@Test
	void processIssueInvalidatesSnapshotCache() {
		updates();
		issue1();
		scriptIssue1("MISSING");
		assertThat(snapshots.get(PKG).infoChecks()).isEmpty();

		stage.processIssue("ISS-001");

		assertThat(snapshots.get(PKG).infoChecks()).isNotEmpty();
	}

	// ---------------------------------------------------------------- 긴급도, 계정 기록, 조회

	@Test
	void fr48_urgencyOnlyDifferenceGivesSameDraftCount() {
		List<String> inputs = new java.util.ArrayList<>();
		int[] counts = new int[2];
		Urgency[] urgencies = {Urgency.HIGH, Urgency.LOW};
		for (int i = 0; i < 2; i++) {
			scripts.reset();
			data.reset();
			manual();
			updates();
			issue1();
			for (String postId : List.of("R-1", "Q-1")) {
				judgments.save(new PostJudgment(postId, TypeLabel.BUG, BugSymptom.HAS, "증상", urgencies[i], "이유", "단계",
						PostResult.ATTACHED, null, "ISS-001", "같은 증상", null));
			}
			snapshots.invalidateAll();
			scriptIssue1("MISSING");

			stage.processAll(PKG);

			counts[i] = drafts.findByIssueId("ISS-001").size();
			String all = llm().calls().stream().map(c -> c.system() + "\n" + c.user())
					.reduce("", (a, b) -> a + "\n---\n" + b);
			assertThat(all).doesNotContain("긴급").doesNotContainIgnoringCase("urgency");
			inputs.add(all);
		}
		assertThat(counts[0]).isEqualTo(counts[1]).isEqualTo(2);
		assertThat(inputs.get(0)).isEqualTo(inputs.get(1));
	}

	@Test
	void nfr03_noAccountRecordsInAnyCallInput() {
		updates();
		issue1();
		scriptIssue1("MISSING");

		stage.processAll(PKG);

		assertThat(llm().calls()).isNotEmpty();
		for (LlmCall call : llm().calls()) {
			String prompt = call.system() + "\n" + call.user();
			for (String word : ACCOUNT_WORDS) {
				assertThat(prompt).as(call.type().name()).doesNotContain(word);
			}
		}
	}

	@Test
	void savedRowsAreReadableByQueryApi() throws Exception {
		updates();
		issue1();
		scriptIssue1("MISSING");

		stage.processIssue("ISS-001");

		mvc.perform(get("/api/v1/issues/ISS-001").header("X-Visitor-Id", VISITOR))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.impact.relatedChangeItem.id").value("CHG-1"))
				.andExpect(jsonPath("$.impact.reason").value("이벤트 시작 뒤 제보가 늘었다."))
				.andExpect(jsonPath("$.actions[0].text").value("재현되면 개발팀에 전달한다."))
				.andExpect(jsonPath("$.actions[0].clause.id").value(M05))
				.andExpect(jsonPath("$.drafts.length()").value(2));
		mvc.perform(get("/api/v1/drafts/DRF-ISS-001-TICKET").header("X-Visitor-Id", VISITOR))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.editable.title").value("유료 구역 진입 시 타이틀 복귀"))
				.andExpect(jsonPath("$.editable.severity").value("HIGH"))
				.andExpect(jsonPath("$.locked.relatedChangeItem.id").value("CHG-1"));
		mvc.perform(get("/api/v1/drafts/DRF-ISS-001-QUESTION").header("X-Visitor-Id", VISITOR))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.editable.body").value("사용하시는 기기를 알려 주세요."))
				.andExpect(jsonPath("$.locked.clauses[0].id").value(M01));
	}

	@Test
	void unknownIssueIsIllegalArgument() {
		assertThatThrownBy(() -> stage.processIssue("ISS-404")).isInstanceOf(IllegalArgumentException.class);
	}
}
