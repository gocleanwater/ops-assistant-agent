package com.opsassistant.prepcard.dto;

import com.opsassistant.common.type.DecisionAction;
import com.opsassistant.common.type.RejectReason;
import java.time.Instant;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** API 1.5 항목의 approval. body는 approval_record.body_snapshot({ editable, locked }) 그대로다. */
public record PrepApprovalDto(DecisionAction action, boolean edited, Instant decidedAt, List<String> recordLabels,
		JsonNode body, RejectReason rejectReasonCode, String rejectReasonText) {
}
