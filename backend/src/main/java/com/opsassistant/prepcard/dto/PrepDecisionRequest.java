package com.opsassistant.prepcard.dto;

import com.opsassistant.common.type.DecisionAction;
import com.opsassistant.common.type.RejectReason;
import tools.jackson.databind.JsonNode;

/** API 1.5 POST /prep-card-items/{itemId}/decision 요청. editable에는 고친 칸만 담는다. countsVersion은 쓰지 않는다. */
public record PrepDecisionRequest(DecisionAction action, JsonNode editable, RejectReason rejectReasonCode,
		String rejectReasonText) {
}
