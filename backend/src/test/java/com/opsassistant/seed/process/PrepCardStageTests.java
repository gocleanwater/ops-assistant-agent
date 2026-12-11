package com.opsassistant.seed.process;

import static com.opsassistant.seed.process.ProcessFixture.OTHER;
import static com.opsassistant.seed.process.ProcessFixture.PKG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.common.dto.BaseUpdateDto;
import com.opsassistant.common.dto.CountDto;
import com.opsassistant.common.type.ApprovalTargetType;
import com.opsassistant.common.type.BasisType;
import com.opsassistant.common.type.BugSymptom;
import com.opsassistant.common.type.ChangeKind;
import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.DecisionAction;
import com.opsassistant.common.type.DraftKind;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.MoveState;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.RunKind;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.StepName;
import com.opsassistant.common.type.StepStatus;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.UpdateKind;
import com.opsassistant.common.type.Urgency;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.draft.ApprovalRecord;
import com.opsassistant.draft.ApprovalRecordRepository;
import com.opsassistant.draft.Draft;
import com.opsassistant.draft.DraftRepository;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueImpact;
import com.opsassistant.issue.IssueImpactRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.prepcard.PrepCard;
import com.opsassistant.prepcard.PrepCardItem;
import com.opsassistant.prepcard.PrepCardItemRepository;
import com.opsassistant.prepcard.PrepCardRepository;
import com.opsassistant.replay.Run;
import com.opsassistant.replay.RunRepository;
import com.opsassistant.replay.RunStep;
import com.opsassistant.replay.RunStepRepository;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.ScriptedLlm;
import com.opsassistant.support.ScriptedRag;
import com.opsassistant.update.AppUpdate;
import com.opsassistant.update.AppUpdateRepository;
import com.opsassistant.update.ChangeItem;
import com.opsassistant.update.ChangeItemRepository;
import com.opsassistant.update.ReleaseNote;
import com.opsassistant.update.ReleaseNoteRepository;
import com.opsassistant.visitor.Visitor;
import com.opsassistant.visitor.VisitorPostMove;
import com.opsassistant.visitor.VisitorPostMoveRepository;
import com.opsassistant.visitor.VisitorRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** 준비 카드 생성 — 시드 처리 ⑥ (기능명세서 3.6, FR-07~10). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, ScriptedPortsConfig.class, ProcessFixture.class})
class PrepCardStageTests {

	static final String VISITOR = "dddddddd-dddd-dddd-dddd-dddddddddddd";
	static final String PLANNED = "UPD-pkg-3.3.0";
	static final String NOTE = "RN-pkg-3.3.0-r1";
	static final String CARD = "PRC-pkg-3.3.0-r1";
	static final String ITEM_EVENT = "CHG-pkg-3.3.0-01";
	static final String ITEM_FEATURE = "CHG-pkg-3.3.0-02";
	static final String PAST_EVENT = "CHG-pkg-3.1.0-01";
	static final String PAST_FEATURE = "CHG-pkg-3.1.0-02";
	static final String M06 = "prep#M-06";
	static final String M07 = "prep#M-07";

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	ProcessFixture data;
	@Autowired
	ScriptedPortsConfig.Scripts scripts;
	@Autowired
	PrepCardStage stage;
	@Autowired
	AppUpdateRepository updates;
	@Autowired
	ReleaseNoteRepository notes;
	@Autowired
	ChangeItemRepository changeItems;
	@Autowired
	IssueRepository issues;
	@Autowired
	IssueImpactRepository impacts;
	@Autowired
	ManualClauseRepository clauses;
	@Autowired
	PostRepository posts;
	@Autowired
	PostJudgmentRepository judgments;
	@Autowired
	PrepCardRepository cards;
	@Autowired
	PrepCardItemRepository items;
	@Autowired
	RunRepository runs;
	@Autowired
	RunStepRepository runSteps;
	@Autowired
	DraftRepository drafts;
	@Autowired
	ApprovalRecordRepository approvals;
	@Autowired
	VisitorRepository visitors;
	@Autowired
	VisitorPostMoveRepository moves;
	@Autowired
	FixedSnapshotProvider snapshots;
	@Autowired
	VisibleStateService visibleStates;
	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void setUp() {
		scripts.reset();
		data.reset();
		seed();
	}

	private ScriptedLlm llm() {
		return scripts.llm();
	}

	private ScriptedRag rag() {
		return scripts.rag();
	}

