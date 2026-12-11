package com.opsassistant.draft;

import com.opsassistant.common.dto.BaseUpdateDto;
import com.opsassistant.common.dto.ChangeItemRefDto;
import com.opsassistant.common.dto.ClauseRefDto;
import com.opsassistant.common.dto.CountDto;
import com.opsassistant.common.dto.MissingSummaryDto;
import com.opsassistant.common.dto.VersionCountDto;
import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.DecisionAction;
import com.opsassistant.common.type.DraftKind;
import com.opsassistant.common.type.DraftStatus;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.CountsVersion;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.MissingInfo;
import com.opsassistant.counting.Period;
import com.opsassistant.counting.PostFact;
import com.opsassistant.counting.UpdateFact;
import com.opsassistant.counting.Windows;
import com.opsassistant.draft.dto.ApprovalDto;
import com.opsassistant.draft.dto.DraftCountsSnapshot;
import com.opsassistant.draft.dto.DraftResponse;
import com.opsassistant.draft.dto.QuestionLocked;
import com.opsassistant.draft.dto.TicketLocked;
import com.opsassistant.issue.IssueContext;
import com.opsassistant.issue.IssueContextLoader;
import com.opsassistant.issue.IssueImpact;
import com.opsassistant.issue.IssueImpactRepository;
import com.opsassistant.issue.dto.DraftRefDto;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.post.PostViewAssembler;
import com.opsassistant.update.ChangeItemRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 초안 조회 (API 1.4 GET /drafts/{draftId}). "초안 + 방문자의 유효한 승인 기록 → 응답" 조립은 결정 API도 쓰도록
 * {@link #assemble(Draft, IssueContext, ApprovalRecord)}로 둔다. 상태는 그 방문자의 approval_record(superseded = false)로
 * 계산하고, 기록이 없으면 PENDING에 고정 데이터의 초안 내용 그대로다.
 */
@Service
public class DraftQueryService {

	/** 1순위에서 조회할 수 있는 초안 종류. ANSWER(2순위), KNOWN_ISSUE(3순위)는 404. */
	public static final Set<DraftKind> SUPPORTED_KINDS = Set.of(DraftKind.TICKET, DraftKind.QUESTION);

	static final String BASE_DATE_NOTE = "추정 출시일 기준 비교";
	static final int REPRESENTATIVE_MAX = 3;

	private static final Map<DraftKind, List<String>> EDITABLE_KEYS = Map.of(
			DraftKind.TICKET, List.of("title", "symptom", "reproHints", "severity", "severityReason"),
			DraftKind.QUESTION, List.of("body"));

	private final DraftRepository drafts;
	private final ApprovalRecordRepository approvals;
	private final IssueContextLoader contexts;
	private final IssueImpactRepository impacts;
	private final ChangeItemRepository changeItems;
	private final ManualClauseRepository clauses;
	private final PostRepository posts;
	private final PostViewAssembler postViews;
	private final OpsProperties props;
	private final JsonMapper json;

	public DraftQueryService(DraftRepository drafts, ApprovalRecordRepository approvals, IssueContextLoader contexts,
			IssueImpactRepository impacts, ChangeItemRepository changeItems, ManualClauseRepository clauses,
			PostRepository posts, PostViewAssembler postViews, OpsProperties props, JsonMapper json) {
		this.drafts = drafts;
		this.approvals = approvals;
		this.contexts = contexts;
		this.impacts = impacts;
		this.changeItems = changeItems;
		this.clauses = clauses;
		this.posts = posts;
		this.postViews = postViews;
		this.props = props;
		this.json = json;
	}

	/** 없는 초안, 1순위가 아닌 종류, 그 방문자에게 보이지 않는 이슈의 초안은 404 NOT_FOUND. */
	@Transactional(readOnly = true)
	public DraftResponse get(String draftId, String visitorId) {
		Draft draft = requireDraft(draftId);
		IssueContext ctx = contexts.current(draft.getIssueId(), visitorId);
		return assemble(draft, ctx, currentRecord(draftId, visitorId).orElse(null));
	}

	/** 조회할 수 있는 초안을 찾는다. 없거나 1순위가 아닌 종류면 404. 이슈 가시성은 따로 본다. */
	public Draft requireDraft(String draftId) {
		Draft draft = drafts.findById(draftId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		if (!SUPPORTED_KINDS.contains(draft.getKind())) {
			throw new ApiException(ErrorCode.NOT_FOUND);
		}
		return draft;
	}

	/** 그 방문자의 유효한(superseded = false) 기록. */
	@Transactional(readOnly = true)
	public Optional<ApprovalRecord> currentRecord(String draftId, String visitorId) {
		return approvals.findByVisitorIdAndDraftIdInAndSupersededFalse(visitorId, List.of(draftId)).stream()
				.findFirst();
	}

	/**
	 * 초안 + 방문자 기록 → 응답. ctx는 그 방문자의 현재 소속 문맥(IssueContextLoader.current)이어야 한다.
	 * record가 null이면 PENDING, 고정 데이터의 서술 칸 그대로. 있으면 상태와 서술 칸(body_snapshot.editable)을 기록에서 가져온다.
	 */
	@Transactional(readOnly = true)
	public DraftResponse assemble(Draft draft, IssueContext ctx, ApprovalRecord record) {
		IssueAggregate a = ctx.aggregate();
		ObjectNode editable = originalEditable(draft);
		if (record != null && record.getBodySnapshot() != null) {
			JsonNode edited = record.getBodySnapshot().path("editable");
			for (String key : editableKeys(draft.getKind())) {
				if (edited.has(key)) {
					editable.set(key, edited.get(key));
				}
			}
		}
		Object locked = draft.getKind() == DraftKind.TICKET ? ticketLocked(ctx) : questionLocked(a);
		return new DraftResponse(draft.getId(), draft.getKind(), draft.getIssueId(), statusOf(record), editable,
				locked, a.stale(), CountsVersion.of(a), record == null ? null : approval(draft, record, a));
	}

	/** 이슈 상세의 drafts: 1순위 종류만, TICKET → QUESTION 순. */
	@Transactional(readOnly = true)
	public List<DraftRefDto> draftRefs(String issueId, String visitorId) {
		List<Draft> issueDrafts = drafts.findByIssueId(issueId).stream()
				.filter(d -> SUPPORTED_KINDS.contains(d.getKind()))
				.sorted(Comparator.comparing(Draft::getKind).thenComparing(Draft::getId))
				.toList();
		if (issueDrafts.isEmpty()) {
			return List.of();
		}
		Map<String, ApprovalRecord> byDraft = approvals
				.findByVisitorIdAndDraftIdInAndSupersededFalse(visitorId,
						issueDrafts.stream().map(Draft::getId).toList())
				.stream()
				.collect(Collectors.toMap(ApprovalRecord::getDraftId, Function.identity(), (x, y) -> x));
		return issueDrafts.stream()
				.map(d -> new DraftRefDto(d.getId(), d.getKind(), statusOf(byDraft.get(d.getId()))))
				.toList();
	}

	/** 고칠 수 있는 칸의 키(ERD 3.3 narrative). */
	public static List<String> editableKeys(DraftKind kind) {
		return EDITABLE_KEYS.getOrDefault(kind, List.of());
	}

	/** 고정 데이터의 서술 칸. 종류의 키만, 그 순서로. 없는 키는 null. */
	public ObjectNode originalEditable(Draft draft) {
		ObjectNode node = json.createObjectNode();
		JsonNode narrative = draft.getNarrative();
		for (String key : editableKeys(draft.getKind())) {
			JsonNode value = narrative == null ? null : narrative.get(key);
			if (value == null) {
				node.putNull(key);
			} else {
				node.set(key, value);
			}
		}
		return node;
	}

	public static DraftStatus statusOf(ApprovalRecord record) {
		if (record == null) {
			return DraftStatus.PENDING;
		}
		return record.getAction() == DecisionAction.APPROVE ? DraftStatus.APPROVED : DraftStatus.REJECTED;
	}

	/** 승인 기록 문구(기능명세서 2.4). 반려는 "반려됨". */
	public static String recordLabel(DraftKind kind, DecisionAction action) {
		if (action == DecisionAction.REJECT) {
			return "반려됨";
		}
		return switch (kind) {
			case TICKET -> "티켓 생성됨";
			case QUESTION -> "기록됨";
			case ANSWER -> "발송됨";
			case KNOWN_ISSUE -> "게시됨";
		};
	}

	// ---------------------------------------------------------------- locked

	private TicketLocked ticketLocked(IssueContext ctx) {
		IssueAggregate a = ctx.aggregate();
		IssueImpact impact = impacts.findById(ctx.issueId()).orElse(null);
		UpdateFact base = a.baseUpdate();
		List<String> clauseIds = impact == null || impact.getClauseIds() == null ? List.of() : impact.getClauseIds();
		return new TicketLocked(
				a.affectedVersions().stream().map(VersionCountDto::from).toList(),
				a.counts().stream().map(CountDto::from).toList(),
				BaseUpdateDto.from(base),
				base != null && base.baseDateEstimated() ? BASE_DATE_NOTE : null,
				postViews.views(representativePostIds(ctx), ctx.state()),
				impact == null || impact.getRelatedChangeItemId() == null ? null
						: ChangeItemRefDto.from(changeItems.findById(impact.getRelatedChangeItemId()).orElse(null)),
				clauseRefs(clauseIds));
	}

	private QuestionLocked questionLocked(IssueAggregate a) {
		List<String> clauseIds = a.missingInfo().stream()
				.filter(m -> m.missing() > 0)
				.map(MissingInfo::clauseId)
				.toList();
		return new QuestionLocked(a.missingInfo().stream().map(MissingSummaryDto::from).toList(),
				clauseRefs(clauseIds));
	}

	/** 관련 리뷰 중 기준 업데이트의 후 기간에 든 글, 본문이 긴 순(같으면 글 ID 순) 3건까지. 본문은 길이만 DB에서 센다. */
	private List<String> representativePostIds(IssueContext ctx) {
		UpdateFact base = ctx.aggregate().baseUpdate();
		if (base == null || base.baseDate() == null) {
			return List.of();
		}
		Period after = Windows.after(base.baseDate(), props.windowDays());
		List<String> candidates = ctx.state().postsOf(ctx.issueId()).stream()
				.filter(p -> p.channel() == Channel.REVIEW && after.contains(p.postedOn()))
				.map(PostFact::id)
				.toList();
		if (candidates.isEmpty()) {
			return List.of();
		}
		Map<String, Integer> lengths = new HashMap<>();
		for (Object[] row : posts.findBodyLengths(candidates)) {
			lengths.put((String) row[0], ((Number) row[1]).intValue());
		}
		return candidates.stream()
				.sorted(Comparator.comparingInt((String id) -> lengths.getOrDefault(id, 0)).reversed()
						.thenComparing(Comparator.naturalOrder()))
				.limit(REPRESENTATIVE_MAX)
				.toList();
	}

	private List<ClauseRefDto> clauseRefs(Collection<String> orderedIds) {
		Set<String> unique = new LinkedHashSet<>(orderedIds);
		Map<String, ManualClause> byId = clauses.findAllById(unique).stream()
				.collect(Collectors.toMap(ManualClause::getId, Function.identity()));
		List<ClauseRefDto> result = new ArrayList<>();
		for (String id : unique) {
			ManualClause c = byId.get(id);
			if (c != null) {
				result.add(ClauseRefDto.from(c));
			}
		}
		return result;
	}

	// ---------------------------------------------------------------- approval

	private ApprovalDto approval(Draft draft, ApprovalRecord r, IssueAggregate now) {
		DraftCountsSnapshot snap = readCounts(r.getCountsSnapshot());
		return new ApprovalDto(r.getAction(), r.getEdited(), r.getDecidedAt(), recordLabel(draft.getKind(), r.getAction()),
				r.getBodySnapshot(), snap.counts(), snap.channelCounts(), snap.postCount(), now.postCount(),
				r.getRejectReasonCode(), r.getRejectReasonText());
	}

	/** counts_snapshot을 {@link DraftCountsSnapshot} 모양으로 읽는다. 객체가 아니면 빈 값. */
	DraftCountsSnapshot readCounts(JsonNode node) {
		if (node == null || !node.isObject()) {
			return DraftCountsSnapshot.empty();
		}
		return json.treeToValue(node, DraftCountsSnapshot.class);
	}
}
