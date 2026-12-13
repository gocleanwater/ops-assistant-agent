package com.opsassistant.prepcard;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.ApprovalTargetType;
import com.opsassistant.common.type.DecisionAction;
import com.opsassistant.common.type.PrepItemStatus;
import com.opsassistant.common.type.RejectReason;
import com.opsassistant.common.validation.TextLimits;
import com.opsassistant.draft.ApprovalRecord;
import com.opsassistant.prepcard.dto.PrepCardResponse;
import com.opsassistant.prepcard.dto.PrepDecisionRequest;
import com.opsassistant.prepcard.dto.PrepDecisionResponse;
import com.opsassistant.prepcard.dto.PrepItemDto;
import com.opsassistant.update.AppUpdate;
import com.opsassistant.visitor.VisitorService;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 준비 카드 항목 결정과 모두 승인 (API 1.5, FR-11, 기능명세서 4.4). 초안 결정과 같은 틀이다: 한 트랜잭션 안에서 ① 방문자 잠금 ② 대상(404)
 * ③ 등록이 기록됐는지(409 NOT_REGISTERED) ④ 요청 검증(400) ⑤ 이미 승인됐는지(409 ALREADY_DECIDED) ⑥ 이전 기록 superseded + 새 기록
 * ⑦ 응답. countsVersion은 쓰지 않는다(근거 건수가 고정 값). 409·400이면 아무것도 저장하지 않는다.
 */
@Service
public class PrepCardDecisionService {

	private final VisitorService visitors;
	private final PrepCardRepository cards;
	private final PrepCardItemRepository items;
	private final PrepApprovalRepository approvals;
	private final PrepCardQueryService queries;
	private final JsonMapper json;
	private final Clock clock;

	public PrepCardDecisionService(VisitorService visitors, PrepCardRepository cards, PrepCardItemRepository items,
			PrepApprovalRepository approvals, PrepCardQueryService queries, JsonMapper json, Clock clock) {
		this.visitors = visitors;
		this.cards = cards;
		this.items = items;
		this.approvals = approvals;
		this.queries = queries;
		this.json = json;
		this.clock = clock;
	}

	@Transactional
	public PrepDecisionResponse decide(String itemId, String visitorId, PrepDecisionRequest request) {
		// ① 같은 방문자의 쓰기 요청은 여기서 줄을 선다.
		visitors.lock(visitorId);

		// ② 대상.
		PrepCardItem item = items.findById(itemId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		PrepCard card = cards.findById(item.getCardId()).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));

		// ③ 등록이 기록되기 전이면 결정할 수 없다.
		requireRegistered(card, visitorId);

		// ④ 요청 검증.
		ObjectNode edits = validate(request);

		// ⑤ 이미 승인된 항목.
		AppUpdate update = queries.updateOf(card);
		PrepItemDto shown = shownItem(card, update, visitorId, itemId);
		if (shown.status() == PrepItemStatus.APPROVED) {
			throw new ApiException(ErrorCode.ALREADY_DECIDED);
		}

		// ⑥ 지금 보이는 서술 칸(이전 기록 포함) 위에 고친 칸을 얹어 기록한다.
		ObjectNode finalEditable = ((ObjectNode) shown.editable()).deepCopy();
		edits.properties().forEach(e -> finalEditable.set(e.getKey(), e.getValue()));
		boolean edited = !finalEditable.equals(queries.originalEditable(item));
		boolean reject = request.action() == DecisionAction.REJECT;
		record(item, shown, visitorId, request.action(), finalEditable, edited,
				reject ? request.rejectReasonCode() : null, reject ? blankToNull(request.rejectReasonText()) : null);

