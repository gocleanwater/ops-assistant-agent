package com.opsassistant.counting;

import static com.opsassistant.counting.CountingFixtures.COLLECTION_END;
import static com.opsassistant.counting.CountingFixtures.JP_RANGE;
import static com.opsassistant.counting.CountingFixtures.KR_RANGE;
import static com.opsassistant.counting.CountingFixtures.RULES;
import static com.opsassistant.counting.CountingFixtures.d;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.OutOfRangeReason;
import com.opsassistant.common.type.Verdict;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class VerdictCalculatorTests {

	private static final LocalDate D310 = d(11, 17);

	private static VerdictResult verdict(LocalDate base, int beforeRelated, int beforeTotal, int afterRelated,
			int afterTotal, MarketRange range, boolean processed) {
		return VerdictCalculator.verdict(Windows.before(base, RULES.windowDays()),
				Windows.after(base, RULES.windowDays()), beforeRelated, beforeTotal, afterRelated, afterTotal,
				range, processed, RULES);
	}

	private static VerdictResult inRange(int br, int bt, int ar, int at) {
		return verdict(D310, br, bt, ar, at, JP_RANGE, true);
	}

	@Test
	void fr24_case310ShapeJpIsIncreaseKrIsLowSample() {
		VerdictResult jp = verdict(D310, 0, 23, 10, 28, JP_RANGE, true);
		VerdictResult kr = verdict(D310, 0, 4, 2, 6, KR_RANGE, true);
		assertThat(jp.verdict()).isEqualTo(Verdict.INCREASE);
		assertThat(jp.reason()).isNull();
		assertThat(kr.verdict()).isEqualTo(Verdict.LOW_SAMPLE);
		assertThat(kr.reason()).isNull();
	}

	@Test
	void fr24_denominatorNineIsLowSample_tenIsNot() {
		assertThat(inRange(0, 9, 5, 20).verdict()).isEqualTo(Verdict.LOW_SAMPLE);
		assertThat(inRange(0, 20, 5, 9).verdict()).isEqualTo(Verdict.LOW_SAMPLE);
		assertThat(inRange(0, 10, 5, 20).verdict()).isEqualTo(Verdict.INCREASE);
		assertThat(inRange(0, 20, 5, 10).verdict()).isEqualTo(Verdict.INCREASE);
	}

	@Test
	void fr24_afterRelatedTwoIsNotIncrease() {
		assertThat(inRange(0, 10, 2, 10).verdict()).isEqualTo(Verdict.NO_CHANGE);
	}

	@Test
	void fr24_before2of10_after3of10_isIncrease() {
		assertThat(inRange(2, 10, 3, 10).verdict()).isEqualTo(Verdict.INCREASE);
	}

	@Test
	void fr24_before3of10_after2of10_isDecrease() {
		assertThat(inRange(3, 10, 2, 10).verdict()).isEqualTo(Verdict.DECREASE);
	}

	@Test
	void fr24_afterEndBeyondCollectionIsOutOfRangeCollection() {
		// 기준일 12-04 -> 후 기간 12-04~12-17, 수집 끝 12-03. 분모가 커도 수집 기간 부족이다.
		VerdictResult result = verdict(d(12, 4), 0, 50, 10, 50, JP_RANGE, true);
		assertThat(result.verdict()).isEqualTo(Verdict.OUT_OF_RANGE);
		assertThat(result.reason()).isEqualTo(OutOfRangeReason.COLLECTION);
		// 분모가 0이어도 같은 판정이다.
		VerdictResult zero = verdict(d(12, 4), 0, 0, 0, 0, JP_RANGE, true);
		assertThat(zero.verdict()).isEqualTo(Verdict.OUT_OF_RANGE);
		assertThat(zero.reason()).isEqualTo(OutOfRangeReason.COLLECTION);
	}

	@Test
	void fr24_beforeStartOneDayBeforeProcessedFromIsOutOfRangeProcessing() {
		// 기준일 11-16 -> 전 기간 11-02~11-15, 처리 범위 시작 11-03. 수집 범위 안이다.
		VerdictResult result = verdict(d(11, 16), 0, 50, 10, 50, JP_RANGE, true);
		assertThat(result.verdict()).isEqualTo(Verdict.OUT_OF_RANGE);
		assertThat(result.reason()).isEqualTo(OutOfRangeReason.PROCESSING);
	}

	@Test
	void fr24_afterEndOneDayAfterProcessedToIsOutOfRangeProcessing() {
		// 기준일 11-18 -> 후 기간 끝 12-01, 처리 범위 끝 11-30.
		VerdictResult result = verdict(d(11, 18), 0, 50, 10, 50, JP_RANGE, true);
		assertThat(result.verdict()).isEqualTo(Verdict.OUT_OF_RANGE);
		assertThat(result.reason()).isEqualTo(OutOfRangeReason.PROCESSING);
	}

	@Test
	void fr24_case310IsNotOutOfRange() {
		Period before = Windows.before(D310, RULES.windowDays());
		Period after = Windows.after(D310, RULES.windowDays());
		assertThat(before).isEqualTo(new Period(d(11, 3), d(11, 16)));
		assertThat(after).isEqualTo(new Period(d(11, 17), d(11, 30)));
		assertThat(inRange(0, 23, 10, 28).verdict()).isNotEqualTo(Verdict.OUT_OF_RANGE);
	}

	@Test
	void c6_collectionCheckedBeforeProcessing() {
		// 수집 범위도 처리 범위도 벗어나면 수집 기간 부족이 먼저다. 처리하지 않는 앱이어도 같다.
		MarketRange narrow = new MarketRange(Market.JP, d(11, 10), COLLECTION_END);
		VerdictResult result = verdict(D310, 0, 50, 10, 50, narrow, false);
		assertThat(result.verdict()).isEqualTo(Verdict.OUT_OF_RANGE);
		assertThat(result.reason()).isEqualTo(OutOfRangeReason.COLLECTION);
	}

	@Test
	void c6_unprocessedAppIsAlwaysOutOfRangeProcessing() {
		VerdictResult result = verdict(D310, 0, 50, 10, 50, JP_RANGE, false);
		assertThat(result.verdict()).isEqualTo(Verdict.OUT_OF_RANGE);
		assertThat(result.reason()).isEqualTo(OutOfRangeReason.PROCESSING);
	}

	@Test
	void c7_c6WinsOverLowSample() {
		VerdictResult result = verdict(d(12, 4), 0, 3, 1, 2, JP_RANGE, true);
		assertThat(result.verdict()).isEqualTo(Verdict.OUT_OF_RANGE);
		assertThat(result.reason()).isEqualTo(OutOfRangeReason.COLLECTION);
	}

	@Test
	void c8_ratioComparedWithoutDivision() {
		// 정확히 10%p 차이(10/100 -> 20/100)는 증가, 1건 모자라면(19/100) 변화 없음.
		assertThat(inRange(10, 100, 20, 100).verdict()).isEqualTo(Verdict.INCREASE);
		assertThat(inRange(10, 100, 19, 100).verdict()).isEqualTo(Verdict.NO_CHANGE);
		// 정확히 10%p 감소는 감소.
		assertThat(inRange(20, 100, 10, 100).verdict()).isEqualTo(Verdict.DECREASE);
		assertThat(inRange(19, 100, 10, 100).verdict()).isEqualTo(Verdict.NO_CHANGE);
		// 분모가 달라도 나눗셈 없이 정확히 비교한다: 1/3 아님, 20/200=10% -> 40/300=13.33%는 3.33%p.
		assertThat(inRange(20, 200, 40, 300).verdict()).isEqualTo(Verdict.NO_CHANGE);
		// 큰 수에서도 넘치지 않는다(long).
		assertThat(inRange(0, 100_000, 100_000, 100_000).verdict()).isEqualTo(Verdict.INCREASE);
	}
}
