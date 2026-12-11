package com.opsassistant.prepcard;

import com.opsassistant.common.dto.ChannelCountsDto;
import com.opsassistant.common.dto.ClauseRefDto;
import com.opsassistant.common.dto.CountDto;
import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.BasisType;
import com.opsassistant.common.type.DecisionAction;
import com.opsassistant.common.type.PrepCardStatus;
import com.opsassistant.common.type.PrepItemStatus;
import com.opsassistant.common.type.UpdateStatus;
import com.opsassistant.counting.ChannelCounter;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.counting.UpdateFact;
import com.opsassistant.counting.UpdateStatusCalculator;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.draft.ApprovalRecord;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueImpact;
import com.opsassistant.issue.IssueImpactRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.prepcard.dto.ChangeItemDetailDto;
import com.opsassistant.prepcard.dto.IssueRefDto;
import com.opsassistant.prepcard.dto.LinkedChangeDto;
import com.opsassistant.prepcard.dto.NotRegisteredResponse;
import com.opsassistant.prepcard.dto.ObservedDto;
import com.opsassistant.prepcard.dto.PrepApprovalDto;
import com.opsassistant.prepcard.dto.PrepCardResponse;
import com.opsassistant.prepcard.dto.PrepItemDto;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.update.AppUpdate;
import com.opsassistant.update.AppUpdateRepository;
import com.opsassistant.update.ChangeItem;
import com.opsassistant.update.ChangeItemRepository;
import com.opsassistant.update.ReleaseNote;
import com.opsassistant.update.ReleaseNoteRepository;
import com.opsassistant.visitor.VisitorReleaseNote;
import com.opsassistant.visitor.VisitorReleaseNoteId;
import com.opsassistant.visitor.VisitorReleaseNoteRepository;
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
 * 준비 카드 조회 (API 1.5 GET /updates/{updateId}/prep-card). 등록(visitor_release_note)이 기록된 방문자에게만 카드를 보이고, 항목 상태는
 * 그 방문자의 approval_record(PREP_ITEM, superseded = false)로 계산한다. 근거 건수는 저장된 basis_counts(근거 기준 시각의 복사본)를
 * 그대로 내고, currentCounts만 방문자의 현재 소속으로 다시 센다. Claude·RAG 포트를 부르지 않는다.
 */
@Service
public class PrepCardQueryService {

	/** 고칠 수 있는 칸(ERD 3.4 prep_card_item.narrative). */
	public static final List<String> EDITABLE_KEYS = List.of("expectedInquiries", "preCheckRequest",
			"answerTemplateKo", "answerTemplateJa", "answerTemplateJaKo", "watchItem");

	static final List<String> APPROVED_LABELS = List.of("준비됨", "요청 기록됨");
	static final List<String> REJECTED_LABELS = List.of("반려됨");

	private final AppUpdateRepository updates;
	private final ReleaseNoteRepository notes;
	private final PrepCardRepository cards;
	private final PrepCardItemRepository items;
	private final PrepApprovalRepository approvals;
	private final VisitorReleaseNoteRepository registrations;
	private final ChangeItemRepository changeItems;
	private final IssueRepository issues;
	private final IssueImpactRepository impacts;
	private final ManualClauseRepository clauses;
	private final FixedSnapshotProvider snapshots;
	private final VisibleStateService visibleStates;
	private final JsonMapper json;

	public PrepCardQueryService(AppUpdateRepository updates, ReleaseNoteRepository notes, PrepCardRepository cards,
			PrepCardItemRepository items, PrepApprovalRepository approvals, VisitorReleaseNoteRepository registrations,
			ChangeItemRepository changeItems, IssueRepository issues, IssueImpactRepository impacts,
			ManualClauseRepository clauses, FixedSnapshotProvider snapshots, VisibleStateService visibleStates,
			JsonMapper json) {
		this.updates = updates;
		this.notes = notes;
		this.cards = cards;
		this.items = items;
		this.approvals = approvals;
		this.registrations = registrations;
		this.changeItems = changeItems;
		this.issues = issues;
		this.impacts = impacts;
		this.clauses = clauses;
		this.snapshots = snapshots;
		this.visibleStates = visibleStates;
		this.json = json;
	}

	// ---------------------------------------------------------------- 조회