		// ⑦ 결정을 반영한 항목과 카드 상태.
		PrepCardResponse after = queries.assemble(card, update, visitorId);
		PrepItemDto decided = after.items().stream()
				.filter(i -> i.id().equals(itemId))
				.findFirst()
				.orElseThrow();
		return new PrepDecisionResponse(decided, after.status());
	}

	/** 아직 PENDING인 항목을 고치지 않고 모두 승인한다. 반려된 항목은 그대로 둔다. */
	@Transactional
	public PrepCardResponse approveAll(String cardId, String visitorId) {
		visitors.lock(visitorId);
		PrepCard card = cards.findById(cardId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		requireRegistered(card, visitorId);
		AppUpdate update = queries.updateOf(card);
		List<PrepItemDto> shown = queries.itemViews(card, update, visitorId);
		Map<String, PrepCardItem> rows = items.findByCardIdOrderBySeq(cardId).stream()
				.collect(java.util.stream.Collectors.toMap(PrepCardItem::getId, r -> r));
		for (PrepItemDto view : shown) {
			if (view.status() != PrepItemStatus.PENDING) {
				continue;
			}
			PrepCardItem item = rows.get(view.id());
			ObjectNode editable = ((ObjectNode) view.editable()).deepCopy();
			record(item, view, visitorId, DecisionAction.APPROVE, editable,
					!editable.equals(queries.originalEditable(item)), null, null);
		}
		return queries.assemble(card, update, visitorId);
	}

	private void requireRegistered(PrepCard card, String visitorId) {
		if (!queries.isRegistered(card, visitorId)) {
			throw new ApiException(ErrorCode.NOT_REGISTERED);
		}
	}

	private PrepItemDto shownItem(PrepCard card, AppUpdate update, String visitorId, String itemId) {
		return queries.itemViews(card, update, visitorId).stream()
				.filter(i -> i.id().equals(itemId))
				.findFirst()
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
	}

	/** 이전 유효 기록을 superseded로 돌리고 새 기록을 넣는다. counts_snapshot은 항목의 basis_counts 복사본(PAST_ISSUE만). */
	private void record(PrepCardItem item, PrepItemDto shown, String visitorId, DecisionAction action,
			ObjectNode finalEditable, boolean edited, RejectReason reasonCode, String reasonText) {
		ApprovalRecord previous = queries.currentRecords(List.of(item.getId()), visitorId).get(item.getId());
		if (previous != null) {
			previous.setSuperseded(true);
			approvals.saveAndFlush(previous); // 부분 유일 색인: 새 행을 넣기 전에 먼저 반영한다.
		}
		ObjectNode body = json.createObjectNode();
		body.set("editable", finalEditable);
		body.set("locked", locked(shown));
		approvals.saveAndFlush(new ApprovalRecord(visitorId, ApprovalTargetType.PREP_ITEM, null, item.getId(), action,
				edited, body, basis(item), item.getBasisCounts(), null, reasonCode, reasonText,
				Instant.now(clock).truncatedTo(ChronoUnit.MICROS), false));
	}

	/** 그 시점에 화면에 보이던 고칠 수 없는 칸(변경 항목, 근거, 관측한 사실, 연결한 변경, 조항). */
	private JsonNode locked(PrepItemDto shown) {
		ObjectNode locked = json.createObjectNode();
		locked.set("changeItem", json.valueToTree(shown.changeItem()));
		locked.put("basisType", shown.basisType() == null ? null : shown.basisType().name());
		locked.put("basisReason", shown.basisReason());
		locked.set("observed", json.valueToTree(shown.observed()));
		locked.set("linkedChange", json.valueToTree(shown.linkedChange()));
		locked.set("clauses", json.valueToTree(shown.clauses()));
		return locked;
	}

	/** ERD approval_record.basis_snapshot: 이슈, 조항, 변경 항목의 ID. */
	private JsonNode basis(PrepCardItem item) {
		ObjectNode basis = json.createObjectNode();
		basis.put("issueId", item.getBasisIssueId());
		ArrayNode clauseIds = basis.putArray("clauseIds");
		if (item.getBasisClauseIds() != null) {
			item.getBasisClauseIds().forEach(clauseIds::add);
		}
		basis.put("changeItemId", item.getChangeItemId());
		return basis;
	}

	/** 고친 칸만 돌려준다. 모르는 키는 LOCKED_FIELD, 형식 오류·길이 초과는 INVALID_REQUEST, 반려 사유는 REJECT_REASON_REQUIRED. */
	private ObjectNode validate(PrepDecisionRequest request) {
		if (request == null || request.action() == null) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
		JsonNode editable = request.editable();
		if (editable != null && !editable.isNull() && !editable.isObject()) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
		ObjectNode edits = json.createObjectNode();
		if (editable != null && editable.isObject()) {
			for (Map.Entry<String, JsonNode> e : editable.properties()) {
				if (!PrepCardQueryService.EDITABLE_KEYS.contains(e.getKey())) {
					throw new ApiException(ErrorCode.LOCKED_FIELD);
				}
			}
			for (Map.Entry<String, JsonNode> e : editable.properties()) {
				if (!validValue(e.getKey(), e.getValue())) {
					throw new ApiException(ErrorCode.INVALID_REQUEST);
				}
				edits.set(e.getKey(), e.getValue());
			}
		}
		TextLimits.requireRejectReason(request.rejectReasonText());
		if (request.action() == DecisionAction.REJECT) {
			if (request.rejectReasonCode() == null) {
				throw new ApiException(ErrorCode.REJECT_REASON_REQUIRED);
			}
			if (request.rejectReasonCode() == RejectReason.OTHER && blankToNull(request.rejectReasonText()) == null) {
				throw new ApiException(ErrorCode.REJECT_REASON_REQUIRED);
			}
		}
		return edits;
	}

	/** expectedInquiries는 문자열 목록, 나머지는 문자열. 문자열 하나는 {@link TextLimits#EDIT_TEXT_MAX_CHARS}자까지. */
	private static boolean validValue(String key, JsonNode value) {
		if (key.equals("expectedInquiries")) {
			if (!value.isArray()) {
				return false;
			}
			for (JsonNode v : value) {
				if (!v.isString()) {
					return false;
				}
				TextLimits.requireEditText(v.asString());
			}
			return true;
		}
		if (!value.isString()) {
			return false;
		}
		TextLimits.requireEditText(value.asString());
		return true;
	}

	private static String blankToNull(String text) {
		return text == null || text.isBlank() ? null : text;
	}
}
