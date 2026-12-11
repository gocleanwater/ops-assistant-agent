package com.opsassistant.prepcard.dto;

import com.opsassistant.common.dto.ClauseRefDto;
import com.opsassistant.common.type.BasisType;
import com.opsassistant.common.type.PrepItemStatus;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** API 1.5 준비 카드 items[] 한 개. observed·linkedChange는 PAST_ISSUE가 아니면 null. */
public record PrepItemDto(String id, int seq, PrepItemStatus status, ChangeItemDetailDto changeItem,
		BasisType basisType, String basisReason, ObservedDto observed, LinkedChangeDto linkedChange,
		List<ClauseRefDto> clauses, JsonNode editable, PrepApprovalDto approval) {
}
