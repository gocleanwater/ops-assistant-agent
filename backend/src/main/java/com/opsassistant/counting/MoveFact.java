package com.opsassistant.counting;

import com.opsassistant.common.type.MoveState;
import java.time.Instant;

/** 방문자의 옮긴 기록 한 줄(visitor_post_move). fromIssueId null = 보류함에서 옴. */
public record MoveFact(long id, String postId, String fromIssueId, String toIssueId, MoveState toState,
		Instant movedAt) {
}
