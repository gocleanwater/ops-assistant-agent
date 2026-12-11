package com.opsassistant.common.page;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;

public record PageParams(int page, int size) {

	public static PageParams of(String page, String size, int maxSize) {
		int p = page == null ? 0 : parse(page);
		int s = size == null ? maxSize : parse(size);
		if (p < 0 || s < 1) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
		return new PageParams(p, Math.min(s, maxSize));
	}

	private static int parse(String value) {
		try {
			return Integer.parseInt(value.trim());
		} catch (NumberFormatException e) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
	}
}
