package com.opsassistant.common.validation;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;

/** 방문자가 보내 저장되는 글자 칸의 길이 상한(API 1.4·1.5). 넘으면 400 INVALID_REQUEST. 글자 수는 코드 포인트 기준이다. */
public final class TextLimits {

	/** 반려 사유(rejectReasonText) 최대 글자 수. */
	public static final int REJECT_REASON_MAX_CHARS = 500;
	/** 고친 칸(editable의 문자열 값 하나, 목록이면 항목 하나) 최대 글자 수. */
	public static final int EDIT_TEXT_MAX_CHARS = 4000;

	private TextLimits() {
	}

	public static void requireRejectReason(String text) {
		require(text, REJECT_REASON_MAX_CHARS);
	}

	public static void requireEditText(String text) {
		require(text, EDIT_TEXT_MAX_CHARS);
	}

	private static void require(String text, int maxChars) {
		// UTF-16 길이가 상한 이하면 코드 포인트 수도 상한 이하다.
		if (text != null && text.length() > maxChars && text.codePointCount(0, text.length()) > maxChars) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
	}
}