	// ---------------------------------------------------------------- 데이터

	/**
	 * pkg: 지난 업데이트 3.1.0(EVENT 'GLL 무료 체험 이벤트 시작', FEATURE '친구 목록'), 예정 업데이트 3.3.0(릴리스 노트 r1: EVENT
	 * '유료 구역 신규 이벤트', FEATURE '알림 설정 화면 변경'). 이슈 ISS-001 타이틀 복귀 오류(리뷰 2·문의 1, 관련 항목 EVENT),
	 * ISS-002 시간 갱신 실패(리뷰 1, 관련 항목 없음). other: ISS-900(관련 항목 EVENT).
	 */
	private void seed() {
		data.update("3.1.0", PKG, "2026-11-10");
		data.update("O-3.1.0", OTHER, "2026-11-10");
		changeItems.saveAll(List.of(
				new ChangeItem(PAST_EVENT, "3.1.0", null, ChangeKind.EVENT, "GLL 무료 체험 이벤트 시작", "유료 구역 무료 체험", true),
				new ChangeItem(PAST_FEATURE, "3.1.0", null, ChangeKind.FEATURE, "친구 목록 정렬", "정렬 기준 변경", true)));
		planned(PLANNED, "3.3.0", NOTE);
		changeItems.saveAll(List.of(
				new ChangeItem(ITEM_EVENT, PLANNED, NOTE, ChangeKind.EVENT, "유료 구역 신규 이벤트", "유료 구역에 새 이벤트 추가", true),
				new ChangeItem(ITEM_FEATURE, PLANNED, NOTE, ChangeKind.FEATURE, "알림 설정 화면 변경", "알림 설정 화면 정리", true)));

		data.issue("ISS-001", PKG, "타이틀 복귀 오류", "유료 구역에 들어가면 타이틀로 돌아간다");
		data.review("R-1", PKG, Market.JP, "2026-11-12", 1, "有料エリアでタイトルに戻る");
		data.review("R-2", PKG, Market.JP, "2026-11-13", 2, "タイトルに戻される");
		data.inquiry("Q-1", PKG, "2026-11-14", 3, "유료 구역에서 튕겨요");
		data.member("R-1", "ISS-001");
		data.member("R-2", "ISS-001");
		data.member("Q-1", "ISS-001");
		impacts.save(new IssueImpact("ISS-001", PAST_EVENT, "관련 가능성", false, List.of()));

		data.issue("ISS-002", PKG, "시간 갱신 실패", "시간이 갱신되지 않는다");
		data.review("R-3", PKG, Market.KR, "2026-11-12", 4, "시간이 안 바뀌어요");
		data.member("R-3", "ISS-002");
		impacts.save(new IssueImpact("ISS-002", null, "관련 항목 없음", false, List.of()));

		changeItems.save(new ChangeItem("CHG-other-01", "O-3.1.0", null, ChangeKind.EVENT, "다른 앱 이벤트", "다른 앱", true));
		data.issue("ISS-900", OTHER, "다른 앱 오류", "다른 앱에서 튕긴다");
		data.review("O-1", OTHER, Market.KR, "2026-11-12", 5, "다른 앱에서 튕겨요");
		data.member("O-1", "ISS-900");
		impacts.save(new IssueImpact("ISS-900", "CHG-other-01", "관련 가능성", false, List.of()));

		clauses.saveAll(List.of(
				new ManualClause(M06, "M-06", ClauseKind.CONDITION, "이벤트 점검", "유료 구역 이벤트는 입장 흐름을 점검한다.", null,
						List.of("REVIEW", "INQUIRY"), true),
				new ManualClause(M07, "M-07", ClauseKind.CONDITION, "설정 점검", "설정 화면 변경은 저장 동작을 점검한다.", null,
						List.of("REVIEW", "INQUIRY"), true)));
		snapshots.invalidateAll();
	}

	private void planned(String updateId, String label, String noteId) {
		updates.save(new AppUpdate(updateId, PKG, UpdateKind.VERSION, label, null, false, null, true, true));
		notes.save(new ReleaseNote(noteId, updateId, 1, "hash-" + noteId, false, true));
		snapshots.invalidateAll();
	}

