package com.opsassistant.issue;

import com.opsassistant.common.dto.BaseUpdateDto;
import com.opsassistant.common.dto.ChangeItemRefDto;
import com.opsassistant.common.dto.ChannelCountsDto;
import com.opsassistant.common.dto.ClauseRefDto;
import com.opsassistant.common.dto.CountDto;
import com.opsassistant.common.dto.VersionCountDto;
import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.page.PageParams;
import com.opsassistant.common.page.PageResponse;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.CountsVersion;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.MissingInfo;
import com.opsassistant.counting.PostFact;
import com.opsassistant.counting.PostSortKey;
import com.opsassistant.counting.PostSorter;
import com.opsassistant.draft.DraftQueryService;
import com.opsassistant.issue.dto.ActionDto;
import com.opsassistant.issue.dto.DraftRefDto;
import com.opsassistant.issue.dto.ImpactDto;
import com.opsassistant.issue.dto.IssueDetailResponse;
import com.opsassistant.issue.dto.MissingInfoDto;
import com.opsassistant.issue.dto.OverlapDto;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.post.PostDto;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.post.PostViewAssembler;
import com.opsassistant.update.ChangeItemRepository;
import com.opsassistant.visitor.LiveResult.Judgment;
import com.opsassistant.visitor.VisitorReplay;
import com.opsassistant.visitor.VisitorReplayRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 이슈 상세, 기준 스냅샷, 묶인 글 목록 (API 1.3). 숫자·판정·긴급도·stale은 IssueAggregate에서 가져온다. */
@Service
public class IssueQueryService {

	/** at 쿼리가 받는 유일한 값. */
	public static final String AT_BASIS = "basis";

	private static final Comparator<VisitorReplay> LATEST_REPLAY_FIRST = Comparator
			.comparing(VisitorReplay::getAppliedAt).reversed()
			.thenComparing(VisitorReplay::getPostId);

	private final IssueContextLoader contexts;
	private final IssueImpactRepository impacts;
	private final IssueActionRepository actions;
	private final ChangeItemRepository changeItems;
	private final ManualClauseRepository clauses;
	private final PostJudgmentRepository judgments;
	private final VisitorReplayRepository replays;
	private final IssueStatusResolver statusResolver;
	private final DraftQueryService drafts;
	private final PostViewAssembler postViews;
	private final OpsProperties props;

	public IssueQueryService(IssueContextLoader contexts, IssueImpactRepository impacts,
			IssueActionRepository actions, ChangeItemRepository changeItems, ManualClauseRepository clauses,
			PostJudgmentRepository judgments, VisitorReplayRepository replays, IssueStatusResolver statusResolver,
			DraftQueryService drafts, PostViewAssembler postViews, OpsProperties props) {
		this.contexts = contexts;
		this.impacts = impacts;
		this.actions = actions;
		this.changeItems = changeItems;
		this.clauses = clauses;
		this.judgments = judgments;
		this.replays = replays;
		this.statusResolver = statusResolver;
		this.drafts = drafts;
		this.postViews = postViews;
		this.props = props;
	}

	/** GET /issues/{issueId}: 방문자의 현재 소속 기준. */
	@Transactional(readOnly = true)
	public IssueDetailResponse detail(String issueId, String visitorId) {
		return assemble(contexts.current(issueId, visitorId), visitorId);
	}

	/** GET /issues/{issueId}/snapshot?at=basis: 고정 데이터의 초기 소속 기준. status만 방문자의 현재 값. */
	@Transactional(readOnly = true)
	public IssueDetailResponse snapshot(String issueId, String visitorId, String at) {
		requireBasis(at);
		return assemble(contexts.basis(issueId, visitorId), visitorId);
	}

	/** GET /issues/{issueId}/posts. at null = 현재 소속, "basis" = 고정 데이터의 초기 소속. */
	@Transactional(readOnly = true)
	public PageResponse<PostDto> posts(String issueId, String visitorId, String page, String size,
			String missingInfoKey, String at) {
		if (at != null) {
			requireBasis(at);
		}
		InfoKeyFilter filter = InfoKeyFilter.parse(missingInfoKey);
		PageParams params = PageParams.of(page, size, props.postPageSize());
		IssueContext ctx = at == null ? contexts.current(issueId, visitorId) : contexts.basis(issueId, visitorId);

		List<PostFact> members = ctx.state().postsOf(issueId);
		if (filter != null) {
			Set<String> missing = new HashSet<>();
			ctx.aggregate().missingInfo().stream()
					.filter(m -> m.infoKey() == filter.key())
					.forEach(m -> missing.addAll(m.missingPostIds()));
			members = members.stream().filter(p -> missing.contains(p.id())).toList();
		}
		List<String> sortedIds = members.stream()
				.map(p -> new PostSortKey(p.id(), null, p.postedOn()))
				.sorted(PostSorter.BY_DATE_ID)
				.map(PostSortKey::postId)
				.toList();
		PageResponse<String> pageOfIds = PageResponse.slice(sortedIds, params);
		return new PageResponse<>(postViews.views(pageOfIds.items(), ctx.state()), pageOfIds.page(),
				pageOfIds.size(), pageOfIds.total());
	}

