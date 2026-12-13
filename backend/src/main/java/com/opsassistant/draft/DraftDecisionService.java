package com.opsassistant.draft;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.ApprovalTargetType;
import com.opsassistant.common.type.DecisionAction;
import com.opsassistant.common.type.DraftStatus;
import com.opsassistant.common.type.RejectReason;
import com.opsassistant.common.type.Severity;
import com.opsassistant.common.validation.TextLimits;
import com.opsassistant.counting.CountsVersion;
import com.opsassistant.draft.dto.DecisionRequest;
import com.opsassistant.draft.dto.DecisionResponse;
import com.opsassistant.draft.dto.DraftCountsSnapshot;
import com.opsassistant.draft.dto.DraftResponse;
import com.opsassistant.draft.dto.QuestionLocked;
import com.opsassistant.draft.dto.TicketLocked;
import com.opsassistant.issue.IssueContext;
import com.opsassistant.issue.IssueContextLoader;
import com.opsassistant.issue.IssueStatusResolver;
import com.opsassistant.visitor.VisitorService;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 초안 결정 (API 1.4 POST /drafts/{draftId}/decision, 기능명세서 4.3·4.4). 한 트랜잭션 안에서 ① 방문자 잠금 ② 가시성
 * ③ 요청 검증 ④ 이미 승인됐는지 ⑤ 잠금 안에서 다시 센 countsVersion 비교 ⑥ 이전 기록 superseded + 새 기록 ⑦ 응답.
 * 409·400이면 아무것도 저장하지 않는다(방문자 행의 생성·last_seen_at은 예외로 함께 되돌아간다).
 */
@Service
public class DraftDecisionService {

	private final VisitorService visitors;
	private final DraftQueryService queries;
	private final IssueContextLoader contexts;
	private final ApprovalRecordRepository approvals;
	private final IssueStatusResolver statuses;
	private final JsonMapper json;
	private final Clock clock;

	public DraftDecisionService(VisitorService visitors, DraftQueryService queries, IssueContextLoader contexts,
			ApprovalRecordRepository approvals, IssueStatusResolver statuses, JsonMapper json, Clock clock) {
		this.visitors = visitors;
		this.queries = queries;
		this.contexts = contexts;
		this.approvals = approvals;
		this.statuses = statuses;
		this.json = json;
		this.clock = clock;
	}

	@Transactional
	public DecisionResponse decide(String draftId, String visitorId, DecisionRequest request) {
		// ① 같은 방문자의 쓰기 요청은 여기서 줄을 선다.
		visitors.lock(visitorId);

		// ② 초안과 그 이슈가 이 방문자에게 보이는지(아니면 404). 집계도 잠금 뒤에 센다.
		Draft draft = queries.requireDraft(draftId);
		IssueContext ctx = contexts.current(draft.getIssueId(), visitorId);

		// ③ 요청 검증.
		ObjectNode edits = validate(draft, request);

		// ④ 이미 승인된 초안.
		ApprovalRecord previous = queries.currentRecord(draftId, visitorId).orElse(null);
		if (DraftQueryService.statusOf(previous) == DraftStatus.APPROVED) {
			throw new ApiException(ErrorCode.ALREADY_DECIDED);
		}

		// ⑤ 잠금 안에서 다시 센 현재 값과 비교.
		if (!CountsVersion.of(ctx.aggregate()).equals(request.countsVersion())) {
			throw new ApiException(ErrorCode.COUNTS_CHANGED);
		}

		// ⑥ 지금 화면에 보이는 초안(이전 기록의 서술 칸 포함) 위에 고친 칸을 얹어 기록한다.
		DraftResponse shown = queries.assemble(draft, ctx, previous);
		ObjectNode finalEditable = ((ObjectNode) shown.editable()).deepCopy();
		edits.properties().forEach(e -> finalEditable.set(e.getKey(), e.getValue()));
		boolean edited = !finalEditable.equals(queries.originalEditable(draft));

		ObjectNode body = json.createObjectNode();
		body.set("editable", finalEditable);
		body.set("locked", json.valueToTree(shown.locked()));

		if (previous != null) {
			previous.setSuperseded(true);
			approvals.saveAndFlush(previous); // 부분 유일 색인: 새 행을 넣기 전에 먼저 반영한다.
		}
		boolean reject = request.action() == DecisionAction.REJECT;
		ApprovalRecord record = approvals.saveAndFlush(new ApprovalRecord(visitorId, ApprovalTargetType.DRAFT,
				draftId, null, request.action(), edited, body, basis(ctx, shown),
				json.valueToTree(DraftCountsSnapshot.of(ctx.aggregate())), request.countsVersion(),
				reject ? request.rejectReasonCode() : null, reject ? blankToNull(request.rejectReasonText()) : null,
				Instant.now(clock).truncatedTo(ChronoUnit.MICROS), false));

		// ⑦ 결정을 반영한 초안과 다시 계산한 이슈 상태.
		return new DecisionResponse(queries.assemble(draft, ctx, record),
				statuses.resolve(draft.getIssueId(), visitorId));
	}

	/** 고친 칸만 돌려준다. 고칠 수 없는 칸·모르는 키는 LOCKED_FIELD, 형식 오류·길이 초과는 INVALID_REQUEST, 반려 사유는 REJECT_REASON_REQUIRED. */
	private ObjectNode validate(Draft draft, DecisionRequest request) {
		if (request == null || request.action() == null || request.countsVersion() == null
				|| request.countsVersion().isBlank()) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
		JsonNode editable = request.editable();
		if (editable != null && !editable.isNull() && !editable.isObject()) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
		ObjectNode edits = json.createObjectNode();
		if (editable != null && editable.isObject()) {
			List<String> allowed = DraftQueryService.editableKeys(draft.getKind());
			for (Map.Entry<String, JsonNode> e : editable.properties()) {
				if (!allowed.contains(e.getKey())) {
					throw new ApiException(ErrorCode.LOCKED_FIELD);
				}
			}
			for (Map.Entry<String, JsonNode> e : editable.properties()) {
				if (!e.getValue().isString()) {
					throw new ApiException(ErrorCode.INVALID_REQUEST);
				}
				if (e.getKey().equals("severity") && !isSeverity(e.getValue().asString())) {
					throw new ApiException(ErrorCode.INVALID_REQUEST);
				}
				TextLimits.requireEditText(e.getValue().asString());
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

	/** ERD approval_record.basis_snapshot: 이슈, 조항, 변경 항목, 대표 글의 ID. */
	private JsonNode basis(IssueContext ctx, DraftResponse shown) {
		ObjectNode basis = json.createObjectNode();
		basis.put("issueId", ctx.issueId());
		ArrayNode clauseIds = basis.putArray("clauseIds");
		ArrayNode postIds = json.createArrayNode();
		String changeItemId = null;
		if (shown.locked() instanceof TicketLocked t) {
			t.clauses().forEach(c -> clauseIds.add(c.id()));
			t.representativePosts().forEach(p -> postIds.add(p.id()));
			changeItemId = t.relatedChangeItem() == null ? null : t.relatedChangeItem().id();
		} else if (shown.locked() instanceof QuestionLocked q) {
			q.clauses().forEach(c -> clauseIds.add(c.id()));
		}
		basis.put("changeItemId", changeItemId);
		basis.set("representativePostIds", postIds);
		return basis;
	}

	private static boolean isSeverity(String value) {
		return Arrays.stream(Severity.values()).anyMatch(s -> s.name().equals(value));
	}

	private static String blankToNull(String text) {
		return text == null || text.isBlank() ? null : text;
	}
}
