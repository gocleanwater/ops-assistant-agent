package com.opsassistant.counting;

import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;

/** 글 한 건의 고정 판정(post_judgment). 재생 대기 글은 재생했을 때의 결과. */
public record JudgmentFact(String postId, PostResult result, HoldReason holdReason, String issueId,
		TypeLabel typeLabel, Urgency urgency) {
}
