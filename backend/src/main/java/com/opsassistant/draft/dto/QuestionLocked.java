package com.opsassistant.draft.dto;

import com.opsassistant.common.dto.ClauseRefDto;
import com.opsassistant.common.dto.MissingSummaryDto;
import java.util.List;

/** QUESTION 초안의 locked: 현재 n·m 요약과 빠진 정보 키의 REQUIRED_INFO 조항. */
public record QuestionLocked(List<MissingSummaryDto> missingSummary, List<ClauseRefDto> clauses) {
}
