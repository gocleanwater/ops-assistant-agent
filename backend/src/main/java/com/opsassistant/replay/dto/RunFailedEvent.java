package com.opsassistant.replay.dto;

/** SSE run.failed의 data (API 1.6). 서버가 재생을 끝까지 보내지 못했을 때만 보낸다. */
public record RunFailedEvent(String runId, String message) {
}
