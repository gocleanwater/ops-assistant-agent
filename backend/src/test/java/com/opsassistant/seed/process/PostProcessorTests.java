package com.opsassistant.seed.process;

import static com.opsassistant.seed.process.ProcessFixture.PKG;
import static com.opsassistant.seed.process.ProcessFixture.attach;
import static com.opsassistant.seed.process.ProcessFixture.bug;
import static com.opsassistant.seed.process.ProcessFixture.group;
import static com.opsassistant.seed.process.ProcessFixture.newIssue;
import static com.opsassistant.seed.process.ProcessFixture.summary;
import static com.opsassistant.seed.process.ProcessFixture.type;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.common.type.BugSymptom;
import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.StepName;
import com.opsassistant.common.type.StepStatus;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueMembership;
import com.opsassistant.issue.IssueMembershipRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.replay.Run;
import com.opsassistant.replay.RunRepository;
import com.opsassistant.replay.RunStep;
import com.opsassistant.replay.RunStepRepository;
import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.ScriptedLlm;
import com.opsassistant.support.ScriptedRag;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** 글 한 건 처리 — 다섯 단계 (기능명세서 3.1). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, ScriptedPortsConfig.class, ProcessFixture.class})
class PostProcessorTests {

	static final String NOTICE = "이 단계를 처리하지 못했습니다. 글은 보류함으로 보냈습니다.";

	@Autowired
	ProcessFixture data;
	@Autowired
	ScriptedPortsConfig.Scripts scripts;
	@Autowired
	PostProcessor processor;
	@Autowired
	PostJudgmentRepository judgments;
	@Autowired
	IssueRepository issues;
	@Autowired
	IssueMembershipRepository memberships;
	@Autowired
	RunRepository runs;
	@Autowired
	RunStepRepository runSteps;
	@Autowired
	FixedSnapshotProvider snapshots;
	@Autowired
	VisibleStateService visibleStates;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	MockMvc mvc;

	@BeforeEach
	void setUp() {
		scripts.reset();
		data.reset();
	}

	private ScriptedLlm llm() {
		return scripts.llm();
	}

	private ScriptedRag rag() {
		return scripts.rag();
	}

	private PostJudgment judgment(String postId) {
		return judgments.findById(postId).orElseThrow();
	}

	private List<RunStep> steps(String postId) {
		Run run = runs.findByPostId(postId).orElseThrow();
		return runSteps.findByIdRunIdOrderByIdSeq(run.getId());
	}

	private List<StepStatus> statuses(String postId) {
		return steps(postId).stream().map(RunStep::getStatus).toList();
	}

	private String line(String postId, StepName step) {
		return steps(postId).stream().filter(s -> s.getStep() == step).findFirst().orElseThrow().getSummary();
	}

	/** 기존 이슈 ISS-001 '타이틀 복귀 오류'에 문의 한 건이 붙어 있다. */
	private void existingIssue() {
		data.issue("ISS-001", PKG, "타이틀 복귀 오류", "유료 구역에서 타이틀로 돌아감");
		data.inquiry("Q-001", PKG, "2026-11-20", 1, "유료 구역에서 튕겨요");
		data.member("Q-001", "ISS-001");
	}

	@Autowired
	PostRepository posts;

	private LivePostProcessor live() {
		return new LivePostProcessor(posts, processor, llm(), rag());
	}

	@Test
	void liveNewCandidateEmitsHoldAndSkippedStepsWithoutWritingFixedData() {
		data.inquiry("Q-021", PKG, "2026-11-25", 21, "유료 구역에서 튕겨요");
		jdbc.update("update post set seed_role = 'PENDING' where id = 'Q-021'");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, newIssue("유료 구역 튕김"));
		List<StepLine> observed = new ArrayList<>();
		ProcessedPost out = live().compute("Q-021", observed::add);

