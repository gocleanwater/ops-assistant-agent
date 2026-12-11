package com.opsassistant.issue.dto;

import com.opsassistant.common.dto.ClauseRefDto;
import com.opsassistant.common.type.InfoKey;

/** 이슈 상세의 missingInfo 한 줄: 필요한 제보 required(n)건 중 missing(m)건 미확인. */
public record MissingInfoDto(InfoKey infoKey, String label, int required, int missing, ClauseRefDto clause) {
}