	/** 이슈 하나와 글 하나(리뷰)를 더한다. relatedChangeItemId가 null이면 관련 항목 없음. */
	private void issueWithPost(String issueId, String postId, int order, String relatedChangeItemId) {
		data.issue(issueId, PKG, "이슈 " + issueId, "요약 " + issueId);
		data.review(postId, PKG, Market.KR, "2026-11-12", order, "본문 " + postId);
		data.member(postId, issueId);
		impacts.save(new IssueImpact(issueId, relatedChangeItemId, "이유", false, List.of()));
		snapshots.invalidateAll();
	}

	private ChangeItem item(String id) {
		return changeItems.findById(id).orElseThrow();
	}

	// ---------------------------------------------------------------- 대본

	static ObjectNode reply(String basisIssueId, List<String> clauseIds, String issueReason, String clauseReason) {
		ObjectNode n = JSON.createObjectNode();
		n.put("basisIssueId", basisIssueId);
		ArrayNode ids = n.putArray("basisClauseIds");
		clauseIds.forEach(ids::add);
		n.put("basisIssueReason", issueReason);
		n.put("basisClauseReason", clauseReason);
		n.putArray("expectedInquiries").add("유료 구역에 들어가면 튕겨요").add("이벤트 보상이 안 들어와요");
		n.put("preCheckRequest", "유료 구역 입장 흐름을 출시 전에 확인해 주세요.");
		n.put("answerTemplateKo", "불편을 드려 죄송합니다. 확인 중입니다.");
		n.put("answerTemplateJa", "ご不便をおかけして申し訳ありません。確認中です。");
		n.put("answerTemplateJaKo", "불편을 드려 죄송합니다. 확인 중입니다.");
		n.put("watchItem", "유료 구역 입장 뒤 타이틀 복귀 제보");
		return n;
	}

	static String json(ObjectNode n) {
		return JSON.writeValueAsString(n);
	}

	static String none() {
		return json(reply("", List.of(), "", ""));
	}

	static String pastIssue(String issueId) {
		return json(reply(issueId, List.of(), "같은 유료 구역 입장 흐름에서 타이틀 복귀가 있었다", ""));
	}

	private void enqueue(String first, String second) {
		llm().enqueue(CallType.PREP_ITEM, first);
		llm().enqueue(CallType.PREP_ITEM, second);
	}

	private PrepCardItem saved(String changeItemId) {
		return items.findByCardIdOrderBySeq(CARD).stream().filter(i -> i.getChangeItemId().equals(changeItemId))
				.findFirst().orElseThrow();
	}

	private int count(String table) {
		return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
	}

	// ---------------------------------------------------------------- FR-08 후보

	@Test
	void fr08_otherAppIssuesNeverCandidates() {
		rag().postsResult(List.of(new PostHit("O-1", 0.99), new PostHit("R-3", 0.5)));

		List<String> candidates = stage.candidates(PKG, item(ITEM_EVENT), Instant.now());

		assertThat(candidates).doesNotContain("ISS-900").containsExactly("ISS-002", "ISS-001");
		ScriptedRag.PostSearch search = rag().postSearches().get(0);
		assertThat(search.text()).isEqualTo("유료 구역 신규 이벤트\n유료 구역에 새 이벤트 추가");
		assertThat(search.packageId()).isEqualTo(PKG);
		assertThat(search.topK()).isEqualTo(8);
		assertThat(search.excludePostIds()).isEmpty();
	}

	@Test
	void fr08_issuesCreatedAfterBasisAtOrWithoutInitialPostsAreNeverCandidates() {
		issues.save(new Issue("ISS-003", PKG, "나중 이슈", "요약", IssueOrigin.FIXED, null,
				Instant.parse("2099-01-01T00:00:00Z")));
		data.review("R-4", PKG, Market.KR, "2026-11-12", 6, "본문");
		data.member("R-4", "ISS-003");
		impacts.save(new IssueImpact("ISS-003", PAST_EVENT, "이유", false, List.of()));
		data.issue("ISS-004", PKG, "빈 이슈", "요약");
		impacts.save(new IssueImpact("ISS-004", PAST_EVENT, "이유", false, List.of()));
		// 재생 대기 글만 있는 이슈(고정 소속 없음)
		issues.save(new Issue("ISS-005", PKG, "재생 이슈", "요약", IssueOrigin.PENDING_REPLAY, null,
				Instant.parse("2026-12-01T00:00:00Z")));
		pendingPost("P-1", "ISS-005");
		impacts.save(new IssueImpact("ISS-005", PAST_EVENT, "이유", false, List.of()));
		rag().postsResult(List.of(new PostHit("R-4", 0.9), new PostHit("P-1", 0.8)));

		List<String> candidates = stage.candidates(PKG, item(ITEM_EVENT), Instant.parse("2050-01-01T00:00:00Z"));

		assertThat(candidates).containsExactly("ISS-001");
	}