	private IssueDetailResponse assemble(IssueContext ctx, String visitorId) {
		Issue issue = ctx.issue();
		IssueAggregate a = ctx.aggregate();
		boolean visitorMade = issue.getOrigin() == IssueOrigin.VISITOR;
		IssueImpact impact = visitorMade ? null : impacts.findById(issue.getId()).orElse(null);

		Set<String> clauseIds = new HashSet<>();
		a.missingInfo().forEach(m -> clauseIds.add(m.clauseId()));
		List<IssueAction> actionRows = visitorMade ? List.of() : actions.findByIssueIdOrderBySeq(issue.getId());
		actionRows.forEach(r -> clauseIds.add(r.getClauseId()));
		Map<String, ManualClause> clauseById = clauses.findAllById(clauseIds).stream()
				.collect(Collectors.toMap(ManualClause::getId, Function.identity()));

		ImpactDto impactDto = new ImpactDto(BaseUpdateDto.from(a.baseUpdate()),
				a.counts().stream().map(CountDto::from).toList(),
				a.overlaps().stream().map(OverlapDto::from).toList(),
				impact == null || impact.getRelatedChangeItemId() == null ? null
						: ChangeItemRefDto.from(changeItems.findById(impact.getRelatedChangeItemId()).orElse(null)),
				impact == null ? null : impact.getReason(),
				impact == null ? null : impact.getEvidenceInsufficient(),
				a.stale());

		List<MissingInfoDto> missingInfo = new ArrayList<>();
		for (MissingInfo m : a.missingInfo()) {
			missingInfo.add(new MissingInfoDto(m.infoKey(), m.label(), m.required(), m.missing(),
					clauseRef(clauseById, m.clauseId())));
		}
		List<ActionDto> actionDtos = actionRows.stream()
				.map(r -> new ActionDto(r.getKind(), r.getText(), clauseRef(clauseById, r.getClauseId()), r.getOwner(),
						r.getDue(), r.getDone()))
				.toList();
		List<DraftRefDto> draftRefs = ctx.basis() || visitorMade ? List.of()
				: drafts.draftRefs(issue.getId(), visitorId);

		return new IssueDetailResponse(issue.getId(), issue.getPackageId(), issue.getTitle(), TypeLabel.BUG,
				a.urgency(), issue.getOrigin(), statusResolver.resolve(issue.getId(), visitorId), a.empty(),
				a.hasSynthetic(), summary(ctx, visitorId, visitorMade), a.stale(), impactDto,
				ChannelCountsDto.from(a.channelCounts()),
				a.affectedVersions().stream().map(VersionCountDto::from).toList(),
				missingInfo, actionDtos, a.stale(), draftRefs, null, null,
				ctx.basis() ? null : CountsVersion.of(a));
	}

	/**
	 * 방문자가 만든 이슈는 null. 기준 스냅샷은 고정 요약. 그 밖에는 그 방문자가 이 이슈로 재생한 재생 대기 글의 재생 뒤 요약
	 * (post_judgment.issue_summary_after, 가장 늦게 재생한 글)이 있으면 그것, 없으면 고정 요약(기능명세서 4.2).
	 */
	private String summary(IssueContext ctx, String visitorId, boolean visitorMade) {
		if (visitorMade) {
			return null;
		}
		String fixed = ctx.issue().getSummary();
		if (ctx.basis()) {
			return fixed;
		}
		List<VisitorReplay> replayRows = replays.findByVisitorIdAndPackageId(visitorId, ctx.issue().getPackageId());
		if (replayRows.isEmpty()) {
			return fixed;
		}
		Set<String> pendingIds = ctx.snapshot().posts().stream()
				.filter(p -> p.seedRole() == SeedRole.PENDING)
				.map(PostFact::id)
				.collect(Collectors.toSet());
		List<VisitorReplay> pendingReplays = replayRows.stream()
				.filter(r -> pendingIds.contains(r.getPostId()))
				.sorted(LATEST_REPLAY_FIRST)
				.toList();
		Map<String, PostJudgment> judgmentById = judgments
				.findAllById(pendingReplays.stream().map(VisitorReplay::getPostId).toList()).stream()
				.collect(Collectors.toMap(PostJudgment::getPostId, Function.identity()));
		return pendingReplays.stream()
				.map(r -> Judgment.effective(ctx.state().liveJudgment(r.getPostId()), judgmentById.get(r.getPostId())))
				.filter(Objects::nonNull)
				.filter(j -> ctx.issueId().equals(j.issueId()) && j.issueSummaryAfter() != null)
				.map(Judgment::issueSummaryAfter)
				.findFirst()
				.orElse(fixed);
	}

	private static ClauseRefDto clauseRef(Map<String, ManualClause> byId, String clauseId) {
		ManualClause c = clauseId == null ? null : byId.get(clauseId);
		return c == null ? null : ClauseRefDto.from(c);
	}

	private static void requireBasis(String at) {
		if (!AT_BASIS.equals(at)) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
	}

	/** missingInfoKey 쿼리: 네 키(InfoKey) 중 하나만. 대소문자를 구분한다. */
	private record InfoKeyFilter(InfoKey key) {

		static InfoKeyFilter parse(String raw) {
			if (raw == null) {
				return null;
			}
			for (InfoKey k : InfoKey.values()) {
				if (k.name().equals(raw)) {
					return new InfoKeyFilter(k);
				}
			}
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
	}
}
