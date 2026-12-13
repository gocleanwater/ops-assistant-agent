package com.opsassistant.prepcard.dto;

/** API 1.5 GET /updates/{updateId}/prep-card: 등록이 기록되기 전에는 이 키 하나만 내려간다. */
public record NotRegisteredResponse(boolean registered) {

	public static final NotRegisteredResponse INSTANCE = new NotRegisteredResponse(false);
}