	private void pendingPost(String postId, String issueId) {
		posts.save(new Post(postId, Channel.INQUIRY, PKG, null, "ko", LocalDate.parse("2026-11-20"), null, null,
				"재생 대기 문의", null, SeedRole.PENDING, null, true, true, null));
		judgments.save(new PostJudgment(postId, TypeLabel.BUG, BugSymptom.HAS, "증상", Urgency.NORMAL, "이유", "단계",
				PostResult.ATTACHED, null, issueId, "같은 증상", null));
		snapshots.invalidateAll();
	}

	@Test
	void fr08_candidatesSameRegardlessOfVisitorApprovals() {
		rag().postsResult(List.of(new PostHit("R-3", 0.9), new PostHit("R-1", 0.4)));
		Instant basisAt = Instant.now();
		List<String> before = stage.candidates(PKG, item(ITEM_EVENT), basisAt);

		visitors.save(new Visitor(VISITOR, Instant.now(), Instant.now()));
		ObjectNode body = JSON.createObjectNode().put("title", "티켓");
		drafts.save(new Draft(DraftStep.ticketId("ISS-001"), DraftKind.TICKET, "ISS-001", null, "ko", body));
		approvals.save(new ApprovalRecord(VISITOR, ApprovalTargetType.DRAFT, DraftStep.ticketId("ISS-001"), null,
				DecisionAction.APPROVE, false, body, JSON.createObjectNode(), JSON.createObjectNode(), "cv", null, null,
				Instant.now(), false));
		moves.save(new VisitorPostMove(VISITOR, "R-3", "ISS-002", null, MoveState.OTHER, Instant.now()));
		moves.save(new VisitorPostMove(VISITOR, "R-1", "ISS-001", null, MoveState.OTHER, Instant.now()));
		moves.save(new VisitorPostMove(VISITOR, "R-2", "ISS-001", null, MoveState.OTHER, Instant.now()));
		moves.save(new VisitorPostMove(VISITOR, "Q-1", "ISS-001", null, MoveState.OTHER, Instant.now()));
		snapshots.invalidateAll();

		assertThat(stage.candidates(PKG, item(ITEM_EVENT), basisAt)).isEqualTo(before)
				.containsExactly("ISS-002", "ISS-001");
	}

	@Test
	void fr08_paidZoneItemCandidatesIncludeDemoIssueWithinMax() {
		List<PostHit> hits = new ArrayList<>();
		hits.add(new PostHit("R-1", 0.6));
		for (int i = 10; i < 18; i++) {
			issueWithPost("ISS-0" + i, "U-" + i, 100 + i, i % 2 == 0 ? PAST_EVENT : PAST_FEATURE);
			hits.add(new PostHit("U-" + i, 0.5 - i * 0.01));
		}
		rag().postsResult(hits);

		List<String> candidates = stage.candidates(PKG, item(ITEM_EVENT), Instant.now());

		assertThat(candidates).hasSizeLessThanOrEqualTo(5).contains("ISS-001");
	}

	@Test
	void fr08_candidatesSimilarFirstThenSameKindDedupedCapped() {
		issueWithPost("ISS-003", "U-3", 13, PAST_FEATURE);
		issueWithPost("ISS-004", "U-4", 14, PAST_EVENT);
		issueWithPost("ISS-005", "U-5", 15, null);
		issueWithPost("ISS-006", "U-6", 16, PAST_EVENT);
		issueWithPost("ISS-007", "U-7", 17, PAST_EVENT);
		issueWithPost("ISS-008", "U-8", 18, PAST_FEATURE);
		data.review("U-3b", PKG, Market.KR, "2026-11-12", 19, "본문");
		data.member("U-3b", "ISS-003");
		rag().postsResult(List.of(
				new PostHit("U-3b", 0.5), // ISS-003의 낮은 점수(중복)
				new PostHit("U-5", 0.7),
				new PostHit("R-2", 0.7), // ISS-001: 점수가 같으면 이슈 ID 순
				new PostHit("U-3", 0.9),
				new PostHit("O-1", 0.95), // 다른 앱
				new PostHit("NO-SUCH-POST", 0.99)));

		List<String> candidates = stage.candidates(PKG, item(ITEM_EVENT), Instant.now());

		// ① 비슷한 글: ISS-003(0.9), ISS-001(0.7), ISS-005(0.7) ② 같은 종류(EVENT): ISS-001(중복), ISS-004, ISS-006, ISS-007 → 5개
		assertThat(candidates).containsExactly("ISS-003", "ISS-001", "ISS-005", "ISS-004", "ISS-006");
	}

