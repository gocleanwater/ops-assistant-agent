package com.opsassistant.counting;

import com.opsassistant.common.type.InfoKey;
import java.util.List;

/** 필수 정보 한 줄: 필요한 제보 required(n)건 중 missing(m)건 미확인. missingPostIds는 글 ID 오름차순. */
public record MissingInfo(InfoKey infoKey, String label, String clauseId, int required, int missing,
		List<String> missingPostIds) {
}
