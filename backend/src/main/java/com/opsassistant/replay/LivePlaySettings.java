package com.opsassistant.replay;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ops.live-play")
public record LivePlaySettings(boolean enabled, @PositiveOrZero int visitorDailyLimit,
        @PositiveOrZero int globalDailyLimit, @Positive long timeoutMs, @Positive int concurrency) {
}