	// ---------------------------------------------------------------- FR-09 근거 표시

	@Test
	void fr09_outOfCandidateIssueOnlyIsNone() {
		rag().postsResult(List.of(new PostHit("R-1", 0.9)));
		enqueue(json(reply("ISS-900", List.of(), "다른 앱에서 비슷했다", "")), none());

		stage.processAll(PKG);

		PrepCardItem item = saved(ITEM_EVENT);
		assertThat(item.getBasisType()).isEqualTo(BasisType.NONE);
		assertThat(item.getBasisIssueId()).isNull();
		assertThat(item.getBasisClauseIds()).isEmpty();
		assertThat(item.getBasisReason()).isNull();
		assertThat(item.getBasisCounts()).isNull();
	}

	@Test
	void fr09_outOfCandidateIssuePlusValidClauseIsManual() {
		rag().postsResult(List.of(new PostHit("R-1", 0.9)));
		rag().manualResult(List.of(new ClauseHit(M06, 0.8)));
		enqueue(json(reply("ISS-999", List.of(M06), "이유", "유료 구역 이벤트 점검 조항이다")), none());

		stage.processAll(PKG);

		PrepCardItem item = saved(ITEM_EVENT);
		assertThat(item.getBasisType()).isEqualTo(BasisType.MANUAL);
		assertThat(item.getBasisIssueId()).isNull();
		assertThat(item.getBasisClauseIds()).containsExactly(M06);
		assertThat(item.getBasisReason()).isEqualTo("유료 구역 이벤트 점검 조항이다");
		assertThat(item.getBasisCounts()).isNull();
	}

	@Test
	void fr09_candidateIssueWithBlankReasonIsDropped() {
		rag().postsResult(List.of(new PostHit("R-1", 0.9)));
		rag().manualResult(List.of(new ClauseHit(M06, 0.8)));
		enqueue(json(reply("ISS-001", List.of(M06), "  ", "")), none());

		stage.processAll(PKG);

		PrepCardItem item = saved(ITEM_EVENT);
		assertThat(item.getBasisType()).isEqualTo(BasisType.NONE);
		assertThat(item.getBasisIssueId()).isNull();
		assertThat(item.getBasisClauseIds()).isEmpty();
	}

	@Test
	void fr09_blankIssueReasonButClauseReasonIsManual() {
		rag().postsResult(List.of(new PostHit("R-1", 0.9)));
		rag().manualResult(List.of(new ClauseHit(M06, 0.8)));
		enqueue(json(reply("ISS-001", List.of(M06), "", "유료 구역 이벤트 점검 조항이다")), none());

		stage.processAll(PKG);

		PrepCardItem item = saved(ITEM_EVENT);
		assertThat(item.getBasisType()).isEqualTo(BasisType.MANUAL);
		assertThat(item.getBasisIssueId()).isNull();
		assertThat(item.getBasisClauseIds()).containsExactly(M06);
	}

	@Test
	void pastIssueKeepsValidClausesAndIssueReason() {
		rag().postsResult(List.of(new PostHit("R-1", 0.9)));
		rag().manualResult(List.of(new ClauseHit(M06, 0.8)));
		enqueue(json(reply("ISS-001", List.of(M06, M06), "같은 입장 흐름", "점검 조항")), none());

		stage.processAll(PKG);

		PrepCardItem item = saved(ITEM_EVENT);
		assertThat(item.getBasisType()).isEqualTo(BasisType.PAST_ISSUE);
		assertThat(item.getBasisIssueId()).isEqualTo("ISS-001");
		assertThat(item.getBasisClauseIds()).containsExactly(M06);
		assertThat(item.getBasisReason()).isEqualTo("같은 입장 흐름");
		PrepCardItem second = saved(ITEM_FEATURE);
		assertThat(second.getBasisType()).isEqualTo(BasisType.NONE);
	}

