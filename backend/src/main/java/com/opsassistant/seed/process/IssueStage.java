package com.opsassistant.seed.process;

import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.DraftKind;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.InfoCheckFact;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.counting.MissingInfo;
import com.opsassistant.counting.MissingInfoCounter;
import com.opsassistant.counting.PostFact;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.draft.Draft;
import com.opsassistant.draft.DraftRepository;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueAction;
import com.opsassistant.issue.IssueActionRepository;
import com.opsassistant.issue.IssueImpact;
import com.opsassistant.issue.IssueImpactRepository;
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
import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.seed.prompt.ClauseInput;
import com.opsassistant.seed.prompt.SymptomStage;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 이슈별 처리 — 시드 처리 ④ (기능명세서 1장, 3.2~3.4). 이슈 하나마다 ① 영향 해석 ② 매뉴얼 검색 ③ 필수 정보 확인 ④ n·m 세기
 * ⑤ 다음 할 일 ⑥ 티켓 초안 ⑦ 확인 질문 초안(m ≥ 1인 키가 있을 때)을 계산하고({@link #compute}, DB에 쓰지 않음), 결과를 한 트랜잭션으로
 * 저장한다. 포트 호출 실패({@link PortCallException})나 예산 초과({@link BudgetExceededException})는 잡지 않는다: 그 이슈의 변경은
 * 저장되지 않고 예외가 그대로 나가 시드 처리를 멈춘다. 재개는 티켓 초안이 없는 이슈부터({@link #processAll}).
 * 긴급도는 어떤 호출 입력에도 넣지 않는다(FR-48). 재생 대기 글의 새 이슈는 {@link PendingPostStage}가 이 계산을 다시 쓴다.
 */
@Service
public class IssueStage {

	public static final String NO_RELATED_ITEM = "관련 항목 없음";

	private final IssueRepository issues;
	private final IssueMembershipRepository memberships;
	private final PostRepository posts;
	private final PostJudgmentRepository judgments;
	private final ManualClauseRepository clauses;
	private final IssueImpactRepository impacts;
	private final IssueActionRepository actions;
	private final PostInfoCheckRepository infoChecks;
	private final DraftRepository drafts;
	private final ImpactStep impactStep;
	private final InfoCheckStep infoCheckStep;
	private final ActionStep actionStep;
	private final DraftStep draftStep;
	private final RagSearchPort rag;
	private final FixedSnapshotProvider snapshots;
	private final VisibleStateService visibleStates;
	private final OpsProperties ops;
	private final TransactionTemplate tx;

	public IssueStage(IssueRepository issues, IssueMembershipRepository memberships, PostRepository posts,
			PostJudgmentRepository judgments, ManualClauseRepository clauses, IssueImpactRepository impacts,
			IssueActionRepository actions, PostInfoCheckRepository infoChecks, DraftRepository drafts,
			ImpactStep impactStep, InfoCheckStep infoCheckStep, ActionStep actionStep, DraftStep draftStep,
			@Lazy RagSearchPort rag, FixedSnapshotProvider snapshots, VisibleStateService visibleStates,
			OpsProperties ops, TransactionTemplate tx) {
		this.issues = issues;
		this.memberships = memberships;
		this.posts = posts;
		this.judgments = judgments;
		this.clauses = clauses;
		this.impacts = impacts;
		this.actions = actions;
		this.infoChecks = infoChecks;
		this.drafts = drafts;
		this.impactStep = impactStep;
		this.infoCheckStep = infoCheckStep;
		this.actionStep = actionStep;
		this.draftStep = draftStep;
		this.rag = rag;
		this.snapshots = snapshots;
		this.visibleStates = visibleStates;
		this.ops = ops;
		this.tx = tx;
	}

	/**
	 * 고정 데이터의 이슈(origin FIXED, 글 1건 이상) 중 티켓 초안이 없는 이슈를 이슈 ID 순으로 처리한다(재개). 처리한 이슈 ID를 돌려준다.
	 * 한 이슈에서 포트 호출이 실패하면 그 이슈는 저장하지 않고 예외를 던진다(앞서 처리한 이슈는 남는다).
	 */
	public List<String> processAll(String packageId) {
		List<String> done = new ArrayList<>();
		for (Issue issue : issues.findByPackageIdAndOriginInOrderById(packageId, EnumSet.of(IssueOrigin.FIXED))) {
			if (memberships.findByIssueId(issue.getId()).isEmpty()
					|| drafts.existsById(DraftStep.ticketId(issue.getId()))) {
				continue;
			}
			processIssue(issue.getId());
			done.add(issue.getId());
		}
		return done;
	}

	/** 이슈 하나를 처리하고 한 트랜잭션으로 저장한다. 이미 있던 그 이슈의 해석·할 일·초안·글의 확인 행은 바꾼다. 없는 이슈면 IllegalArgumentException. */
	public IssueResult processIssue(String issueId) {
		Issue issue = issues.findById(issueId).orElseThrow(() -> new IllegalArgumentException("없는 이슈: " + issueId));
		IssueResult result = compute(issue);
		saveResult(result);
		return result;
	}

	/** ①~⑦을 계산한다. DB에는 쓰지 않는다. */
	public IssueResult compute(Issue issue) {
		FixedSnapshot s = snapshots.get(issue.getPackageId());
		return compute(issue, s, VisibleState.basis(s));
	}

	/**
	 * ①~⑦을 주어진 소속(state)으로 계산한다. 재생 대기 글이 만든 PENDING_REPLAY 이슈는 그 글을 재생한 소속으로 센다(3.5).
	 * DB에는 쓰지 않는다.
	 */
	IssueResult compute(Issue issue, FixedSnapshot s, VisibleState basis) {
		String issueId = issue.getId();
		String summary = issue.getSummary() == null ? "" : issue.getSummary();
		List<PostFact> facts = basis.postsOf(issueId).stream().sorted(Comparator.comparing(PostFact::id)).toList();
		List<String> postIds = facts.stream().map(PostFact::id).toList();
		IssueAggregate aggregate = IssueAggregator.aggregate(issueId, basis, s, visibleStates.rules());

		ImpactStep.ImpactResult impact = impactStep.interpret(summary, aggregate);
		List<String> clauseIds = searchClauses(summary);
		List<PostInfoCheck> checks = checkInfo(postIds);
		List<MissingInfo> missing = countMissing(facts, s, checks);
		List<IssueAction> actionRows = actionStep.plan(issueId, summary, missing, aggregate.counts(),
				clauseInputs(clauseIds));
		Draft ticket = draftStep.ticket(issueId, summary, symptomStages(postIds), aggregate.counts(),
				clauses.findByKindOrderById(ClauseKind.HANDOFF).stream().map(InfoCheckStep::toInput).toList());
		Draft question = draftQuestion(issueId, summary, missing);

		IssueImpact impactRow = new IssueImpact(issueId, impact.relatedChangeItemId(), impact.reason(),
				impact.evidenceInsufficient(), clauseIds);
		return new IssueResult(issueId, postIds, impactRow, checks, actionRows, ticket, question);
	}

	// ---- 단계별 메서드(4단계가 다시 쓴다) ----

	/** ② 매뉴얼 검색: 이슈 요약으로 상위 manualTopK건. Spring이 모르는 조항 ID는 버리고 검색 순서를 지킨다(중복 제거). */
	public List<String> searchClauses(String issueSummary) {
		List<ClauseHit> hits = rag.searchManual(issueSummary, ops.manualTopK());
		Set<String> ordered = new LinkedHashSet<>();
		hits.stream().map(ClauseHit::clauseId).filter(Objects::nonNull).forEach(ordered::add);
		Set<String> known = clauses.findAllById(ordered).stream().map(ManualClause::getId).collect(Collectors.toSet());
		return ordered.stream().filter(known::contains).toList();
	}

	/** ③ 필수 정보 확인: 글마다(글 ID 순) REQUIRED_INFO 조항 전부로 확인 행을 만든다. */
	public List<PostInfoCheck> checkInfo(List<String> postIds) {
		List<ManualClause> required = clauses.findByKindOrderById(ClauseKind.REQUIRED_INFO);
		Map<String, Post> byId = posts.findAllById(postIds).stream()
				.collect(Collectors.toMap(Post::getId, Function.identity()));
		List<PostInfoCheck> rows = new ArrayList<>();
		for (String id : postIds) {
			Post post = byId.get(id);
			if (post != null) {
				rows.addAll(infoCheckStep.check(post, required));
			}
		}
		return rows;
	}

	/** ④ n·m: 새 확인 행으로 센다. */
	static List<MissingInfo> countMissing(List<PostFact> facts, FixedSnapshot s, List<PostInfoCheck> checks) {
		List<InfoCheckFact> checkFacts = checks.stream()
				.map(c -> new InfoCheckFact(c.getPostId(), c.getInfoKey(), c.getStatus()))
				.toList();
		return MissingInfoCounter.count(facts, s.requiredInfoRules(), checkFacts);
	}

	/** ⑦ 확인 질문 초안: 어느 키든 m ≥ 1일 때만. 입력은 빠진 키와 그 키의 REQUIRED_INFO 조항만. */
	public Draft draftQuestion(String issueId, String summary, List<MissingInfo> missing) {
		List<MissingInfo> missingKeys = missing.stream().filter(m -> m.missing() > 0).toList();
		if (missingKeys.isEmpty()) {
			return null;
		}
		List<ClauseInput> keyClauses = clauseInputs(missingKeys.stream().map(MissingInfo::clauseId).distinct().toList());
		return draftStep.question(issueId, summary, missingKeys, keyClauses);
	}

	/** 조항 ID 순서대로 조항 입력. 없는 ID는 뺀다. */
	private List<ClauseInput> clauseInputs(List<String> ids) {
		Map<String, ManualClause> byId = clauses.findAllById(ids).stream()
				.collect(Collectors.toMap(ManualClause::getId, Function.identity()));
		return ids.stream().map(byId::get).filter(Objects::nonNull).map(InfoCheckStep::toInput).toList();
	}

	/** 묶인 글의 symptomKo·stage(글 ID 순). 긴급도는 넣지 않는다. */
	private List<SymptomStage> symptomStages(List<String> postIds) {
		Map<String, PostJudgment> byId = judgments.findAllById(postIds).stream()
				.collect(Collectors.toMap(PostJudgment::getPostId, Function.identity()));
		return postIds.stream().map(byId::get).filter(Objects::nonNull)
				.map(j -> new SymptomStage(j.getSymptomKo(), j.getStage()))
				.toList();
	}

	// ---- 저장 ----

	/** 계산 결과를 한 트랜잭션으로 저장한다. */
	void saveResult(IssueResult r) {
		tx.executeWithoutResult(status -> save(r));
		snapshots.invalidateAll();
	}

	private void save(IssueResult r) {
		impacts.save(r.impact());

		actions.deleteByIssueId(r.issueId());
		actions.flush();
		actions.saveAll(r.actions());

		for (String postId : r.postIds()) {
			infoChecks.deleteAll(infoChecks.findByIdPostId(postId));
		}
		infoChecks.flush();
		infoChecks.saveAll(r.infoChecks());

		List<Draft> fresh = r.question() == null ? List.of(r.ticket()) : List.of(r.ticket(), r.question());
		Set<String> freshIds = fresh.stream().map(Draft::getId).collect(Collectors.toSet());
		List<Draft> stale = drafts.findByIssueId(r.issueId()).stream()
				.filter(d -> d.getKind() == DraftKind.TICKET || d.getKind() == DraftKind.QUESTION)
				.filter(d -> !freshIds.contains(d.getId()))
				.toList();
		drafts.deleteAll(stale);
		drafts.flush();
		drafts.saveAll(fresh);
	}

	/** 이슈 하나의 계산 결과. question은 m ≥ 1인 키가 없으면 null. */
	public record IssueResult(String issueId, List<String> postIds, IssueImpact impact, List<PostInfoCheck> infoChecks,
			List<IssueAction> actions, Draft ticket, Draft question) {
	}
}
