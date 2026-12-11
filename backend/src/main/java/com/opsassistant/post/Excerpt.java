package com.opsassistant.post;

/** 본문 앞 N자(코드포인트 기준). 서로게이트 쌍을 가르지 않는다. */
public record Excerpt(String text, boolean truncated) {

	public static Excerpt of(String body, int limit) {
		if (body.codePointCount(0, body.length()) <= limit) {
			return new Excerpt(body, false);
		}
		return new Excerpt(body.substring(0, body.offsetByCodePoints(0, limit)), true);
	}
}
