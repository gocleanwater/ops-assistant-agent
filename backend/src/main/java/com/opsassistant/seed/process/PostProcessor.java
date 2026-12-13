package com.opsassistant.seed.process;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.RunKind;
import com.opsassistant.common.type.StepName;
import com.opsassistant.common.type.StepStatus;
import com.opsassistant.common.type.Verdict;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.ChannelCounts;
import com.opsassistant.counting.CountLine;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.counting.IssueFact;
import com.opsassistant.counting.JudgmentFact;
import com.opsassistant.counting.ReplayFact;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueMembership;
import com.opsassistant.issue.IssueMembershipRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.replay.Run;
import com.opsassistant.replay.RunRepository;
import com.opsassistant.replay.RunStep;
import com.opsassistant.replay.RunStepRepository;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.seed.prompt.LlmJson;
import com.opsassistant.seed.prompt.PostInput;
import com.opsassistant.seed.prompt.PromptFactory;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 초기 글 한 건 처리 — 다섯 단계 (기능명세서 3.1). {@link #compute}는 단계를 계산만 하고(DB에 쓰지 않음),
 * {@link #process}는 계산한 결과를 한 트랜잭션으로 저장한다. 포트 호출이 {@link PortCallException}으로 실패하면 그 글의
 * 변경을 버리고 HOLD(PROCESS_FAILED)와 run·run_step만 저장한다(NFR-09). 예산 초과는 잡지 않는다.
 * 실시간 재생은 별도 포트로 계산만 하고 실패를 호출자에게 전달한다.
 */
@Service
public class PostProcessor {

	static final String FAILED_NOTICE = "이 단계를 처리하지 못했습니다. 글은 보류함으로 보냈습니다.";
	static final String SKIPPED_LINE = "건너뜀";
	static final List<StepName> STEPS = List.of(StepName.TYPE, StepName.CANDIDATES, StepName.GROUPING,
			StepName.ISSUE_UPDATE, StepName.IMPACT);

	private static final Pattern FIXED_ISSUE_ID = Pattern.compile("^ISS-(\\d+)$");
	private static final Map<Verdict, String> VERDICT_KO = Map.of(Verdict.INCREASE, "증가", Verdict.NO_CHANGE,
			"변화 없음", Verdict.DECREASE, "감소", Verdict.LOW_SAMPLE, "판단 보류", Verdict.OUT_OF_RANGE, "비교 불가");

	private final PostRepository posts;
	private final PostJudgmentRepository judgments;
	private final IssueRepository issues;
	private final IssueMembershipRepository memberships;
	private final RunRepository runs;
	private final RunStepRepository runSteps;
	private final TypeJudgeStep typeJudge;
	private final CandidateFinder candidateFinder;
	private final GroupingStep grouping;
	private final PromptFactory prompts;
	private final LlmPort llm;
	private final FixedSnapshotProvider snapshots;
	private final VisibleStateService visibleStates;
	private final OpsProperties ops;
	private final Clock clock;
	private final TransactionTemplate tx;

	public PostProcessor(PostRepository posts, PostJudgmentRepository judgments, IssueRepository issues,
			IssueMembershipRepository memberships, RunRepository runs, RunStepRepository runSteps,
			TypeJudgeStep typeJudge, CandidateFinder candidateFinder, GroupingStep grouping, PromptFactory prompts,
			@Lazy LlmPort llm, FixedSnapshotProvider snapshots, VisibleStateService visibleStates, OpsProperties ops,
			Clock clock, TransactionTemplate tx) {
		this.posts = posts;
		this.judgments = judgments;
		this.issues = issues;
		this.memberships = memberships;
		this.runs = runs;
		this.runSteps = runSteps;
		this.typeJudge = typeJudge;
		this.candidateFinder = candidateFinder;
		this.grouping = grouping;
		this.prompts = prompts;
		this.llm = llm;
		this.snapshots = snapshots;
		this.visibleStates = visibleStates;
		this.ops = ops;
		this.clock = clock;
		this.tx = tx;
	}

	/** 초기 글 한 건을 처리하고 저장한다. 없는 글이면 IllegalArgumentException. */
	public PostOutcome process(String postId) {
		Post post = posts.findById(postId).orElseThrow(() -> new IllegalArgumentException("없는 글: " + postId));
		ProcessedPost done = compute(post);
		tx.executeWithoutResult(status -> save(done));
		snapshots.invalidateAll();
		PostJudgment j = done.judgment();
		return new PostOutcome(postId, j.getResult(), j.getHoldReason(), j.getIssueId(), runId(postId), done.steps());
	}

	public static String runId(String postId) {
		return "RUN-post-" + postId;
	}

	/** 다섯 단계를 계산한다. DB에는 쓰지 않는다. */
	public ProcessedPost compute(Post post) {
		return compute(post, false);
	}

	/**
	 * 재생 대기 글의 다섯 단계를 계산한다(기능명세서 3.5). 초기 글과 다른 점: 새 이슈는 PENDING_REPLAY, 고정 이슈의 요약은 바꾸지 않고
	 * 재생 뒤의 요약을 판정의 issue_summary_after에 둔다, 이슈 갱신·영향 판단 줄은 그 글을 재생한 방문자 기준으로 센다.
	 */
	public ProcessedPost computePending(Post post) {
		return compute(post, true);
	}

	private ProcessedPost compute(Post post, boolean pending) {
		return compute(post, pending, false, typeJudge, candidateFinder, grouping, llm, line -> {});
	}

	ProcessedPost computeLive(Post post, LlmPort liveLlm, RagSearchPort liveRag, Consumer<StepLine> listener) {
		return compute(post, true, true, new TypeJudgeStep(prompts, liveLlm),
				new CandidateFinder(liveRag, posts, issues, memberships, ops), new GroupingStep(prompts, liveLlm),
				liveLlm, listener);
	}

	private ProcessedPost compute(Post post, boolean pending, boolean live, TypeJudgeStep typeJudge,
			CandidateFinder candidateFinder, GroupingStep grouping, LlmPort llm, Consumer<StepLine> listener) {
		Instant executedAt = clock.instant();
		LlmUsage usage = new LlmUsage();
		Steps steps = new Steps(listener);
		PostInput input = new PostInput(post.getId(), post.getChannel(), post.getLang(), post.getMarket(),
				post.getPostedOn(), post.getAppVersion(), post.getBody());
		try {
			// 1단계 유형 판단
			TypeJudgment t = typeJudge.judge(input, usage);
			steps.done(t.line());
			if (!t.continues()) {
				return result(post, executedAt, usage, steps,
						judgment(post, t, null, null, t.endResult(), t.holdReason(), null), null, null, null);
			}

			// 2단계 후보 검색
			CandidateResult candidates = candidateFinder.find(post);
			steps.done(candidates.line());

			// 3단계 묶기 판단
			GroupingResult g = grouping.decide(input, t.symptomKo(), candidates.candidates(), usage);
			if (live && g.result() == PostResult.NEW_ISSUE) {
				steps.done("새 이슈 후보로 판단, 사람 확인 필요");
				return result(post, executedAt, usage, steps, judgment(post, t, g.stage(), g.reason(),
						PostResult.HOLD, HoldReason.NEW_ISSUE_CANDIDATE, null), null, null, null);
			}
			steps.done(g.line());
			if (!g.grouped()) {
				return result(post, executedAt, usage, steps,
						judgment(post, t, g.stage(), g.reason(), PostResult.HOLD, g.holdReason(), null), null, null,
						null);
			}

			// 4단계 이슈 갱신: 요약 다시 쓰기와 건수
			Issue existing = g.result() == PostResult.ATTACHED ? issues.findById(g.issueId()).orElseThrow() : null;
			LlmReply reply = llm.call(prompts.summary(existing == null ? "" : existing.getSummary(), t.symptomKo(),
					g.stage()));
			usage.add(reply);
			String summary = TypeJudgeStep.blankToNull(LlmJson.text(reply.json(), "summary"));
			if (summary == null) {
				steps.done("이슈 요약 응답이 형식에 맞지 않음: 보류(출력 검증 실패)");
				return result(post, executedAt, usage, steps, judgment(post, t, g.stage(), g.reason(),
						PostResult.HOLD, HoldReason.INVALID_OUTPUT, null), null, null, null);
			}
			String issueId = existing != null ? existing.getId() : nextIssueId();
			Issue newIssue = existing != null ? null
					: new Issue(issueId, post.getPackageId(), g.newIssueTitle(), summary,
							pending ? IssueOrigin.PENDING_REPLAY : IssueOrigin.FIXED, null, executedAt);
			PostJudgment j = judgment(post, t, g.stage(), g.reason(), g.result(), null, issueId,
					pending ? summary : null);

			FixedSnapshot before = snapshotWith(post);
			FixedSnapshot after = withJudgment(before, j, newIssue);
			IssueAggregate aggBefore = existing == null ? null : aggregate(issueId, VisibleState.basis(before), before);
			VisibleState afterState = pending
					? VisibleState.of(after, List.of(new ReplayFact(post.getId())), List.of(), List.of())
					: VisibleState.basis(after);
			IssueAggregate aggAfter = aggregate(issueId, afterState, after);
			steps.done(issueUpdateLine(post.getChannel(), aggBefore, aggAfter));

			// 5단계 영향 판단(코드로 센 판정만)
			steps.done(impactLine(aggBefore, aggAfter));

			boolean updatesFixed = existing != null && !pending;
			return result(post, executedAt, usage, steps, j, newIssue, updatesFixed ? issueId : null,
					updatesFixed ? summary : null);
		} catch (PortCallException e) {
			if (live) {
				throw e;
			}
			steps.failed();
			return result(post, executedAt, usage, steps, new PostJudgment(post.getId(), null, null, null, null, null,
					null, PostResult.HOLD, HoldReason.PROCESS_FAILED, null, null, null), null, null, null);
		}
	}

	// ---- 저장 ----

	private void save(ProcessedPost p) {
		store(p, true);
	}

	/** 계산 결과를 저장한다. 트랜잭션 안에서 부른다. withMembership이 거짓이면(재생 대기 글) 고정 소속을 만들지 않는다. */
	void store(ProcessedPost p, boolean withMembership) {
		if (p.newIssue() != null) {
			issues.save(p.newIssue());
		}
		if (p.updatedIssueId() != null) {
			Issue issue = issues.findById(p.updatedIssueId()).orElseThrow();
			issue.setSummary(p.updatedSummary());
			issues.save(issue);
		}
		PostJudgment j = p.judgment();
		judgments.save(j);
		if (withMembership && (j.getResult() == PostResult.ATTACHED || j.getResult() == PostResult.NEW_ISSUE)) {
			memberships.save(new IssueMembership(j.getPostId(), j.getIssueId()));
		}
		String runId = runId(p.postId());
		runs.save(new Run(runId, RunKind.POST, p.postId(), null, p.model(), p.executedAt(), p.inputTokens(),
				p.outputTokens()));
		List<RunStep> rows = new ArrayList<>();
		for (int i = 0; i < p.steps().size(); i++) {
			StepLine s = p.steps().get(i);
			rows.add(new RunStep(runId, i + 1, s.step(), s.status(), s.summary(), s.gapMs()));
		}
		runSteps.saveAll(rows);
	}

	// ---- 계산 도우미 ----

	private ProcessedPost result(Post post, Instant executedAt, LlmUsage usage, Steps steps, PostJudgment judgment,
			Issue newIssue, String updatedIssueId, String updatedSummary) {
		String model = usage.model() != null ? usage.model() : ops.model();
		return new ProcessedPost(post.getId(), executedAt, model, usage.inputTokens(), usage.outputTokens(), judgment,
				newIssue, updatedIssueId, updatedSummary, steps.finish());
	}

	/** 1단계 값은 목록 안의 값만(TypeJudgment가 이미 걸렀다). */
	private static PostJudgment judgment(Post post, TypeJudgment t, String stage, String reason, PostResult result,
			HoldReason hold, String issueId) {
		return judgment(post, t, stage, reason, result, hold, issueId, null);
	}

	private static PostJudgment judgment(Post post, TypeJudgment t, String stage, String reason, PostResult result,
			HoldReason hold, String issueId, String issueSummaryAfter) {
		return new PostJudgment(post.getId(), t.typeLabel(), t.bugSymptom(), t.symptomKo(), t.urgency(),
				t.urgencyReason(), stage, result, hold, issueId, reason, issueSummaryAfter);
	}

	/** 고정 데이터에서 가장 큰 ISS-nnn 번호 + 1 (세 자리). 방문자 이슈(ISS-V-…)는 보지 않는다. */
	private String nextIssueId() {
		int max = 0;
		for (Issue i : issues.findAll()) {
			Matcher m = FIXED_ISSUE_ID.matcher(i.getId());
			if (m.matches()) {
				max = Math.max(max, Integer.parseInt(m.group(1)));
			}
		}
		return String.format("ISS-%03d", max + 1);
	}

	private FixedSnapshot snapshotWith(Post post) {
		FixedSnapshot s = snapshots.get(post.getPackageId());
		if (s.posts().stream().noneMatch(p -> p.id().equals(post.getId()))) {
			snapshots.invalidateAll();
			s = snapshots.get(post.getPackageId());
		}
		return s;
	}

	/** 이 글의 판정·소속(과 새 이슈)을 얹은 고정 데이터. 저장 전에 건수를 세려고 쓴다. */
	private static FixedSnapshot withJudgment(FixedSnapshot s, PostJudgment j, Issue newIssue) {
		Map<String, JudgmentFact> judgmentMap = new HashMap<>(s.judgments());
		judgmentMap.put(j.getPostId(), new JudgmentFact(j.getPostId(), j.getResult(), j.getHoldReason(),
				j.getIssueId(), j.getTypeLabel(), j.getUrgency()));
		Map<String, String> membership = new HashMap<>(s.initialMembership());
		membership.put(j.getPostId(), j.getIssueId());
		List<IssueFact> issueFacts = new ArrayList<>(s.issues());
		if (newIssue != null) {
			issueFacts.add(new IssueFact(newIssue.getId(), newIssue.getOrigin(), null, newIssue.getTitle()));
		}
		return new FixedSnapshot(s.packageId(), s.appProcessed(), s.posts(), Map.copyOf(judgmentMap),
				Map.copyOf(membership), List.copyOf(issueFacts), s.updates(), s.ranges(), s.infoChecks(),
				s.requiredInfoRules());
	}

	private IssueAggregate aggregate(String issueId, VisibleState state, FixedSnapshot s) {
		return IssueAggregator.aggregate(issueId, state, s, visibleStates.rules());
	}

	/** "가상 문의 1건 → 2건": 이 글의 채널로 센 이슈의 건수. */
	static String issueUpdateLine(Channel channel, IssueAggregate before, IssueAggregate after) {
		int b = before == null ? 0 : channelCount(channel, before);
		int a = channelCount(channel, after);
		return channelLabel(channel) + " " + b + "건 → " + a + "건";
	}

	private static int channelCount(Channel channel, IssueAggregate agg) {
		ChannelCounts c = agg.channelCounts();
		return switch (channel) {
			case REVIEW -> c.review();
			case INQUIRY -> c.inquiry();
			default -> agg.postCount();
		};
	}

	private static String channelLabel(Channel channel) {
		return switch (channel) {
			case REVIEW -> "실제 리뷰";
			case INQUIRY -> "가상 문의";
			default -> "글";
		};
	}

	/** "JP 판정 그대로: 증가 · KR 판정 바뀜: 변화 없음 → 증가". 기준 업데이트가 없으면 "기준 업데이트 없음". */
	static String impactLine(IssueAggregate before, IssueAggregate after) {
		if (after.baseUpdate() == null || after.counts().isEmpty()) {
			return "기준 업데이트 없음";
		}
		Map<Market, Verdict> previous = new HashMap<>();
		if (before != null) {
			for (CountLine c : before.counts()) {
				if (c.verdict() != null) {
					previous.put(c.market(), c.verdict());
				}
			}
		}
		return after.counts().stream().map(c -> {
			String now = verdictKo(c.verdict());
			Verdict prev = previous.get(c.market());
			if (prev == null) {
				return c.market().name() + " 판정: " + now;
			}
			if (Objects.equals(prev, c.verdict())) {
				return c.market().name() + " 판정 그대로: " + now;
			}
			return c.market().name() + " 판정 바뀜: " + verdictKo(prev) + " → " + now;
		}).collect(Collectors.joining(" · "));
	}

	private static String verdictKo(Verdict v) {
		return v == null ? "없음" : VERDICT_KO.get(v);
	}

	/** 단계 줄과 걸린 시간. 실패하면 그 단계를 FAILED로, 남은 단계를 SKIPPED로 채운다. */
	private static final class Steps {
		private final List<StepLine> lines = new ArrayList<>();
		private long lastEnd = System.nanoTime();

		private final Consumer<StepLine> listener;

		Steps(Consumer<StepLine> listener) {
			this.listener = listener;
		}

		private void emit(StepLine line) {
			lines.add(line);
			listener.accept(line);
		}

		void done(String summary) {
			add(StepStatus.DONE, summary);
		}

		void failed() {
			add(StepStatus.FAILED, FAILED_NOTICE);
		}

		private void add(StepStatus status, String summary) {
			long now = System.nanoTime();
			int gapMs = (int) Math.min(Integer.MAX_VALUE, Math.max(0, (now - lastEnd) / 1_000_000));
			lastEnd = now;
			emit(new StepLine(STEPS.get(lines.size()), status, summary, gapMs));
		}

		List<StepLine> finish() {
			while (lines.size() < STEPS.size()) {
				emit(new StepLine(STEPS.get(lines.size()), StepStatus.SKIPPED, SKIPPED_LINE, 0));
			}
			return List.copyOf(lines);
		}
	}
}
