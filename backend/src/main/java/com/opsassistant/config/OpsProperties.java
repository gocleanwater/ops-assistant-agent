package com.opsassistant.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** application.yml의 ops 블록. 기본값은 코드에 두지 않는다(NFR-15). */
@Validated
@ConfigurationProperties(prefix = "ops")
public record OpsProperties(
		@NotNull AdapterMode adapters,
		@NotBlank String model,
		@NotNull LocalDate demoDate,
		@Positive int windowDays,
		@Positive int minDenominator,
		@Positive int increaseMinCount,
		@Positive int increaseMinRatePoint,
		@Positive int collectCap,
		@NotNull LocalDate demoPeriodFrom,
		@NotNull LocalDate demoPeriodTo,
		@NotNull LocalDate processedFrom,
		@NotNull LocalDate processedTo,
		@Positive int similarPostTopK,
		@Positive int manualTopK,
		@Positive int candidateIssueMax,
		@Positive int prepCandidateMax,
		@Positive int claudeTimeoutSec,
		@Positive int ragTimeoutSec,
		@PositiveOrZero int retryCount,
		Integer maxOutputTokens,
		BigDecimal budgetLimitUsd,
		BigDecimal priceInputPerMtokUsd,
		BigDecimal priceOutputPerMtokUsd,
		Integer seedProcessLimit,
		@Positive int replayGapMaxMs,
		@Positive int reviewExcerptChars,
		@Positive int postPageSize,
		@Positive int pendingPreviewChars,
		@Positive int visitorRetentionDays,
		@NotBlank String banner,
		@NotNull List<String> corsAllowedOrigins,
		@NotBlank String ragBaseUrl,
		@NotBlank String seedDir,
		@NotBlank String privateDir,
		@NotBlank String seedPlanFile,
		@NotNull List<String> measurePostIds,
		@NotNull LlmProvider llmProvider,
		@NotBlank String claudeCliCommand,
		/** 재시도 전에 기다리는 시간(ms). 시도마다 두 배, 최대 30초. 0이면 기다리지 않는다. */
		@PositiveOrZero long retryBackoffMs,
		/** RAG 검색 요청의 text·query 최대 글자 수(rag/app/config.py TEXT_MAX_CHARS와 같은 값). */
		@Positive int ragTextMaxChars,
		/** 재생 스트림(SSE)을 열어 두는 최대 시간(ms). */
		@Positive long replayStreamTimeoutMs) {

	public enum AdapterMode {
		FORBIDDEN, FAKE, REAL
	}

	/** adapters=REAL일 때 Claude를 부르는 방법. API는 Anthropic API(키 필요), CLI는 설치된 Claude CLI(로그인 필요). */
	public enum LlmProvider {
		API, CLI
	}
}
