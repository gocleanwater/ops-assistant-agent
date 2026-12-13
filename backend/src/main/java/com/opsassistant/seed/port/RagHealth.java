package com.opsassistant.seed.port;

import java.time.Instant;

public record RagHealth(String status, int postCount, int clauseCount, String embeddingModel, Instant indexBuiltAt) {
}
