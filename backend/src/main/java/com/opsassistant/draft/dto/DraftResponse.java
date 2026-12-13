package com.opsassistant.draft.dto;

import com.opsassistant.common.type.DraftKind;
import com.opsassistant.common.type.DraftStatus;
import tools.jackson.databind.JsonNode;

/**
 * API 1.4 GET /drafts/{draftId}. editable의 키는 종류마다 다르고(ERD 3.3 narrative), locked는 {@link TicketLocked} 또는
 * {@link QuestionLocked}다.
 */
public record DraftResponse(String id, DraftKind kind, String issueId, DraftStatus status, JsonNode editable,
		Object locked, boolean narrativeStale, String countsVersion, ApprovalDto approval) {
}
