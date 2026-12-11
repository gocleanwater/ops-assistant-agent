package com.opsassistant.draft.dto;

import com.opsassistant.common.dto.ChannelCountsDto;
import com.opsassistant.common.dto.CountDto;
import com.opsassistant.common.type.DecisionAction;
import com.opsassistant.common.type.RejectReason;
import java.time.Instant;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** API 1.4 초안의 approval. body는 approval_record.body_snapshot({ editable, locked }) 그대로다. */
public record ApprovalDto(DecisionAction action, boolean edited, Instant decidedAt, String recordLabel, JsonNode body,
		List<CountDto> countsAtDecision, ChannelCountsDto channelCountsAtDecision, Integer postCountAtDecision,
		int postCountNow, RejectReason rejectReasonCode, String rejectReasonText) {
}
