package com.opsassistant.counting;

import com.opsassistant.visitor.LiveResult.Judgment;

/** 방문자가 재생을 반영한 재생 대기 글(visitor_replay). */
public record ReplayFact(String postId, Judgment liveJudgment) {
	public ReplayFact(String postId) {
		this(postId, null);
	}
}
