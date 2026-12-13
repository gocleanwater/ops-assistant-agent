package com.opsassistant.seed.prompt;

import java.util.regex.Pattern;

/** 본문 안의 같은 이름 태그를 지우고 한 쌍으로 감싼다(NFR-07). */
public final class TagSanitizer {

	/** ASCII 공백, 유니코드 공백 문자(U+3000 전각 공백, NBSP 등 \\p{Z}), 폭 없는 공백·BOM. */
	private static final String SPACE = "[\\s\\p{Z}\\u200B\\u2060\\uFEFF]";

	private TagSanitizer() {
	}

	/** 같은 이름의 여는·닫는·빈 태그를 대소문자·속성·공백(유니코드 공백 포함) 변형까지 지운다. 지운 뒤 다시 생긴 태그도 지운다. */
	public static String strip(String text, String tagName) {
		if (text == null) {
			return "";
		}
		Pattern tag = Pattern.compile("<" + SPACE + "*/?" + SPACE + "*" + Pattern.quote(tagName) + "(?:" + SPACE
				+ "[^<>]*)?" + SPACE + "*/?" + SPACE + "*>", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
		String current = text;
		while (true) {
			String next = tag.matcher(current).replaceAll("");
			if (next.equals(current)) {
				return current;
			}
			current = next;
		}
	}

	public static String wrap(String tagName, String text) {
		return "<" + tagName + ">" + strip(text, tagName) + "</" + tagName + ">";
	}
}
