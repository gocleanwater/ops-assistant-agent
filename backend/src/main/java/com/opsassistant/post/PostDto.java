package com.opsassistant.post;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;
import java.time.LocalDate;

/**
 * API 0.3의 Post. 본문은 앞 N자 발췌(excerpt)만 담고 전체 본문과 source_ref는 담지 않는다(NFR-04).
 * result, holdReason, issueId, moved는 그 방문자(또는 기준 스냅샷) 기준이다. excerptKo는 2순위라 항상 null.
 */
public record PostDto(String id, Channel channel, Market market, String lang, LocalDate postedOn, Integer rating,
		String appVersion, String excerpt, boolean excerptTruncated, String excerptKo, boolean synthetic,
		PostResult result, HoldReason holdReason, TypeLabel typeLabel, String symptomKo, String stage, String reason,
		Urgency urgency, String urgencyReason, String issueId, boolean moved) {
}
