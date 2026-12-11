package com.opsassistant.seed.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.Verdict;
import com.opsassistant.counting.CountLine;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.seed.verify.SeedVerifier;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 로컬 DB에 시드 처리 결과가 있을 때만 도는 검사(EV-04, FR-24). 평소 {@code ./gradlew test}에서는 건너뛴다.
 * 켜는 법: 환경 변수 {@code OPS_SEED_RESULT_DB_URL}에 시드 결과가 든 DB의 JDBC URL을 준다(계정은 DB_USERNAME·DB_PASSWORD).
 * DB를 읽기만 한다: Flyway를 끄고 포트는 forbidden이다.
 */
@EnabledIfEnvironmentVariable(named = SeedResultTests.DB_ENV, matches = ".+")
@SpringBootTest(properties = {"spring.datasource.url=${" + SeedResultTests.DB_ENV + "}", "spring.flyway.enabled=false",
		"ops.adapters=forbidden"})
class SeedResultTests {

	static final String DB_ENV = "OPS_SEED_RESULT_DB_URL";

	@Autowired SeedVerifier verifier;

	@Test
	void ev04_seedPlanSummaryEqualsComputedCounts() {
		List<String> failures = verifier.verifyEv04();
		assertThat(failures).isEmpty();
	}

	@Test
	void fr24_case310JpIsIncreaseKrIsLowSample() {
		IssueAggregate demo = verifier.demoIssueAggregate().orElseThrow();
		Map<Market, CountLine> byMarket = demo.counts().stream()
				.collect(Collectors.toMap(CountLine::market, Function.identity()));
		assertThat(demo.baseUpdate().label()).isEqualTo("3.1.0");
		assertThat(byMarket.get(Market.JP).verdict()).isEqualTo(Verdict.INCREASE);
		assertThat(byMarket.get(Market.KR).verdict()).isEqualTo(Verdict.LOW_SAMPLE);
	}
}
