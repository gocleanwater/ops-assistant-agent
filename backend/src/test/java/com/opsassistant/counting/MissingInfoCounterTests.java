package com.opsassistant.counting;

import static com.opsassistant.counting.CountingFixtures.d;
import static com.opsassistant.counting.CountingFixtures.inquiry;
import static com.opsassistant.counting.CountingFixtures.review;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import com.opsassistant.common.type.Market;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MissingInfoCounterTests {

	private static RequiredInfoRule rule(InfoKey key, Channel... channels) {
		return new RequiredInfoRule(key, "bug-report#" + key.name(), key.name() + " 제목", Set.of(channels));
	}

	private static InfoCheckFact check(String postId, InfoKey key, InfoStatus status) {
		return new InfoCheckFact(postId, key, status);
	}

	@Test
	void fr28_requiredAndMissingMatchAnswerSheet() {
		PostFact r1 = review("R1", Market.JP, d(11, 20), "3.1.0");
		PostFact r2 = review("R2", Market.KR, d(11, 20), null);
		PostFact q1 = inquiry("Q1", d(11, 20), null);
		PostFact q2 = inquiry("Q2", d(11, 21), null);
		List<RequiredInfoRule> rules = List.of(
				rule(InfoKey.REPRO_STEPS, Channel.INQUIRY),
				rule(InfoKey.APP_VERSION, Channel.REVIEW),
				rule(InfoKey.DEVICE, Channel.REVIEW, Channel.INQUIRY));
		List<InfoCheckFact> checks = List.of(
				check("R1", InfoKey.DEVICE, InfoStatus.CONFIRMED),
				check("R2", InfoKey.DEVICE, InfoStatus.MISSING),
				check("Q2", InfoKey.DEVICE, InfoStatus.CONFIRMED),
				// Q1의 DEVICE는 행 없음 → 미확인
				check("R2", InfoKey.APP_VERSION, InfoStatus.CONFIRMED),
				check("Q1", InfoKey.REPRO_STEPS, InfoStatus.CONFIRMED),
				check("Q2", InfoKey.REPRO_STEPS, InfoStatus.MISSING),
				// 대상 아님(문의는 APP_VERSION 대상이 아님): 행이 있어도 세지 않는다.
				check("Q1", InfoKey.APP_VERSION, InfoStatus.MISSING));

		List<MissingInfo> result = MissingInfoCounter.count(List.of(r1, r2, q1, q2), rules, checks);

		assertThat(result).containsExactly(
				new MissingInfo(InfoKey.DEVICE, "DEVICE 제목", "bug-report#DEVICE", 4, 2, List.of("Q1", "R2")),
				new MissingInfo(InfoKey.APP_VERSION, "APP_VERSION 제목", "bug-report#APP_VERSION", 2, 0, List.of()),
				new MissingInfo(InfoKey.REPRO_STEPS, "REPRO_STEPS 제목", "bug-report#REPRO_STEPS", 2, 1,
						List.of("Q2")));
	}

	@Test
	void missingInfo_reviewWithVersionIsConfirmedWithoutRow() {
		PostFact noRow = review("R1", Market.JP, d(11, 20), "3.1.0");
		PostFact missingRow = review("R2", Market.JP, d(11, 20), "3.1.0");
		List<MissingInfo> result = MissingInfoCounter.count(List.of(noRow, missingRow),
				List.of(rule(InfoKey.APP_VERSION, Channel.REVIEW, Channel.INQUIRY)),
				List.of(check("R2", InfoKey.APP_VERSION, InfoStatus.MISSING)));
		assertThat(result.getFirst().required()).isEqualTo(2);
		assertThat(result.getFirst().missing()).isZero();
	}

	@Test
	void missingInfo_reviewWithoutVersionNeedsConfirmedRow() {
		PostFact noRow = review("R1", Market.JP, d(11, 20), null);
		PostFact blank = review("R2", Market.JP, d(11, 20), " ");
		PostFact confirmed = review("R3", Market.JP, d(11, 20), null);
		PostFact missing = review("R4", Market.JP, d(11, 20), null);
		List<MissingInfo> result = MissingInfoCounter.count(List.of(noRow, blank, confirmed, missing),
				List.of(rule(InfoKey.APP_VERSION, Channel.REVIEW)),
				List.of(check("R3", InfoKey.APP_VERSION, InfoStatus.CONFIRMED),
						check("R4", InfoKey.APP_VERSION, InfoStatus.MISSING)));
		assertThat(result.getFirst().required()).isEqualTo(4);
		assertThat(result.getFirst().missing()).isEqualTo(3);
		assertThat(result.getFirst().missingPostIds()).containsExactly("R1", "R2", "R4");
	}

	@Test
	void missingInfo_targetPostWithoutRowIsMissing() {
		PostFact q = inquiry("Q1", d(11, 20), null);
		PostFact notTarget = review("R1", Market.JP, d(11, 20), "3.1.0");
		List<MissingInfo> result = MissingInfoCounter.count(List.of(q, notTarget),
				List.of(rule(InfoKey.DEVICE, Channel.INQUIRY)), List.of());
		assertThat(result).containsExactly(
				new MissingInfo(InfoKey.DEVICE, "DEVICE 제목", "bug-report#DEVICE", 1, 1, List.of("Q1")));
	}

	@Test
	void missingInfo_oneLinePerRuleEvenWithNoPosts() {
		List<MissingInfo> result = MissingInfoCounter.count(List.of(),
				List.of(rule(InfoKey.OS_VERSION, Channel.REVIEW), rule(InfoKey.DEVICE, Channel.REVIEW)), List.of());
		assertThat(result).extracting(MissingInfo::infoKey).containsExactly(InfoKey.DEVICE, InfoKey.OS_VERSION);
		assertThat(result).allMatch(m -> m.required() == 0 && m.missing() == 0);
	}
}
