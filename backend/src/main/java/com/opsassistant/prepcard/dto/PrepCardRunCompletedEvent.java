package com.opsassistant.prepcard.dto;

/** 준비 카드 재생의 SSE run.completed data (API 1.6). applied=false면 이미 등록이 기록된 방문자다. */
public record PrepCardRunCompletedEvent(String runId, boolean applied, String prepCardId) {
}