	@Test
	void prepUnknownClauseIdFromRagIsDropped() {
		rag().manualResult(List.of(new ClauseHit("manual#UNKNOWN", 0.9), new ClauseHit(M06, 0.8)));
		enqueue(json(reply("", List.of("manual#UNKNOWN", M06), "", "점검 조항")), none());

		stage.processAll(PKG);

		LlmCall call = llm().calls(CallType.PREP_ITEM).get(0);
		assertThat(call.user()).contains(M06).doesNotContain("manual#UNKNOWN");
		assertThat(rag().manualQueries().get(0)).isEqualTo("유료 구역 신규 이벤트\n유료 구역에 새 이벤트 추가");
		PrepCardItem item = saved(ITEM_EVENT);
		assertThat(item.getBasisType()).isEqualTo(BasisType.MANUAL);
		assertThat(item.getBasisClauseIds()).containsExactly(M06);
	}

	// ---------------------------------------------------------------- FR-10 "예측"과 건수

	@Test
	void fr10_savedCardHasNoWordYecheuk() {
		rag().postsResult(List.of(new PostHit("R-1", 0.9)));
		ObjectNode bad = reply("ISS-001", List.of(), "같은 흐름", "");
		bad.put("watchItem", "예측: 타이틀 복귀가 늘 수 있다");
		llm().enqueue(CallType.PREP_ITEM, json(bad));
		llm().enqueue(CallType.PREP_ITEM, pastIssue("ISS-001"));
		llm().enqueue(CallType.PREP_ITEM, none());

		stage.processAll(PKG);

		List<LlmCall> calls = llm().calls(CallType.PREP_ITEM);
		assertThat(calls).hasSize(3);
		assertThat(calls.get(1).user()).startsWith(calls.get(0).user()).contains("앞 응답에 '예측'이 있었다");
		List<String> stored = new ArrayList<>();
		stored.addAll(jdbc.queryForList("SELECT narrative::text FROM prep_card_item", String.class));
		stored.addAll(jdbc.queryForList("SELECT coalesce(basis_reason, '') FROM prep_card_item", String.class));
		stored.addAll(jdbc.queryForList("SELECT coalesce(basis_counts::text, '') FROM prep_card_item", String.class));
		stored.addAll(jdbc.queryForList("SELECT summary FROM run_step", String.class));
		assertThat(stored).isNotEmpty().allSatisfy(text -> assertThat(text).doesNotContain("예측"));
		assertThat(saved(ITEM_EVENT).getNarrative().get("watchItem").asString()).isEqualTo("유료 구역 입장 뒤 타이틀 복귀 제보");
	}

	@Test
	void fr10_predictionWordRetriedThenStageFails() {
		ObjectNode bad = reply("", List.of(), "", "");
		bad.putArray("expectedInquiries").add("출시 뒤 문의가 늘 것으로 예측된다");
		llm().enqueue(CallType.PREP_ITEM, json(bad));
		llm().enqueue(CallType.PREP_ITEM, json(bad));

		assertThatThrownBy(() -> stage.processAll(PKG)).isInstanceOf(PrepCardStageException.class)
				.hasMessageContaining(CARD);

		assertThat(llm().calls(CallType.PREP_ITEM)).hasSize(2);
		assertThat(count("prep_card")).isZero();
		assertThat(count("prep_card_item")).isZero();
		assertThat(count("run")).isZero();
		assertThat(count("run_step")).isZero();
	}

	@Test
	void malformedRetryThenPredictionGetsOwnRetry() {
		ObjectNode bad = reply("", List.of(), "", "");
		bad.put("watchItem", "예측: 문의가 늘 수 있다");
		llm().enqueue(CallType.PREP_ITEM, "{\"basisIssueId\":\"\"}");
		llm().enqueue(CallType.PREP_ITEM, json(bad));
		llm().enqueue(CallType.PREP_ITEM, none());
		llm().enqueue(CallType.PREP_ITEM, none());

		stage.processAll(PKG);

		List<LlmCall> calls = llm().calls(CallType.PREP_ITEM);
		assertThat(calls).hasSize(4);
		assertThat(calls.get(1).user()).doesNotContain("앞 응답에 '예측'이 있었다");
		assertThat(calls.get(2).user()).contains("앞 응답에 '예측'이 있었다");
		assertThat(count("prep_card")).isEqualTo(1);
	}

