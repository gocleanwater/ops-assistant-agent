package com.opsassistant.prepcard.dto;

/** API 1.5 POST /updates/{updateId}/release-note/register 응답. 등록은 이 runId의 SSE 끝에서 기록된다. */
public record RegisterResponse(String prepCardId, String runId, boolean alreadyRegistered) {
}
