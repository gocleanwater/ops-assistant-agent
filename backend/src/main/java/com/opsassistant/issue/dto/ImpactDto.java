package com.opsassistant.issue.dto;

import com.opsassistant.common.dto.BaseUpdateDto;
import com.opsassistant.common.dto.ChangeItemRefDto;
import com.opsassistant.common.dto.CountDto;
import java.util.List;

/** API 0.3의 Impact. */
public record ImpactDto(BaseUpdateDto baseUpdate, List<CountDto> counts, List<OverlapDto> overlaps,
		ChangeItemRefDto relatedChangeItem, String reason, Boolean evidenceInsufficient, boolean stale) {
}
