package com.opsassistant.common.error;

public record ErrorResponse(String code, String message) {

	public static ErrorResponse of(ErrorCode code, String message) {
		return new ErrorResponse(code.name(), message);
	}
}