	/** 없는 업데이트는 404. 등록이 기록되기 전이면 { registered: false }. */
	@Transactional(readOnly = true)
	public Object get(String updateId, String visitorId) {
		AppUpdate update = requireUpdate(updateId);
		Optional<PrepCard> card = registeredCard(updateId, visitorId);
		if (card.isEmpty()) {
			return NotRegisteredResponse.INSTANCE;
		}
		return assemble(card.get(), update, visitorId);
	}

	/** 카드 + 방문자 기록 → 응답. */
	@Transactional(readOnly = true)
	public PrepCardResponse assemble(PrepCard card, AppUpdate update, String visitorId) {
		List<PrepItemDto> dtos = itemViews(card, update, visitorId);
		ReleaseNote note = notes.findById(card.getReleaseNoteId()).orElse(null);
		return new PrepCardResponse(true, card.getId(), update.getId(), update.getLabel(),
				PrepCardStatusCalculator.of(dtos.stream().map(PrepItemDto::status).toList()), card.getBasisAt(),
				note == null || note.getSynthetic(), dtos);
	}

	/** 타임라인의 prepCardStatus: 등록이 기록된 (업데이트 → 상태). 등록하지 않은 업데이트는 넣지 않는다. */
	@Transactional(readOnly = true)
	public Map<String, PrepCardStatus> statusesFor(String visitorId, Collection<VisitorReleaseNote> registered) {
		Map<String, PrepCardStatus> result = new HashMap<>();
		for (VisitorReleaseNote r : registered) {
			cards.findByReleaseNoteId(r.getReleaseNoteId()).ifPresent(card -> {
				List<String> itemIds = items.findByCardIdOrderBySeq(card.getId()).stream()
						.map(PrepCardItem::getId)
						.toList();
				Map<String, ApprovalRecord> records = currentRecords(itemIds, visitorId);
				result.put(r.getUpdateId(), PrepCardStatusCalculator.of(itemIds.stream()
						.map(id -> statusOf(records.get(id)))
						.toList()));
			});
		}
		return result;
	}

	// ---------------------------------------------------------------- 등록·대상