	@Test
	void predictionRetryThenMalformedGetsOwnRetry() {
		ObjectNode bad = reply("", List.of(), "", "");
		bad.put("watchItem", "예측: 문의가 늘 수 있다");
		llm().enqueue(CallType.PREP_ITEM, json(bad));
		llm().enqueue(CallType.PREP_ITEM, "{\"basisIssueId\":\"\"}");
		llm().enqueue(CallType.PREP_ITEM, none());
		llm().enqueue(CallType.PREP_ITEM, none());

		stage.processAll(PKG);

		assertThat(llm().calls(CallType.PREP_ITEM)).hasSize(4);
		assertThat(count("prep_card")).isEqualTo(1);
	}

	@Test
	void basisCountsCopiedFromFixedData() {
		pendingPost("P-1", "ISS-001"); // 재생 대기 글은 근거 건수에 들어가지 않는다.
		rag().postsResult(List.of(new PostHit("R-1", 0.9)));
		enqueue(pastIssue("ISS-001"), none());

		stage.processAll(PKG);

		FixedSnapshot s = snapshots.get(PKG);
		IssueAggregate expected = IssueAggregator.aggregate("ISS-001", VisibleState.basis(s), s, visibleStates.rules());
		JsonNode counts = saved(ITEM_EVENT).getBasisCounts();
		assertThat(counts.propertyNames()).containsExactlyInAnyOrder("baseUpdate", "counts", "channelCounts");
		assertThat(counts.get("baseUpdate")).isEqualTo(JSON.valueToTree(BaseUpdateDto.from(expected.baseUpdate())));
		assertThat(counts.get("baseUpdate").get("id").asString()).isEqualTo("3.1.0");
		assertThat(counts.get("counts")).isEqualTo(
				JSON.valueToTree(expected.counts().stream().map(CountDto::from).toList()));
		assertThat(counts.get("counts")).hasSize(2);
		assertThat(counts.get("counts").get(0).get("market").asString()).isEqualTo("JP");
		assertThat(counts.get("counts").get(0).get("after").get("related").asInt()).isEqualTo(2);
		assertThat(counts.get("counts").get(0).get("after").get("from").isString()).isTrue();
		assertThat(counts.get("channelCounts").get("review").asInt()).isEqualTo(2);
		assertThat(counts.get("channelCounts").get("inquiry").asInt()).isEqualTo(1);

		// 고정 데이터가 나중에 바뀌어도 저장한 복사본은 그대로다.
		data.moveMembership("R-2", "ISS-002");
		assertThat(saved(ITEM_EVENT).getBasisCounts()).isEqualTo(counts);
	}

	// ---------------------------------------------------------------- 실패와 재개

	@Test
	void prepRagFailureStopsSeed() {
		rag().failWith(new PortCallException("RAG 시간 초과", null));

		assertThatThrownBy(() -> stage.processAll(PKG)).isInstanceOf(PortCallException.class);

		assertThat(llm().callCount()).isZero();
		assertThat(count("prep_card")).isZero();
		assertThat(count("run")).isZero();
	}

	@Test
	void prepClaudeFailureStopsSeed() {
		llm().enqueue(CallType.PREP_ITEM, pastIssue("ISS-001"));
		llm().enqueueFailure(CallType.PREP_ITEM, new PortCallException("Claude 시간 초과", null));

		assertThatThrownBy(() -> stage.processAll(PKG)).isInstanceOf(PortCallException.class);

		assertThat(count("prep_card")).isZero();
		assertThat(count("prep_card_item")).isZero();
		assertThat(count("run")).isZero();
	}

	@Test
	void prepMalformedReplyTwiceStopsSeed() {
		llm().enqueue(CallType.PREP_ITEM, "{\"basisIssueId\":\"\"}");
		llm().enqueue(CallType.PREP_ITEM, "{\"watchItem\":3}");

		assertThatThrownBy(() -> stage.processAll(PKG)).isInstanceOf(PortCallException.class);

		assertThat(count("prep_card")).isZero();
	}

