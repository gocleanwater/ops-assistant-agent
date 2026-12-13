package com.opsassistant.seed.prompt;

import tools.jackson.databind.JsonNode;

/** Claude 구조화 출력에서 값을 꺼내는 도우미. 목록 밖·누락·형식 틀림은 null. */
public final class LlmJson {

	private LlmJson() {
	}

	/** 문자열 값의 앞뒤 공백을 지워 돌려준다. 없거나 문자열이 아니면 null. */
	public static String text(JsonNode node, String key) {
		if (node == null || !node.isObject()) {
			return null;
		}
		JsonNode value = node.get(key);
		if (value == null || !value.isString()) {
			return null;
		}
		return value.asString().strip();
	}

	public static <E extends Enum<E>> E enumOrNull(JsonNode node, String key, Class<E> type) {
		String value = text(node, key);
		if (value == null) {
			return null;
		}
		for (E constant : type.getEnumConstants()) {
			if (constant.name().equals(value)) {
				return constant;
			}
		}
		return null;
	}
}
