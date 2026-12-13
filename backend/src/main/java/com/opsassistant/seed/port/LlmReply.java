package com.opsassistant.seed.port;

import tools.jackson.databind.JsonNode;

public record LlmReply(JsonNode json, int inputTokens, int outputTokens, String model) {
}