	@Test
	void prepStageResumesFromUnsavedCard() {
		String second = "UPD-pkg-3.4.0";
		planned(second, "3.4.0", "RN-pkg-3.4.0-r1");
		changeItems.save(new ChangeItem("CHG-pkg-3.4.0-01", second, "RN-pkg-3.4.0-r1", ChangeKind.GACHA, "새 가챠",
				"한정 가챠", true));
		enqueue(none(), none());
		llm().enqueueFailure(CallType.PREP_ITEM, new PortCallException("Claude 시간 초과", null));

		assertThatThrownBy(() -> stage.processAll(PKG)).isInstanceOf(PortCallException.class);
		assertThat(cards.findAll()).extracting(PrepCard::getId).containsExactly(CARD);
		Instant firstBasisAt = cards.findById(CARD).orElseThrow().getBasisAt();

		llm().enqueue(CallType.PREP_ITEM, none());
		List<String> done = stage.processAll(PKG);

		assertThat(done).containsExactly("PRC-pkg-3.4.0-r1");
		assertThat(llm().calls(CallType.PREP_ITEM)).hasSize(4);
		assertThat(llm().calls(CallType.PREP_ITEM).get(3).user()).contains("새 가챠");
		assertThat(cards.findById(CARD).orElseThrow().getBasisAt()).isEqualTo(firstBasisAt);
		assertThat(items.findByCardIdOrderBySeq("PRC-pkg-3.4.0-r1")).hasSize(1);
		assertThat(stage.processAll(PKG)).isEmpty();
	}

	// ---------------------------------------------------------------- 저장 모양과 과정

	@Test
	void prepRunHasFourSteps() {
		rag().postsResult(List.of(new PostHit("R-1", 0.9)));
		enqueue(pastIssue("ISS-001"), none());

		assertThat(stage.processAll(PKG)).containsExactly(CARD);

		PrepCard card = cards.findById(CARD).orElseThrow();
		assertThat(card.getReleaseNoteId()).isEqualTo(NOTE);
		assertThat(card.getBasisAt()).isNotNull();
		Run run = runs.findByPrepCardId(CARD).orElseThrow();
		assertThat(run.getId()).isEqualTo(PrepCardStage.runId(CARD));
		assertThat(run.getKind()).isEqualTo(RunKind.PREP_CARD);
		assertThat(run.getPostId()).isNull();
		assertThat(run.getModel()).isEqualTo("scripted");
		assertThat(run.getInputTokens()).isEqualTo(200);
		assertThat(run.getOutputTokens()).isEqualTo(40);
		List<RunStep> steps = runSteps.findByIdRunIdOrderByIdSeq(run.getId());
		assertThat(steps).extracting(RunStep::getStep).containsExactly(StepName.READ_NOTE, StepName.FIND_ISSUES,
				StepName.PICK_BASIS, StepName.BUILD_CARD);
		assertThat(steps).extracting(RunStep::getStatus).containsOnly(StepStatus.DONE);
		assertThat(steps).extracting(RunStep::getGapMs).allSatisfy(g -> assertThat(g).isNotNegative());
		assertThat(steps.get(0).getSummary()).contains("2개").contains("유료 구역 신규 이벤트").contains("알림 설정 화면 변경");
		assertThat(steps.get(1).getSummary()).contains("유료 구역 신규 이벤트").contains("타이틀 복귀 오류");
		assertThat(steps.get(2).getSummary()).contains("지난 이슈").contains("근거 없음");
		assertThat(steps.get(3).getSummary()).contains("2개");
	}

	@Test
	void savedItemsKeepChangeItemOrderAndNarrativeKeys() {
		rag().postsResult(List.of(new PostHit("R-1", 0.9)));
		enqueue(pastIssue("ISS-001"), none());

		stage.processAll(PKG);

		List<PrepCardItem> saved = items.findByCardIdOrderBySeq(CARD);
		assertThat(saved).extracting(PrepCardItem::getChangeItemId).containsExactly(ITEM_EVENT, ITEM_FEATURE);
		assertThat(saved).extracting(PrepCardItem::getSeq).containsExactly(1, 2);
		assertThat(saved).extracting(PrepCardItem::getId).containsExactly("PCI-pkg-3.3.0-r1-01", "PCI-pkg-3.3.0-r1-02");
		JsonNode narrative = saved.get(0).getNarrative();
		assertThat(narrative.propertyNames()).containsExactlyInAnyOrder("expectedInquiries", "preCheckRequest",
				"answerTemplateKo", "answerTemplateJa", "answerTemplateJaKo", "watchItem");
		assertThat(narrative.get("expectedInquiries")).hasSize(2);
		assertThat(narrative.get("answerTemplateJa").asString()).isEqualTo("ご不便をおかけして申し訳ありません。確認中です。");
		LlmCall first = llm().calls(CallType.PREP_ITEM).get(0);
		assertThat(first.user()).contains("<release_note>유료 구역 신규 이벤트").contains("이슈 ID: ISS-001")
				.contains("GLL 무료 체험 이벤트 시작").doesNotContain("ISS-900");
	}
}
