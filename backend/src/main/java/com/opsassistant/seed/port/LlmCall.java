package com.opsassistant.seed.port;

public record LlmCall(CallType type, String system, String user, String outputSchemaJson, int maxOutputTokens) {
}
