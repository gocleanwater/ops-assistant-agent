package com.opsassistant.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.config.OpsProperties;
import com.opsassistant.config.OpsProperties.AdapterMode;
import com.opsassistant.support.EmbeddedPostgresConfig;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(EmbeddedPostgresConfig.class)
class OpsPropertiesTests {

	@Autowired
	OpsProperties ops;

	@Test
	void nfr15_allSpecSettingsBound() {
		assertThat(ops.adapters()).isEqualTo(AdapterMode.FORBIDDEN);
		assertThat(ops.model()).isEqualTo("claude-opus-5-5");
		assertThat(ops.demoDate()).isEqualTo(LocalDate.of(2026, 12, 4));
		assertThat(ops.windowDays()).isEqualTo(14);
		assertThat(ops.minDenominator()).isEqualTo(10);
		assertThat(ops.increaseMinCount()).isEqualTo(3);
		assertThat(ops.increaseMinRatePoint()).isEqualTo(10);
		assertThat(ops.collectCap()).isEqualTo(500);
		assertThat(ops.demoPeriodFrom()).isEqualTo(LocalDate.of(2025, 12, 4));
		assertThat(ops.demoPeriodTo()).isEqualTo(LocalDate.of(2026, 12, 3));
		assertThat(ops.processedFrom()).isEqualTo(LocalDate.of(2026, 11, 3));
		assertThat(ops.processedTo()).isEqualTo(LocalDate.of(2026, 11, 30));
		assertThat(ops.similarPostTopK()).isEqualTo(8);
		assertThat(ops.manualTopK()).isEqualTo(6);
		assertThat(ops.candidateIssueMax()).isEqualTo(30);
		assertThat(ops.prepCandidateMax()).isEqualTo(5);
		assertThat(ops.claudeTimeoutSec()).isEqualTo(60);
		assertThat(ops.ragTimeoutSec()).isEqualTo(10);
		assertThat(ops.retryCount()).isEqualTo(1);
		assertThat(ops.retryBackoffMs()).isEqualTo(2000);
		assertThat(ops.ragTextMaxChars()).isEqualTo(4000);
		assertThat(ops.replayStreamTimeoutMs()).isEqualTo(120000);
		assertThat(ops.maxOutputTokens()).isEqualTo(1024);
		assertThat((BigDecimal) ops.budgetLimitUsd()).isNull();
		assertThat(ops.priceInputPerMtokUsd()).isEqualByComparingTo("4");
		assertThat(ops.priceOutputPerMtokUsd()).isEqualByComparingTo("20");
		assertThat(ops.seedProcessLimit()).isNull();
		assertThat(ops.replayGapMaxMs()).isEqualTo(2000);
		assertThat(ops.reviewExcerptChars()).isEqualTo(200);
		assertThat(ops.postPageSize()).isEqualTo(20);
		assertThat(ops.pendingPreviewChars()).isEqualTo(40);
		assertThat(ops.visitorRetentionDays()).isEqualTo(30);
		assertThat(ops.banner()).isEqualTo(
				"앱 리뷰만 실제 데이터이고, 문의·업데이트 내용·업무 매뉴얼은 데모용 가상 데이터입니다. 실제 ENSAPIA의 기록이나 규정이 아닙니다.");
		assertThat(ops.corsAllowedOrigins()).isEqualTo(List.of("http://localhost:5173"));
		assertThat(ops.ragBaseUrl()).isEqualTo("http://localhost:8000");
		assertThat(ops.seedDir()).isEqualTo("../data/seed");
		assertThat(ops.privateDir()).isEqualTo("../data/private");
		assertThat(ops.seedPlanFile()).isEqualTo("../docs/planning/seed-plan.csv");
		assertThat(ops.measurePostIds()).isEmpty();
	}
}
