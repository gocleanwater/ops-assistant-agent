package com.opsassistant.prepcard.dto;

import com.opsassistant.common.type.PrepCardStatus;
import java.time.Instant;
import java.util.List;

/** API 1.5 GET /updates/{updateId}/prep-card 등록 뒤 응답. approve-all 응답도 같다. */
public record PrepCardResponse(boolean registered, String id, String updateId, String updateLabel,
		PrepCardStatus status, Instant basisAt, boolean synthetic, List<PrepItemDto> items) {
}