		assertThat(out.judgment().getResult()).isEqualTo(PostResult.HOLD);
		assertThat(out.judgment().getHoldReason()).isEqualTo(HoldReason.NEW_ISSUE_CANDIDATE);
		assertThat(out.judgment().getIssueId()).isNull();
		assertThat(out.steps()).containsExactlyElementsOf(observed);
		assertThat(observed.get(2).summary()).isEqualTo("새 이슈 후보로 판단, 사람 확인 필요");
		assertThat(observed).extracting(StepLine::status).containsExactly(StepStatus.DONE, StepStatus.DONE,
				StepStatus.DONE, StepStatus.SKIPPED, StepStatus.SKIPPED);
		assertThat(llm().calls(CallType.SUMMARY)).isEmpty();
		assertThat(issues.count()).isZero();
		assertThat(judgments.count()).isZero();
		assertThat(runs.count()).isZero();
	}

	@Test
	void liveRejectsOtherPostsAndPropagatesPortFailures() {
		data.inquiry("Q-022", PKG, "2026-11-25", 22, "글");
		LivePostProcessor live = live();
		List<StepLine> observed = new ArrayList<>();
		assertThatThrownBy(() -> live.compute("Q-001", observed::add)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> live.compute("Q-022", observed::add)).isInstanceOf(IllegalArgumentException.class);
		jdbc.update("update post set seed_role = 'PENDING' where id = 'Q-022'");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		rag().failWith(new PortCallException("RAG 장애", null));
		assertThatThrownBy(() -> live.compute("Q-022", observed::add)).isInstanceOf(PortCallException.class);
		assertThat(observed).extracting(StepLine::step).containsExactly(StepName.TYPE);
		assertThat(judgments.count()).isZero();
	}

	// ---------------- FR-14 ----------------

	@Test
	void fr14_typeOrSymptomOutOfListIsHoldInvalidOutput() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "글 하나");
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "글 둘");
		llm().enqueue(CallType.TYPE_JUDGE, type("CRASH", "HAS", "오류가 남", "HIGH", "이유"));
		llm().enqueue(CallType.TYPE_JUDGE, type("BUG", "MAYBE", "오류가 남", "LOW", "이유"));

		PostOutcome first = processor.process("Q-1");
		PostOutcome second = processor.process("Q-2");

		assertThat(first.result()).isEqualTo(PostResult.HOLD);
		assertThat(first.holdReason()).isEqualTo(HoldReason.INVALID_OUTPUT);
		assertThat(judgment("Q-1").getTypeLabel()).isNull();
		assertThat(judgment("Q-1").getBugSymptom()).isEqualTo(BugSymptom.HAS);
		assertThat(second.holdReason()).isEqualTo(HoldReason.INVALID_OUTPUT);
		assertThat(judgment("Q-2").getTypeLabel()).isEqualTo(TypeLabel.BUG);
		assertThat(judgment("Q-2").getBugSymptom()).isNull();
		assertThat(llm().calls(CallType.GROUPING)).isEmpty();
		assertThat(rag().callCount()).isZero();
	}

	@Test
	void fr14_otherTypeWithSymptomGoesToGrouping() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "가격도 비싸고 유료 구역에서 튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, type("OTHER", "HAS", "유료 구역에서 튕김", "NORMAL", "이유"));
		llm().enqueue(CallType.GROUPING, newIssue("유료 구역 튕김"));
		llm().enqueue(CallType.SUMMARY, summary("유료 구역에서 튕김"));

		PostOutcome out = processor.process("Q-1");

		assertThat(llm().calls(CallType.GROUPING)).hasSize(1);
		assertThat(out.result()).isEqualTo(PostResult.NEW_ISSUE);
		assertThat(judgment("Q-1").getTypeLabel()).isEqualTo(TypeLabel.OTHER);
	}

	@Test
	void fr14_hasSymptomWithEmptySentenceIsHold() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, type("BUG", "HAS", "   ", "NORMAL", "이유"));

		PostOutcome out = processor.process("Q-1");

		assertThat(out.result()).isEqualTo(PostResult.HOLD);
		assertThat(out.holdReason()).isEqualTo(HoldReason.INVALID_OUTPUT);
		assertThat(judgment("Q-1").getSymptomKo()).isNull();
		assertThat(llm().calls(CallType.GROUPING)).isEmpty();
	}

	@Test
	void fr14_noSymptomReviewInDenominatorNotInIssue() {
		data.update("UPD-1", PKG, "2026-11-17");
		data.issue("ISS-001", PKG, "타이틀 복귀 오류", "요약");
		data.review("R-1", PKG, Market.KR, "2026-11-20", 1, "유료 구역에서 튕김");
		data.member("R-1", "ISS-001");
		data.review("R-2", PKG, Market.KR, "2026-11-21", 2, "가격이 너무 비싸요");
		llm().enqueue(CallType.TYPE_JUDGE, type("OTHER", "NONE", "", "LOW", "가격 불만"));

		PostOutcome out = processor.process("R-2");

		assertThat(out.result()).isEqualTo(PostResult.NOT_GROUPED);
		assertThat(memberships.findById("R-2")).isEmpty();
		assertThat(judgment("R-2").getIssueId()).isNull();
		VisibleState basis = visibleStates.basis(PKG);
		IssueAggregate agg = IssueAggregator.aggregate("ISS-001", basis, snapshots.get(PKG), visibleStates.rules());
		assertThat(basis.postsOf("ISS-001")).extracting(p -> p.id()).containsExactly("R-1");
		var kr = agg.counts().stream().filter(c -> c.market() == Market.KR).findFirst().orElseThrow();
		assertThat(kr.after().related()).isEqualTo(1);
		assertThat(kr.after().total()).isEqualTo(2);
	}

	@Test
	void fr14_noSymptomInquiryNotInDenominator() {
		data.update("UPD-1", PKG, "2026-11-17");
		data.issue("ISS-001", PKG, "타이틀 복귀 오류", "요약");
		data.review("R-1", PKG, Market.KR, "2026-11-20", 1, "유료 구역에서 튕김");
		data.member("R-1", "ISS-001");
		data.inquiry("Q-2", PKG, "2026-11-21", 2, "이벤트 일정이 궁금해요");
		llm().enqueue(CallType.TYPE_JUDGE, type("OTHER", "NONE", "", "LOW", "문의"));

		PostOutcome out = processor.process("Q-2");

		assertThat(out.result()).isEqualTo(PostResult.NOT_GROUPED);
		IssueAggregate agg = IssueAggregator.aggregate("ISS-001", visibleStates.basis(PKG), snapshots.get(PKG),
				visibleStates.rules());
		var kr = agg.counts().stream().filter(c -> c.market() == Market.KR).findFirst().orElseThrow();
		assertThat(kr.after().total()).isEqualTo(1);
		assertThat(memberships.findById("Q-2")).isEmpty();
	}

	@Test
	void fr14_unknownSymptomIsHoldSymptomUnknown() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "오류 많아요");
		llm().enqueue(CallType.TYPE_JUDGE, type("BUG", "UNKNOWN", "", "NORMAL", "불편"));

		PostOutcome out = processor.process("Q-1");

		assertThat(out.result()).isEqualTo(PostResult.HOLD);
		assertThat(out.holdReason()).isEqualTo(HoldReason.SYMPTOM_UNKNOWN);
		assertThat(judgment("Q-1").getUrgency()).isEqualTo(Urgency.NORMAL);
		assertThat(judgment("Q-1").getBugSymptom()).isEqualTo(BugSymptom.UNKNOWN);
		assertThat(rag().callCount()).isZero();
	}

	// ---------------- FR-16 ----------------

	@Test
	void fr16_everyJudgmentHasDecisionStageReason() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "유료 구역에 들어가면 타이틀로 돌아가요");
		data.inquiry("Q-3", PKG, "2026-11-26", 3, "로그인이 안 돼요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("유료 구역에 들어가면 타이틀로 돌아감"));
		llm().enqueue(CallType.GROUPING, attach("ISS-001"));
		llm().enqueue(CallType.SUMMARY, summary("요약 1"));
		llm().enqueue(CallType.TYPE_JUDGE, bug("로그인 실패"));
		llm().enqueue(CallType.GROUPING, group("NEW", "", "로그인할 때", "로그인 증상", "로그인 실패"));
		llm().enqueue(CallType.SUMMARY, summary("요약 2"));

		processor.process("Q-2");
		processor.process("Q-3");

		for (String id : List.of("Q-2", "Q-3")) {
			PostJudgment j = judgment(id);
			assertThat(j.getResult()).isIn(PostResult.ATTACHED, PostResult.NEW_ISSUE);
			assertThat(j.getStage()).isNotBlank();
			assertThat(j.getReason()).isNotBlank();
		}
		assertThat(judgment("Q-2").getStage()).isEqualTo("유료 구역에 들어갈 때");
		assertThat(judgment("Q-3").getStage()).isEqualTo("로그인할 때");
	}

	@Test
	void fr16_attachToNonCandidateIsHold() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, attach("ISS-777"));

		PostOutcome out = processor.process("Q-2");

		assertThat(out.result()).isEqualTo(PostResult.HOLD);
		assertThat(out.holdReason()).isEqualTo(HoldReason.INVALID_OUTPUT);
		assertThat(judgment("Q-2").getIssueId()).isNull();
		assertThat(memberships.findById("Q-2")).isEmpty();
		assertThat(llm().calls(CallType.SUMMARY)).isEmpty();
	}

	@Test
	void fr16_noStageWithAttachIsHoldStageUnknown() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, group("ATTACH", "ISS-001", "", "증상이 같다", ""));

		PostOutcome out = processor.process("Q-2");

		assertThat(out.result()).isEqualTo(PostResult.HOLD);
		assertThat(out.holdReason()).isEqualTo(HoldReason.STAGE_UNKNOWN);
		assertThat(memberships.findById("Q-2")).isEmpty();
	}

	@Test
	void fr16_zeroCandidatesNewIssueCreatesIssue() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "유료 구역에 들어가면 타이틀로 돌아가요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("유료 구역에 들어가면 타이틀로 돌아감"));
		llm().enqueue(CallType.GROUPING, newIssue("타이틀 복귀 오류"));
		llm().enqueue(CallType.SUMMARY, summary("유료 구역에 들어가면 타이틀로 돌아가는 오류"));

		PostOutcome out = processor.process("Q-1");

		assertThat(out.result()).isEqualTo(PostResult.NEW_ISSUE);
		assertThat(out.issueId()).isEqualTo("ISS-001");
		Issue created = issues.findById("ISS-001").orElseThrow();
		assertThat(created.getPackageId()).isEqualTo(PKG);
		assertThat(created.getOrigin()).isEqualTo(IssueOrigin.FIXED);
		assertThat(created.getTitle()).isEqualTo("타이틀 복귀 오류");
		assertThat(created.getSummary()).isEqualTo("유료 구역에 들어가면 타이틀로 돌아가는 오류");
		assertThat(created.getVisitorId()).isNull();
		assertThat(created.getCreatedAt()).isNotNull();
		assertThat(memberships.findById("Q-1")).map(IssueMembership::getIssueId).contains("ISS-001");
		assertThat(judgment("Q-1").getIssueId()).isEqualTo("ISS-001");
	}

	@Test
	void newIssueIdIsLargestFixedNumberPlusOne() {
		data.issue("ISS-007", PKG, "앞 이슈", "요약");
		data.issue("ISS-003", ProcessFixture.OTHER, "다른 앱 이슈", "요약");
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "로그인이 안 돼요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("로그인 실패"));
		llm().enqueue(CallType.GROUPING, newIssue("로그인 실패"));
		llm().enqueue(CallType.SUMMARY, summary("로그인 실패"));

		PostOutcome out = processor.process("Q-1");

		assertThat(out.issueId()).isEqualTo("ISS-008");
	}

	@Test
	void fr16_attachWithBlankReasonIsHoldInvalidOutput() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, group("ATTACH", "ISS-001", "유료 구역에 들어갈 때", "   ", ""));

		PostOutcome out = processor.process("Q-2");

		assertThat(out.result()).isEqualTo(PostResult.HOLD);
		assertThat(out.holdReason()).isEqualTo(HoldReason.INVALID_OUTPUT);
	}

	@Test
	void fr16_newWithoutTitleIsHold() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, group("NEW", "", "유료 구역에 들어갈 때", "새 증상", " "));

		PostOutcome out = processor.process("Q-1");

		assertThat(out.result()).isEqualTo(PostResult.HOLD);
		assertThat(out.holdReason()).isEqualTo(HoldReason.INVALID_OUTPUT);
		assertThat(issues.findAll()).isEmpty();
	}

	@Test
	void fr16_decisionOutOfListIsHold() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, group("MERGE", "ISS-001", "유료 구역에 들어갈 때", "같다", ""));

		PostOutcome out = processor.process("Q-2");

		assertThat(out.result()).isEqualTo(PostResult.HOLD);
		assertThat(out.holdReason()).isEqualTo(HoldReason.INVALID_OUTPUT);
	}

	@Test
	void fr16_stageNoneWordIsHoldStageUnknown() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, group("NEW", "", "없음", "새 증상", "튕김"));

		PostOutcome out = processor.process("Q-1");

		assertThat(out.result()).isEqualTo(PostResult.HOLD);
		assertThat(out.holdReason()).isEqualTo(HoldReason.STAGE_UNKNOWN);
		assertThat(issues.findAll()).isEmpty();
	}

	@Test
	void fr16_claudeHoldIsStageUnknown() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, group("HOLD", "", "", "발생 단계가 글에 없다", ""));

		PostOutcome out = processor.process("Q-2");

		assertThat(out.result()).isEqualTo(PostResult.HOLD);
		assertThat(out.holdReason()).isEqualTo(HoldReason.STAGE_UNKNOWN);
	}

	// ---------------- FR-17 ----------------

	@Test
	void fr17_postNeverInTwoIssues() {
		existingIssue();
		data.issue("ISS-002", PKG, "로그인 실패", "요약");
		data.inquiry("Q-9", PKG, "2026-11-20", 9, "로그인 안 됨");
		data.member("Q-9", "ISS-002");
		data.inquiry("Q-2", PKG, "2026-11-25", 10, "유료 구역에서 튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, attach("ISS-001"));
		llm().enqueue(CallType.SUMMARY, summary("새 요약"));

		processor.process("Q-2");

		VisibleState basis = visibleStates.basis(PKG);
		long appearances = basis.visibleIssues().stream()
				.filter(i -> basis.postsOf(i.id()).stream().anyMatch(p -> p.id().equals("Q-2")))
				.count();
		assertThat(appearances).isEqualTo(1);
		assertThat(memberships.findById("Q-2")).map(IssueMembership::getIssueId).contains("ISS-001");
		assertThat(judgment("Q-2").getIssueId()).isEqualTo("ISS-001");
	}

	// ---------------- FR-48 ----------------

	@Test
	void fr48_invalidUrgencyKeepsProcessingWithNullUrgency() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, type("BUG", "HAS", "튕김", "CRITICAL", "이유"));
		llm().enqueue(CallType.GROUPING, newIssue("튕김"));
		llm().enqueue(CallType.SUMMARY, summary("튕김"));

		PostOutcome out = processor.process("Q-1");

		assertThat(out.result()).isEqualTo(PostResult.NEW_ISSUE);
		assertThat(judgment("Q-1").getUrgency()).isNull();
		assertThat(judgment("Q-1").getTypeLabel()).isEqualTo(TypeLabel.BUG);
		assertThat(line("Q-1", StepName.TYPE)).endsWith("· 긴급도 없음");
	}

	@Test
	void fr48_urgencyOnlyDifferenceGivesSameResult() {
		record Seen(PostResult result, HoldReason hold, String issueId, String stage, String reason, String groupingInput) {
		}
		List<Seen> seen = new java.util.ArrayList<>();
		for (String urgency : List.of("HIGH", "LOW")) {
			scripts.reset();
			data.reset();
			existingIssue();
			data.inquiry("Q-2", PKG, "2026-11-25", 2, "유료 구역에서 튕겨요");
			llm().enqueue(CallType.TYPE_JUDGE, type("BUG", "HAS", "튕김", urgency, "이유"));
			llm().enqueue(CallType.GROUPING, attach("ISS-001"));
			llm().enqueue(CallType.SUMMARY, summary("새 요약"));

			PostOutcome out = processor.process("Q-2");

			PostJudgment j = judgment("Q-2");
			seen.add(new Seen(out.result(), out.holdReason(), out.issueId(), j.getStage(), j.getReason(),
					llm().calls(CallType.GROUPING).getFirst().user()));
			assertThat(llm().calls(CallType.SUMMARY).getFirst().user()).doesNotContain(urgency);
		}
		assertThat(seen.get(0)).isEqualTo(seen.get(1));
	}

	@Test
	void fr48_recountingIssueUrgencyNeverCallsLlm() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "유료 구역에서 튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, attach("ISS-001"));
		llm().enqueue(CallType.SUMMARY, summary("새 요약"));
		processor.process("Q-2");
		int calls = llm().callCount();

		IssueAggregate agg = IssueAggregator.aggregate("ISS-001", visibleStates.basis(PKG), snapshots.get(PKG),
				visibleStates.rules());

		assertThat(agg.urgency()).isEqualTo(Urgency.HIGH);
		assertThat(llm().callCount()).isEqualTo(calls);
	}

	// ---------------- NFR-09 ----------------

	@Test
	void nfr09_timeoutMakesHoldProcessFailedWithNotice() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueueFailure(CallType.GROUPING, new PortCallException("시간 초과", new SocketTimeoutException()));

		PostOutcome out = processor.process("Q-2");

		assertThat(out.result()).isEqualTo(PostResult.HOLD);
		assertThat(out.holdReason()).isEqualTo(HoldReason.PROCESS_FAILED);
		assertThat(out.steps()).anySatisfy(s -> {
			assertThat(s.step()).isEqualTo(StepName.GROUPING);
			assertThat(s.status()).isEqualTo(StepStatus.FAILED);
			assertThat(s.summary()).isEqualTo(NOTICE);
		});
		assertThat(line("Q-2", StepName.GROUPING)).isEqualTo(NOTICE);
		assertThat(judgment("Q-2").getHoldReason()).isEqualTo(HoldReason.PROCESS_FAILED);
	}

	@Test
	void nfr09_issueQueryStillWorksAfterFailure() throws Exception {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "튕겨요");
		llm().alwaysFail(new PortCallException("시간 초과", new SocketTimeoutException()));

		processor.process("Q-2");

		mvc.perform(get("/api/v1/apps/" + PKG + "/issues").header("X-Visitor-Id",
				"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")).andExpect(status().isOk());
	}

	@Test
	void failedStepIsFailedAndLaterStepsSkipped() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		rag().failWith(new PortCallException("RAG 503", null));

		PostOutcome out = processor.process("Q-1");

		assertThat(out.holdReason()).isEqualTo(HoldReason.PROCESS_FAILED);
		assertThat(statuses("Q-1")).containsExactly(StepStatus.DONE, StepStatus.FAILED, StepStatus.SKIPPED,
				StepStatus.SKIPPED, StepStatus.SKIPPED);
		assertThat(steps("Q-1")).extracting(RunStep::getStep).containsExactly(StepName.TYPE, StepName.CANDIDATES,
				StepName.GROUPING, StepName.ISSUE_UPDATE, StepName.IMPACT);
		assertThat(line("Q-1", StepName.CANDIDATES)).isEqualTo(NOTICE);
	}

	@Test
	void processFailedJudgmentHasAllStepOneValuesNull() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, attach("ISS-001"));
		llm().enqueueFailure(CallType.SUMMARY, new PortCallException("시간 초과", null));

		PostOutcome out = processor.process("Q-2");

		assertThat(out.holdReason()).isEqualTo(HoldReason.PROCESS_FAILED);
		PostJudgment j = judgment("Q-2");
		assertThat(j.getResult()).isEqualTo(PostResult.HOLD);
		assertThat(j.getTypeLabel()).isNull();
		assertThat(j.getBugSymptom()).isNull();
		assertThat(j.getSymptomKo()).isNull();
		assertThat(j.getUrgency()).isNull();
		assertThat(j.getUrgencyReason()).isNull();
		assertThat(j.getStage()).isNull();
		assertThat(j.getReason()).isNull();
		assertThat(j.getIssueId()).isNull();
		assertThat(memberships.findById("Q-2")).isEmpty();
		assertThat(issues.findById("ISS-001").orElseThrow().getSummary()).isEqualTo("유료 구역에서 타이틀로 돌아감");
		assertThat(statuses("Q-2")).containsExactly(StepStatus.DONE, StepStatus.DONE, StepStatus.DONE,
				StepStatus.FAILED, StepStatus.SKIPPED);
	}

	@Test
	void budgetExceededPropagatesAndSavesNothing() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueueFailure(CallType.GROUPING, new BudgetExceededException("예산 상한"));

		assertThatThrownBy(() -> processor.process("Q-1")).isInstanceOf(BudgetExceededException.class);

		assertThat(judgments.findById("Q-1")).isEmpty();
		assertThat(runs.findByPostId("Q-1")).isEmpty();
	}

	// ---------------- 그 밖 ----------------

	@Test
	void stepOneValuesSavedEvenWhenStepThreeHolds() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, type("BUG", "HAS", "튕김", "HIGH", "유료 구역을 쓸 수 없음"));
		llm().enqueue(CallType.GROUPING, group("HOLD", "", "", "발생 단계가 없다", ""));

		processor.process("Q-2");

		PostJudgment j = judgment("Q-2");
		assertThat(j.getResult()).isEqualTo(PostResult.HOLD);
		assertThat(j.getTypeLabel()).isEqualTo(TypeLabel.BUG);
		assertThat(j.getBugSymptom()).isEqualTo(BugSymptom.HAS);
		assertThat(j.getSymptomKo()).isEqualTo("튕김");
		assertThat(j.getUrgency()).isEqualTo(Urgency.HIGH);
		assertThat(j.getUrgencyReason()).isEqualTo("유료 구역을 쓸 수 없음");
		assertThat(j.getIssueId()).isNull();
	}

	@Test
	void malformedLlmJsonIsInvalidOutputNotCrash() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "하나");
		data.inquiry("Q-3", PKG, "2026-11-25", 3, "둘");
		data.inquiry("Q-4", PKG, "2026-11-25", 4, "셋");
		data.inquiry("Q-5", PKG, "2026-11-25", 5, "넷");
		// 1단계: 형이 다른 필드
		llm().enqueue(CallType.TYPE_JUDGE, "{\"typeLabel\": 3, \"bugSymptom\": [\"HAS\"]}");
		// 3단계: decision이 빠짐
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, "{\"issueId\": \"ISS-001\", \"stage\": \"단계\", \"reason\": \"이유\"}");
		// 4단계: 요약이 문자열이 아님
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, attach("ISS-001"));
		llm().enqueue(CallType.SUMMARY, "{\"summary\": 5}");
		// 응답이 객체가 아님
		llm().enqueue(CallType.TYPE_JUDGE, "[]");

		for (String id : List.of("Q-2", "Q-3", "Q-4", "Q-5")) {
			PostOutcome out = processor.process(id);
			assertThat(out.result()).as(id).isEqualTo(PostResult.HOLD);
			assertThat(out.holdReason()).as(id).isEqualTo(HoldReason.INVALID_OUTPUT);
		}
		assertThat(memberships.findById("Q-4")).isEmpty();
		assertThat(issues.findById("ISS-001").orElseThrow().getSummary()).isEqualTo("유료 구역에서 타이틀로 돌아감");
	}

	@Test
	void summaryRewrittenOnAttach() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "유료 구역에서 튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("유료 구역에 들어가면 튕김"));
		llm().enqueue(CallType.GROUPING, attach("ISS-001"));
		llm().enqueue(CallType.SUMMARY, summary("유료 구역에 들어가면 튕기고 타이틀로 돌아감"));

		processor.process("Q-2");

		assertThat(issues.findById("ISS-001").orElseThrow().getSummary())
				.isEqualTo("유료 구역에 들어가면 튕기고 타이틀로 돌아감");
		String input = llm().calls(CallType.SUMMARY).getFirst().user();
		assertThat(input).contains("유료 구역에서 타이틀로 돌아감", "유료 구역에 들어가면 튕김", "유료 구역에 들어갈 때");
	}

	@Test
	void runStoresModelTimeAndTokens() {
		existingIssue();
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "유료 구역에서 튕겨요");
		llm().tokens(100, 20);
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, attach("ISS-001"));
		llm().enqueue(CallType.SUMMARY, summary("새 요약"));
		Instant before = Instant.now();

		PostOutcome out = processor.process("Q-2");

		Run run = runs.findByPostId("Q-2").orElseThrow();
		assertThat(out.runId()).isEqualTo(run.getId());
		assertThat(run.getId()).isEqualTo("RUN-post-Q-2");
		assertThat(run.getModel()).isEqualTo("scripted");
		assertThat(run.getInputTokens()).isEqualTo(300);
		assertThat(run.getOutputTokens()).isEqualTo(60);
		assertThat(run.getExecutedAt()).isBetween(before.minusSeconds(1), Instant.now());
		assertThat(steps("Q-2")).hasSize(5).allSatisfy(s -> assertThat(s.getGapMs()).isNotNegative());
		assertThat(steps("Q-2")).extracting(RunStep::getSeq).containsExactly(1, 2, 3, 4, 5);
	}

	@Test
	void processedPostResultIsOneTransaction() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "튕겨요");
		// 이 글의 run이 다른 ID로 이미 있어(post_id 유일) 마지막 저장(run)이 실패한다.
		jdbc.update("INSERT INTO run (id, kind, post_id, model, executed_at, input_tokens, output_tokens)"
				+ " VALUES ('RUN-old', 'POST', 'Q-1', 'm', now(), 0, 0)");
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, newIssue("튕김"));
		llm().enqueue(CallType.SUMMARY, summary("튕김"));

		assertThatThrownBy(() -> processor.process("Q-1")).isInstanceOf(RuntimeException.class);

		assertThat(judgments.findById("Q-1")).isEmpty();
		assertThat(issues.findAll()).isEmpty();
		assertThat(memberships.findById("Q-1")).isEmpty();
	}

	@Test
	void typeStepLineEndsWithUrgency() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "유료 구역에 들어가면 오류");
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "가격이 비싸요");
		llm().enqueue(CallType.TYPE_JUDGE, type("BUG", "HAS", "유료 구역에 들어가면 오류가 나고 타이틀로 돌아감", "HIGH", "이유"));
		llm().enqueue(CallType.GROUPING, group("HOLD", "", "", "단계 없음", ""));
		llm().enqueue(CallType.TYPE_JUDGE, type("OTHER", "NONE", "", "LOW", "가격 불만"));

		processor.process("Q-1");
		processor.process("Q-2");

		assertThat(line("Q-1", StepName.TYPE))
				.isEqualTo("버그 증상 있음: 유료 구역에 들어가면 오류가 나고 타이틀로 돌아감 · 긴급 높음");
		assertThat(line("Q-2", StepName.TYPE)).endsWith(" · 긴급 낮음");
	}

	@Test
	void notGroupedOrHoldSkipsRemainingSteps() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "가격이 비싸요");
		data.inquiry("Q-2", PKG, "2026-11-25", 2, "튕겨요");
		llm().enqueue(CallType.TYPE_JUDGE, type("OTHER", "NONE", "", "LOW", "가격 불만"));
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, group("HOLD", "", "", "단계 없음", ""));

		processor.process("Q-1");
		processor.process("Q-2");

		assertThat(statuses("Q-1")).containsExactly(StepStatus.DONE, StepStatus.SKIPPED, StepStatus.SKIPPED,
				StepStatus.SKIPPED, StepStatus.SKIPPED);
		assertThat(statuses("Q-2")).containsExactly(StepStatus.DONE, StepStatus.DONE, StepStatus.DONE,
				StepStatus.SKIPPED, StepStatus.SKIPPED);
		assertThat(llm().calls(CallType.SUMMARY)).isEmpty();
	}

	@Test
	void attachLinesFollowExampleFormat() {
		data.update("UPD-1", PKG, "2026-11-17");
		existingIssue();
		data.review("R-1", PKG, Market.JP, "2026-11-20", 3, "유료 구역에서 타이틀로");
		data.member("R-1", "ISS-001");
		data.inquiry("Q-2", PKG, "2026-11-25", 4, "유료 구역에서 튕겨요");
		rag().postsResult(List.of(new PostHit("R-1", 0.8)));
		llm().enqueue(CallType.TYPE_JUDGE, bug("튕김"));
		llm().enqueue(CallType.GROUPING, attach("ISS-001"));
		llm().enqueue(CallType.SUMMARY, summary("새 요약"));

		processor.process("Q-2");

		assertThat(line("Q-2", StepName.CANDIDATES)).isEqualTo("후보 이슈 1개 (비슷한 글에서: '타이틀 복귀 오류')");
		assertThat(line("Q-2", StepName.GROUPING)).isEqualTo("'타이틀 복귀 오류'에 붙임");
		assertThat(line("Q-2", StepName.ISSUE_UPDATE)).isEqualTo("가상 문의 1건 → 2건");
		// 리뷰가 적어 두 마켓 모두 표본 부족. 문의는 전후 건수에 들어가지 않으므로 판정이 그대로다.
		assertThat(line("Q-2", StepName.IMPACT)).isEqualTo("JP 판정 그대로: 판단 보류 · KR 판정 그대로: 판단 보류");
	}

	@Test
	void newIssueLinesFollowExampleFormat() {
		data.inquiry("Q-1", PKG, "2026-11-25", 1, "로그인이 안 돼요");
		llm().enqueue(CallType.TYPE_JUDGE, bug("로그인 실패"));
		llm().enqueue(CallType.GROUPING, newIssue("로그인 실패"));
		llm().enqueue(CallType.SUMMARY, summary("로그인 실패"));

		processor.process("Q-1");

		assertThat(line("Q-1", StepName.GROUPING)).isEqualTo("새 이슈 '로그인 실패' 만듦");
		assertThat(line("Q-1", StepName.ISSUE_UPDATE)).isEqualTo("가상 문의 0건 → 1건");
		assertThat(line("Q-1", StepName.IMPACT)).isEqualTo("기준 업데이트 없음");
	}
}
