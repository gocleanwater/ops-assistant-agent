package com.opsassistant.counting;

import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.PostResult;

/** 방문자에게 보이는 글 상태. moved = 그 방문자가 옮긴 글. */
public record PostState(String postId, PostResult result, String issueId, HoldReason holdReason, boolean moved) {
}
