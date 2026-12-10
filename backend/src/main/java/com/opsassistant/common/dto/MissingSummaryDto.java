package com.opsassistant.common.dto;

import com.opsassistant.common.type.InfoKey;
import com.opsassistant.counting.MissingInfo;

/** 빠진 정보 한 줄(조항 없이): 확인 질문 초안의 missingSummary, 승인 기록의 빠진 정보 n·m. */
public record MissingSummaryDto(InfoKey infoKey, String label, int required, int missing) {

	public static MissingSummaryDto from(MissingInfo m) {
		return new MissingSummaryDto(m.infoKey(), m.label(), m.required(), m.missing());
	}
}
