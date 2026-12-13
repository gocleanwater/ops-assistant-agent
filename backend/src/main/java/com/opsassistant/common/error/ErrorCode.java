package com.opsassistant.common.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
	VISITOR_ID_REQUIRED(HttpStatus.BAD_REQUEST, "방문자 정보를 확인할 수 없습니다. 페이지를 새로 고쳐 주세요."),
	INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청 형식이 올바르지 않습니다."),
	LOCKED_FIELD(HttpStatus.BAD_REQUEST, "고칠 수 없는 칸입니다."),
	REJECT_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "반려 사유를 입력해 주세요."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "찾을 수 없습니다."),
	COUNTS_CHANGED(HttpStatus.CONFLICT, "건수가 바뀌었습니다. 다시 확인해 주세요."),
	ALREADY_DECIDED(HttpStatus.CONFLICT, "이미 결정한 항목입니다."),
	NOT_REGISTERED(HttpStatus.CONFLICT, "릴리스 노트 등록을 먼저 기록해 주세요."),
	NOT_RESOLVED(HttpStatus.CONFLICT, "해결이 확인되지 않았습니다."),
	INVALID_MOVE(HttpStatus.CONFLICT, "이 글은 그 이슈로 옮길 수 없습니다."),
	INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "불러오지 못했습니다. 다시 시도해 주세요.");

	private final HttpStatus status;
	private final String defaultMessage;

	ErrorCode(HttpStatus status, String defaultMessage) {
		this.status = status;
		this.defaultMessage = defaultMessage;
	}

	public HttpStatus status() {
		return status;
	}

	public String defaultMessage() {
		return defaultMessage;
	}
}
