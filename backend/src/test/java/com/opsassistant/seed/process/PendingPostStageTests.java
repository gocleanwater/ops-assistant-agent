package com.opsassistant.seed.process;

import static com.opsassistant.seed.process.IssueStageTests.actionList;
import static com.opsassistant.seed.process.IssueStageTests.info;
import static com.opsassistant.seed.process.IssueStageTests.keys;
import static com.opsassistant.seed.process.IssueStageTests.question;
import static com.opsassistant.seed.process.IssueStageTests.ticket;
import static com.opsassistant.seed.process.IssueStageTests.ticketNode;
import static com.opsassistant.seed.process.ProcessFixture.PKG;
import static com.opsassistant.seed.process.ProcessFixture.attach;
import static com.opsassistant.seed.process.ProcessFixture.bug;
import static com.opsassistant.seed.process.ProcessFixture.newIssue;
import static com.opsassistant.seed.process.ProcessFixture.summary;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.DraftKind;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.StepName;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.draft.Draft;
import com.opsassistant.draft.DraftRepository;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueMembershipRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostInfoCheck;
import com.opsassistant.post.PostInfoCheckRepository;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.replay.RunRepository;
import com.opsassistant.replay.RunStep;
import com.opsassistant.replay.RunStepRepository;
import com.opsassistant.seed.SeedCommandException;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.verify.SeedVerifier;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.ScriptedLlm;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** 재생 대기 글 — 시드 처리 ⑤ (기능명세서 3.5, FR-20, FR-17, NFR-11). */
@SpringBootTest
@Import({EmbeddedPostgresConfig.class, ScriptedPortsConfig.class, ProcessFixture.class})
class PendingPostStageTests {

	static final String M01 = "bug-report#M-01"; // DEVICE, 문의만
	static final String M02 = "bug-report#M-02"; // APP_VERSION
	static final String M04 = "bug-report#M-04"; // REPRO_STEPS
	static final String M05 = "bug-report#M-05"; // HANDOFF

	@Autowired
	ProcessFixture data;
	@Autowired
	ScriptedPortsConfig.Scripts scripts;
	@Autowired
	PendingPostStage stage;
	@Autowired
	PostRepository posts;
	@Autowired
	PostJudgmentRepository judgments;
	@Autowired
	IssueRepository issues;
	@Autowired
	IssueMembershipRepository memberships;
	@Autowired
	PostInfoCheckRepository infoChecks;
	@Autowired
	DraftRepository drafts;
	@Autowired
	ManualClauseRepository clauses;
	@Autowired
	RunRepository runs;
	@Autowired
	RunStepRepository runSteps;
	@Autowired
	FixedSnapshotProvider snapshots;
	@Autowired
	VisibleStateService visibleStates;
	@Autowired
	SeedVerifier verifier;

	@BeforeEach
	void setUp() {
		scripts.reset();
		data.reset();
		clauses.saveAll(List.of(
				new ManualClause(M01, "M-01", ClauseKind.REQUIRED_INFO, "기기", "기기 이름을 받는다.", InfoKey.DEVICE,
						List.of("INQUIRY"), true),
				new ManualClause(M02, "M-02", ClauseKind.REQUIRED_INFO, "앱 버전", "앱 버전을 받는다.", InfoKey.APP_VERSION,
						List.of("REVIEW", "INQUIRY"), true),
				new ManualClause(M04, "M-04", ClauseKind.REQUIRED_INFO, "재현 절차", "재현 절차를 받는다.",
						InfoKey.REPRO_STEPS, List.of("REVIEW", "INQUIRY"), true),
				new ManualClause(M05, "M-05", ClauseKind.HANDOFF, "개발팀 전달", "재현되면 개발팀에 전달한다.", null,
						List.of("REVIEW", "INQUIRY"), true)));
		// 고정 이슈 두 개: ISS-001(Q-1), ISS-002(Q-2)
		data.issue("ISS-001", PKG, "타이틀 복귀 오류", "유료 구역에서 타이틀로 돌아감");
		data.inquiry("Q-1", PKG, "2026-11-20", 1, "유료 구역에서 튕겨요");
		data.member("Q-1", "ISS-001");
		data.issue("ISS-002", PKG, "시간 갱신 실패", "남은 시간이 갱신되지 않음");
		data.inquiry("Q-2", PKG, "2026-11-21", 2, "시간이 안 바뀌어요");
		data.member("Q-2", "ISS-002");
		snapshots.invalidateAll();
	}

	private ScriptedLlm llm() {
		return scripts.llm();
	}

	private void pending(String id, String body) {
		posts.save(new Post(id, Channel.INQUIRY, PKG, null, "ko", LocalDate.parse("2026-11-26"), null, null, body,
				null, SeedRole.PENDING, null, true, true, null));
		snapshots.invalidateAll();
	}

