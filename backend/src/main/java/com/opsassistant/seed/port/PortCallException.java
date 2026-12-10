package com.opsassistant.seed.port;

/** 시간 초과, HTTP 오류, 재시도 실패. */
public class PortCallException extends RuntimeException {

	public PortCallException(String message, Throwable cause) {
		super(message, cause);
	}
}