	public AppUpdate requireUpdate(String updateId) {
		return updates.findById(updateId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
	}

	/** 예정 업데이트인지(FR-04): 타임라인과 같은 계산(데모 기준일보다 기준일이 늦다). */
	public boolean isPlanned(AppUpdate u) {
		UpdateFact fact = new UpdateFact(u.getId(), u.getLabel(), u.getKind(), u.getBaseDate(),
				u.getBaseDateEstimated(), u.getPlanned());
		return UpdateStatusCalculator.status(fact, visibleStates.rules()) == UpdateStatus.PLANNED;
	}

	/** 그 방문자가 등록한 판의 카드. 등록이 기록되지 않았으면 비어 있다. */
	public Optional<PrepCard> registeredCard(String updateId, String visitorId) {
		return registrations.findById(new VisitorReleaseNoteId(visitorId, updateId))
				.flatMap(r -> cards.findByReleaseNoteId(r.getReleaseNoteId()));
	}

	/** 업데이트의 지금 카드: 대체되지 않은 릴리스 노트 판 중 카드가 있는 가장 새 판. */
	public Optional<PrepCard> currentCard(String updateId) {
		return notes.findByUpdateId(updateId).stream()
				.filter(n -> !n.getSuperseded())
				.sorted(Comparator.comparingInt(ReleaseNote::getRevision).reversed())
				.map(n -> cards.findByReleaseNoteId(n.getId()))
				.flatMap(Optional::stream)
				.findFirst();
	}

	/** 카드가 이 방문자에게 등록돼 있는지. 등록한 판의 카드가 바로 이 카드여야 한다. */
	public boolean isRegistered(PrepCard card, String visitorId) {
		ReleaseNote note = notes.findById(card.getReleaseNoteId()).orElse(null);
		if (note == null) {
			return false;
		}
		return registrations.findById(new VisitorReleaseNoteId(visitorId, note.getUpdateId()))
				.map(r -> r.getReleaseNoteId().equals(card.getReleaseNoteId()))
				.orElse(false);
	}

	/** 카드의 업데이트. */
	public AppUpdate updateOf(PrepCard card) {
		ReleaseNote note = notes.findById(card.getReleaseNoteId())
				.orElseThrow(() -> new IllegalStateException("prep card without release note: " + card.getId()));
		return requireUpdate(note.getUpdateId());
	}

	// ---------------------------------------------------------------- 기록

	Map<String, ApprovalRecord> currentRecords(Collection<String> itemIds, String visitorId) {
		if (itemIds.isEmpty()) {
			return Map.of();
		}
		return approvals.findByVisitorIdAndPrepCardItemIdInAndSupersededFalse(visitorId, itemIds).stream()
				.collect(Collectors.toMap(ApprovalRecord::getPrepCardItemId, Function.identity(), (x, y) -> x));
	}

	static PrepItemStatus statusOf(ApprovalRecord record) {
		if (record == null) {
			return PrepItemStatus.PENDING;
		}
		return record.getAction() == DecisionAction.APPROVE ? PrepItemStatus.APPROVED : PrepItemStatus.REJECTED;
	}

	/** 고정 데이터의 서술 칸. 여섯 키만, 그 순서로. 없는 키는 null. */
	ObjectNode originalEditable(PrepCardItem item) {
		ObjectNode node = json.createObjectNode();
		JsonNode narrative = item.getNarrative();
		for (String key : EDITABLE_KEYS) {
			JsonNode value = narrative == null ? null : narrative.get(key);
			if (value == null) {
				node.putNull(key);
			} else {
				node.set(key, value);
			}
		}
		return node;
	}

	// ---------------------------------------------------------------- 항목 조립

	List<PrepItemDto> itemViews(PrepCard card, AppUpdate update, String visitorId) {
		List<PrepCardItem> rows = items.findByCardIdOrderBySeq(card.getId());
		if (rows.isEmpty()) {
			return List.of();
		}
		Map<String, ApprovalRecord> records = currentRecords(rows.stream().map(PrepCardItem::getId).toList(),
				visitorId);
		Lookups lookups = lookups(rows, update.getPackageId(), visitorId);
		List<PrepItemDto> result = new ArrayList<>();
		for (PrepCardItem row : rows) {
			result.add(view(row, records.get(row.getId()), lookups));
		}
		return result;
	}

	private record Lookups(Map<String, ChangeItem> changeItems, Map<String, Issue> issues,
			Map<String, IssueImpact> impacts, Map<String, String> updateLabels, Map<String, ManualClause> clauses,
			FixedSnapshot snapshot, VisibleState state) {
	}

	private Lookups lookups(List<PrepCardItem> rows, String packageId, String visitorId) {
		Set<String> issueIds = rows.stream()
				.filter(r -> r.getBasisType() == BasisType.PAST_ISSUE && r.getBasisIssueId() != null)
				.map(PrepCardItem::getBasisIssueId)
				.collect(Collectors.toCollection(LinkedHashSet::new));
		Map<String, Issue> issueById = byId(issues.findAllById(issueIds), Issue::getId);
		Map<String, IssueImpact> impactById = byId(impacts.findAllById(issueIds), IssueImpact::getIssueId);
		Set<String> changeIds = new LinkedHashSet<>();
		rows.forEach(r -> changeIds.add(r.getChangeItemId()));
		impactById.values().stream()
				.map(IssueImpact::getRelatedChangeItemId)
				.filter(java.util.Objects::nonNull)
				.forEach(changeIds::add);
		Map<String, ChangeItem> changeById = byId(changeItems.findAllById(changeIds), ChangeItem::getId);
		Map<String, String> updateLabels = updates.findAllById(changeById.values().stream()
				.map(ChangeItem::getUpdateId)
				.collect(Collectors.toSet())).stream()
				.collect(Collectors.toMap(AppUpdate::getId, AppUpdate::getLabel));
		Set<String> clauseIds = new LinkedHashSet<>();
		rows.forEach(r -> {
			if (r.getBasisClauseIds() != null) {
				clauseIds.addAll(r.getBasisClauseIds());
			}
		});
		Map<String, ManualClause> clauseById = byId(clauses.findAllById(clauseIds), ManualClause::getId);
		boolean needsState = !issueIds.isEmpty();
		return new Lookups(changeById, issueById, impactById, updateLabels, clauseById,
				needsState ? snapshots.get(packageId) : null,
				needsState ? visibleStates.forVisitor(packageId, visitorId) : null);
	}

	private PrepItemDto view(PrepCardItem row, ApprovalRecord record, Lookups l) {
		ObjectNode editable = originalEditable(row);
		if (record != null && record.getBodySnapshot() != null) {
			JsonNode edited = record.getBodySnapshot().path("editable");
			for (String key : EDITABLE_KEYS) {
				if (edited.has(key)) {
					editable.set(key, edited.get(key));
				}
			}
		}
		boolean past = row.getBasisType() == BasisType.PAST_ISSUE && row.getBasisIssueId() != null;
		ObservedDto observed = past ? observed(row, l) : null;
		LinkedChangeDto linked = past ? linkedChange(row.getBasisIssueId(), l) : null;
		List<ClauseRefDto> clauseRefs = new ArrayList<>();
		if (row.getBasisClauseIds() != null) {
			for (String id : new LinkedHashSet<>(row.getBasisClauseIds())) {
				ManualClause c = l.clauses().get(id);
				if (c != null) {
					clauseRefs.add(ClauseRefDto.from(c));
				}
			}
		}
		return new PrepItemDto(row.getId(), row.getSeq(), statusOf(record),
				ChangeItemDetailDto.from(l.changeItems().get(row.getChangeItemId())), row.getBasisType(),
				row.getBasisReason(), observed, linked, clauseRefs, editable, approval(record));
	}

	private ObservedDto observed(PrepCardItem row, Lookups l) {
		String issueId = row.getBasisIssueId();
		Issue issue = l.issues().get(issueId);
		JsonNode basis = row.getBasisCounts() == null ? json.createObjectNode() : row.getBasisCounts();
		JsonNode baseUpdate = nullIfMissing(basis.get("baseUpdate"));
		JsonNode counts = basis.get("counts") == null || basis.get("counts").isNull() ? json.createArrayNode()
				: basis.get("counts");
		JsonNode channelCounts = nullIfMissing(basis.get("channelCounts"));
		int reviews = channelCounts == null ? 0 : channelCounts.path("review").asInt(0);
		String evidenceLabel = reviews > 0 ? "실제 리뷰 " + reviews + "건" : "가상 글만";

		String baseId = baseUpdate == null ? null : baseUpdate.path("id").asString(null);
		UpdateFact fixedBase = baseId == null ? null : l.snapshot().updates().stream()
				.filter(u -> u.id().equals(baseId))
				.findFirst()
				.orElse(null);
		List<CountDto> current = IssueAggregator
				.countsFor(issueId, fixedBase, l.state(), l.snapshot(), visibleStates.rules()).stream()
				.map(CountDto::from)
				.toList();
		ChannelCountsDto currentChannels = ChannelCountsDto.from(ChannelCounter.of(l.state().postsOf(issueId)));
		return new ObservedDto(new IssueRefDto(issueId, issue == null ? null : issue.getTitle()), evidenceLabel,
				baseUpdate, counts, current, channelCounts, currentChannels);
	}

	/** 근거 이슈의 관련 가능성 항목(issue_impact.related_change_item_id). 없으면 null. */
	private LinkedChangeDto linkedChange(String issueId, Lookups l) {
		IssueImpact impact = l.impacts().get(issueId);
		if (impact == null || impact.getRelatedChangeItemId() == null) {
			return null;
		}
		ChangeItem c = l.changeItems().get(impact.getRelatedChangeItemId());
		if (c == null) {
			return null;
		}
		return new LinkedChangeDto(c.getId(), c.getKind(), c.getTitle(), l.updateLabels().get(c.getUpdateId()),
				c.getSynthetic());
	}

	private static PrepApprovalDto approval(ApprovalRecord r) {
		if (r == null) {
			return null;
		}
		boolean approved = r.getAction() == DecisionAction.APPROVE;
		return new PrepApprovalDto(r.getAction(), r.getEdited(), r.getDecidedAt(),
				approved ? APPROVED_LABELS : REJECTED_LABELS, r.getBodySnapshot(), r.getRejectReasonCode(),
				r.getRejectReasonText());
	}

	private static JsonNode nullIfMissing(JsonNode n) {
		return n == null || n.isNull() || n.isMissingNode() ? null : n;
	}

	private static <T> Map<String, T> byId(List<T> rows, Function<T, String> id) {
		return rows.stream().collect(Collectors.toMap(id, Function.identity(), (x, y) -> x));
	}
}
