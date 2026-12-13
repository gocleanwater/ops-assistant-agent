package com.opsassistant.replay.dto;

/** POST /pending-posts/{postId}/play 응답 (API 1.6). */
public record PlayResponse(String runId, boolean alreadyApplied) {
}
