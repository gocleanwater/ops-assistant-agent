package com.opsassistant.draft.dto;

import com.opsassistant.common.type.DecisionAction;
import com.opsassistant.common.type.RejectReason;
import tools.jackson.databind.JsonNode;

/** API 1.4 POST /drafts/{draftId}/decision 요청. editable에는 고친 칸만 담는다. */
public record DecisionRequest(DecisionAction action, JsonNode editable, String countsVersion,
		RejectReason rejectReasonCode, String rejectReasonText) {
}