	/** 붙는 재생 대기 글 한 건의 대본: 유형 → 묶기 → 요약 → 필수 정보 확인. */
	private void scriptAttach(String issueId, String newSummary) {
		llm().enqueue(CallType.TYPE_JUDGE, bug("유료 구역에 들어가면 튕김"));
		llm().enqueue(CallType.GROUPING, attach(issueId));
		llm().enqueue(CallType.SUMMARY, summary(newSummary));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "MISSING", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
	}

	/** 새 이슈를 만드는 재생 대기 글의 대본: 유형 → 묶기 → 요약 → (이슈) 필수 정보 → 할 일 → 티켓 → 확인 질문. */
	private void scriptNew(String title, String newSummary) {
		llm().enqueue(CallType.TYPE_JUDGE, bug("로그인하면 멈춤"));
		llm().enqueue(CallType.GROUPING, newIssue(title));
		llm().enqueue(CallType.SUMMARY, summary(newSummary));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "MISSING", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));
		llm().enqueue(CallType.ACTIONS, actionList());
		llm().enqueue(CallType.TICKET, ticket());
		llm().enqueue(CallType.QUESTION, question("사용하시는 기기를 알려 주세요."));
	}

	private String line(String postId, StepName step) {
		String runId = runs.findByPostId(postId).orElseThrow().getId();
		return runSteps.findByIdRunIdOrderByIdSeq(runId).stream().filter(s -> s.getStep() == step)
				.map(RunStep::getSummary).findFirst().orElseThrow();
	}

	private int fixedInquiryCount(String issueId) {
		FixedSnapshot s = snapshots.get(PKG);
		return IssueAggregator.aggregate(issueId, VisibleState.basis(s), s, visibleStates.rules()).channelCounts()
				.inquiry();
	}

	// ---------------------------------------------------------------- 3.5

	@Test
	void pendingPostNotInFixedMembership() {
		pending("Q-101", "유료 구역 들어가면 튕겨요");
		scriptAttach("ISS-001", "유료 구역에 들어가면 튕기고 타이틀로 돌아감");

		PostOutcome out = stage.processOne("Q-101");

		assertThat(out.result()).isEqualTo(PostResult.ATTACHED);
		assertThat(out.issueId()).isEqualTo("ISS-001");
		PostJudgment j = judgments.findById("Q-101").orElseThrow();
		assertThat(j.getResult()).isEqualTo(PostResult.ATTACHED);
		assertThat(j.getIssueId()).isEqualTo("ISS-001");
		assertThat(memberships.findById("Q-101")).isEmpty();
		// 고정 데이터의 건수는 그대로, 재생 과정의 줄은 그 글이 붙은 뒤의 건수
		assertThat(fixedInquiryCount("ISS-001")).isEqualTo(1);
		assertThat(line("Q-101", StepName.ISSUE_UPDATE)).isEqualTo("가상 문의 1건 → 2건");
		// 재생한 방문자에게는 붙어 보인다
		FixedSnapshot s = snapshots.get(PKG);
		VisibleState replayed = VisibleState.of(s, List.of(new com.opsassistant.counting.ReplayFact("Q-101")),
				List.of(), List.of());
		assertThat(replayed.postsOf("ISS-001")).extracting(p -> p.id()).containsExactlyInAnyOrder("Q-1", "Q-101");
		assertThat(VisibleState.basis(s).postsOf("ISS-001")).extracting(p -> p.id()).containsExactly("Q-1");
	}

	@Test
	void issueSummaryAfterSaved() {
		drafts.save(new Draft(DraftStep.ticketId("ISS-001"), DraftKind.TICKET, "ISS-001", null, null, ticketNode()));
		drafts.save(new Draft(DraftStep.questionId("ISS-001"), DraftKind.QUESTION, "ISS-001", null, null,
				tools.jackson.databind.node.JsonNodeFactory.instance.objectNode().put("body", "고정 질문")));
		pending("Q-101", "유료 구역 들어가면 튕겨요");
		scriptAttach("ISS-001", "유료 구역에 들어가면 튕기고 타이틀로 돌아감");

		stage.processOne("Q-101");

		assertThat(judgments.findById("Q-101").orElseThrow().getIssueSummaryAfter())
				.isEqualTo("유료 구역에 들어가면 튕기고 타이틀로 돌아감");
		// 고정 이슈의 요약과 초안은 건드리지 않는다
		assertThat(issues.findById("ISS-001").orElseThrow().getSummary()).isEqualTo("유료 구역에서 타이틀로 돌아감");
		assertThat(drafts.findByIssueId("ISS-001")).extracting(Draft::getKind)
				.containsExactlyInAnyOrder(DraftKind.TICKET, DraftKind.QUESTION);
		assertThat(drafts.findById(DraftStep.questionId("ISS-001")).orElseThrow().getNarrative().get("body")
				.asString()).isEqualTo("고정 질문");
	}

	@Test
	void pendingPostInfoChecksSaved() {
		pending("Q-101", "유료 구역 들어가면 튕겨요");
		scriptAttach("ISS-001", "새 요약");

		stage.processOne("Q-101");

		Map<InfoKey, InfoStatus> rows = infoChecks.findByIdPostId("Q-101").stream()
				.collect(Collectors.toMap(PostInfoCheck::getInfoKey, PostInfoCheck::getStatus));
		assertThat(rows).containsExactlyInAnyOrderEntriesOf(Map.of(InfoKey.DEVICE, InfoStatus.MISSING,
				InfoKey.APP_VERSION, InfoStatus.CONFIRMED, InfoKey.REPRO_STEPS, InfoStatus.CONFIRMED));
		assertThat(llm().calls(CallType.INFO_CHECK)).hasSize(1);
		// 고정 이슈의 다른 글의 확인 행은 만들지 않는다
		assertThat(infoChecks.findByIdPostId("Q-1")).isEmpty();
	}

	@Test
	void pendingNewIssueIsPendingReplayOrigin() {
		pending("Q-101", "로그인하면 멈춰요");
		scriptNew("로그인 멈춤", "로그인하면 화면이 멈춤");

		PostOutcome out = stage.processOne("Q-101");

		assertThat(out.result()).isEqualTo(PostResult.NEW_ISSUE);
		Issue created = issues.findById(out.issueId()).orElseThrow();
		assertThat(created.getOrigin()).isEqualTo(IssueOrigin.PENDING_REPLAY);
		assertThat(created.getVisitorId()).isNull();
		assertThat(created.getTitle()).isEqualTo("로그인 멈춤");
		assertThat(created.getSummary()).isEqualTo("로그인하면 화면이 멈춤");
		assertThat(out.issueId()).isEqualTo("ISS-003");
		PostJudgment j = judgments.findById("Q-101").orElseThrow();
		assertThat(j.getIssueId()).isEqualTo(created.getId());
		assertThat(j.getIssueSummaryAfter()).isEqualTo("로그인하면 화면이 멈춤");
		assertThat(memberships.findById("Q-101")).isEmpty();
		assertThat(memberships.findByIssueId(created.getId())).isEmpty();
		// 재생하지 않은 방문자에게는 보이지 않는다
		assertThat(VisibleState.basis(snapshots.get(PKG)).isIssueVisible(created.getId())).isFalse();
	}

	@Test
	void pendingNewIssueHasDrafts() {
		pending("Q-101", "로그인하면 멈춰요");
		scriptNew("로그인 멈춤", "로그인하면 화면이 멈춤");

		PostOutcome out = stage.processOne("Q-101");

		List<Draft> created = drafts.findByIssueId(out.issueId());
		assertThat(created).extracting(Draft::getKind).containsExactlyInAnyOrder(DraftKind.TICKET, DraftKind.QUESTION);
		assertThat(drafts.findById(DraftStep.questionId(out.issueId())).orElseThrow().getNarrative().get("body")
				.asString()).isEqualTo("사용하시는 기기를 알려 주세요.");
		// 그 글의 확인 행도 저장된다(DEVICE 미확인이라 확인 질문이 생겼다)
		assertThat(infoChecks.findByIdPostId("Q-101")).hasSize(3);
		// 티켓 입력에는 재생 대기 글의 증상이 들어간다
		assertThat(llm().calls(CallType.TICKET).getFirst().user()).contains("로그인하면 멈춤");
	}

	@Test
	void pendingPostsProcessedIndependently() {
		pending("Q-101", "고유본문하나 유료 구역 튕김");
		pending("Q-102", "로그인하면 멈춰요");
		pending("Q-103", "시간이 갱신이 안 돼요");
		scriptAttach("ISS-001", "바뀐 요약 하나");
		scriptNew("다른 오류", "로그인하면 화면이 멈춤");
		llm().enqueue(CallType.TYPE_JUDGE, bug("시간 갱신 실패"));
		llm().enqueue(CallType.GROUPING, attach("ISS-002"));
		llm().enqueue(CallType.SUMMARY, summary("시간이 갱신되지 않음"));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));

		List<String> done = stage.processAll(PKG);

		assertThat(done).containsExactly("Q-101", "Q-102", "Q-103");
		// 세 번째 글의 후보는 고정 이슈 두 개뿐이고, 앞 재생 대기 글의 결과(새 이슈, 바뀐 요약, 붙은 글 본문)가 들어가지 않는다
		assertThat(line("Q-103", StepName.CANDIDATES)).startsWith("후보 이슈 2개");
		String groupingInput = llm().calls(CallType.GROUPING).get(2).user();
		assertThat(groupingInput).contains("유료 구역에서 타이틀로 돌아감")
				.doesNotContain("바뀐 요약 하나", "고유본문하나", "다른 오류", "ISS-003");
		assertThat(line("Q-101", StepName.ISSUE_UPDATE)).isEqualTo("가상 문의 1건 → 2건");
		assertThat(line("Q-103", StepName.ISSUE_UPDATE)).isEqualTo("가상 문의 1건 → 2건");
		assertThat(fixedInquiryCount("ISS-001")).isEqualTo(1);
		assertThat(fixedInquiryCount("ISS-002")).isEqualTo(1);
	}

	@Test
	void processAllSkipsAlreadyProcessedPendingPosts() {
		pending("Q-101", "유료 구역 들어가면 튕겨요");
		scriptAttach("ISS-001", "새 요약");
		stage.processAll(PKG);
		int calls = llm().callCount();

		List<String> again = stage.processAll(PKG);

		assertThat(again).isEmpty();
		assertThat(llm().callCount()).isEqualTo(calls);
	}

	/** 처리가 끝난 뒤 추가 적재(load-pending)로 들어온 재생 대기 글만 처리하고, 앞서 처리한 글의 결과는 그대로 둔다. */
	@Test
	void pendingPostAddedAfterProcessingIsProcessedAlone() {
		pending("Q-101", "유료 구역 들어가면 튕겨요");
		scriptAttach("ISS-001", "첫 처리 요약");
		stage.processAll(PKG);
		PostJudgment first = judgments.findById("Q-101").orElseThrow();
		String firstRunId = runs.findByPostId("Q-101").orElseThrow().getId();
		int firstSteps = runSteps.findByIdRunIdOrderByIdSeq(firstRunId).size();
		int callsBefore = llm().callCount();

		pending("Q-102", "시간이 갱신이 안 돼요"); // load-pending이 넣은 새 행
		llm().enqueue(CallType.TYPE_JUDGE, bug("시간 갱신 실패"));
		llm().enqueue(CallType.GROUPING, attach("ISS-002"));
		llm().enqueue(CallType.SUMMARY, summary("시간이 갱신되지 않음"));
		llm().enqueue(CallType.INFO_CHECK,
				info(keys("DEVICE", "CONFIRMED", "APP_VERSION", "CONFIRMED", "REPRO_STEPS", "CONFIRMED")));

		List<String> done = stage.processAll(PKG);

		assertThat(done).containsExactly("Q-102");
		assertThat(llm().callCount()).isEqualTo(callsBefore + 4);
		PostJudgment again = judgments.findById("Q-101").orElseThrow();
		assertThat(again.getIssueId()).isEqualTo(first.getIssueId());
		assertThat(again.getResult()).isEqualTo(first.getResult());
		assertThat(again.getIssueSummaryAfter()).isEqualTo(first.getIssueSummaryAfter());
		assertThat(runs.findByPostId("Q-101").orElseThrow().getId()).isEqualTo(firstRunId);
		assertThat(runSteps.findByIdRunIdOrderByIdSeq(firstRunId)).hasSize(firstSteps);
		assertThat(judgments.findById("Q-102").orElseThrow().getIssueId()).isEqualTo("ISS-002");
		assertThat(fixedInquiryCount("ISS-001")).isEqualTo(1);
		assertThat(fixedInquiryCount("ISS-002")).isEqualTo(1);
	}

	@Test
	void twoPendingPostsOnSameIssueFailsSeed() {
		pending("Q-101", "유료 구역 들어가면 튕겨요");
		pending("Q-102", "유료 구역에서 또 튕겨요");
		scriptAttach("ISS-001", "요약 하나");
		scriptAttach("ISS-001", "요약 둘");

		assertThatThrownBy(() -> stage.processAll(PKG))
				.isInstanceOf(SeedCommandException.class)
				.hasMessageContaining("ISS-001")
				.hasMessageContaining("Q-101")
				.hasMessageContaining("Q-102")
				.hasMessageNotContaining("튕겨요");
		// 결과는 고치지 않고 그대로 남는다
		assertThat(judgments.findById("Q-101")).isPresent();
		assertThat(judgments.findById("Q-102")).isPresent();
		assertThat(verifier.verify(Path.of("no-plan.csv"), Path.of("no-summary.md")))
				.anyMatch(f -> f.contains("재생 대기") && f.contains("ISS-001"));
	}

	@Test
	void processOneRejectsNonPendingPost() {
		assertThatThrownBy(() -> stage.processOne("Q-1")).isInstanceOf(IllegalArgumentException.class);
	}
}
