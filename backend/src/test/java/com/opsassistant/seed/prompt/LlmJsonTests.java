package com.opsassistant.seed.prompt;

import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.TypeLabel;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class LlmJsonTests {

	final JsonMapper mapper = JsonMapper.builder().build();

	JsonNode json(String s) {
		return mapper.readTree(s);
	}

	@Test
	void llmJsonReturnsNullForMissingOrWrongType() {
		JsonNode node = json("{\"a\":\"  값  \",\"n\":3,\"o\":{},\"z\":null,\"b\":true}");

		assertThat(LlmJson.text(node, "a")).isEqualTo("값");
		assertThat(LlmJson.text(node, "missing")).isNull();
		assertThat(LlmJson.text(node, "n")).isNull();
		assertThat(LlmJson.text(node, "o")).isNull();
		assertThat(LlmJson.text(node, "z")).isNull();
		assertThat(LlmJson.text(node, "b")).isNull();
		assertThat(LlmJson.text(null, "a")).isNull();
		assertThat(LlmJson.text(json("[1]"), "a")).isNull();
	}

	@Test
	void llmJsonEnumOutOfListIsNull() {
		JsonNode node = json("{\"t\":\"BUG\",\"p\":\" ACCOUNT \",\"x\":\"bug\",\"y\":\"CRASH\",\"e\":\"\",\"n\":1}");

		assertThat(LlmJson.enumOrNull(node, "t", TypeLabel.class)).isEqualTo(TypeLabel.BUG);
		assertThat(LlmJson.enumOrNull(node, "p", TypeLabel.class)).isEqualTo(TypeLabel.ACCOUNT);
		assertThat(LlmJson.enumOrNull(node, "x", TypeLabel.class)).isNull();
		assertThat(LlmJson.enumOrNull(node, "y", TypeLabel.class)).isNull();
		assertThat(LlmJson.enumOrNull(node, "e", TypeLabel.class)).isNull();
		assertThat(LlmJson.enumOrNull(node, "n", TypeLabel.class)).isNull();
		assertThat(LlmJson.enumOrNull(node, "missing", TypeLabel.class)).isNull();
	}
}
