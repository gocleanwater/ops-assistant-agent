package com.opsassistant.counting;

import com.opsassistant.common.type.OutOfRangeReason;
import com.opsassistant.common.type.Verdict;

/** 마켓별 판정 (C-6 ~ C-8, 기능명세서 4.1). 비율은 나눗셈 없이 정수로 비교한다. */
public final class VerdictCalculator {

	private VerdictCalculator() {
	}

	public static VerdictResult verdict(Period before, Period after, int beforeRelated, int beforeTotal,
			int afterRelated, int afterTotal, MarketRange range, boolean appProcessed, CountRules rules) {
		// C-6 수집 범위가 먼저다.
		if (outside(before, range.rangeStart(), range.rangeEnd()) || outside(after, range.rangeStart(), range.rangeEnd())) {
			return new VerdictResult(Verdict.OUT_OF_RANGE, OutOfRangeReason.COLLECTION);
		}
		// C-6 처리 범위.
		if (!appProcessed || outside(before, rules.processedFrom(), rules.processedTo())
				|| outside(after, rules.processedFrom(), rules.processedTo())) {
			return new VerdictResult(Verdict.OUT_OF_RANGE, OutOfRangeReason.PROCESSING);
		}
		// C-7 표본 부족.
		if (beforeTotal < rules.minDenominator() || afterTotal < rules.minDenominator()) {
			return new VerdictResult(Verdict.LOW_SAMPLE, null);
		}
		// C-8. 후 비율 - 전 비율 >= p%p  <=>  (afterRelated*beforeTotal - beforeRelated*afterTotal)*100 >= p*beforeTotal*afterTotal
		long diff = (long) afterRelated * beforeTotal - (long) beforeRelated * afterTotal;
		long threshold = (long) rules.increaseMinRatePoint() * beforeTotal * afterTotal;
		if (afterRelated >= rules.increaseMinCount() && diff * 100 >= threshold) {
			return new VerdictResult(Verdict.INCREASE, null);
		}
		if (beforeRelated >= rules.increaseMinCount() && -diff * 100 >= threshold) {
			return new VerdictResult(Verdict.DECREASE, null);
		}
		return new VerdictResult(Verdict.NO_CHANGE, null);
	}

	private static boolean outside(Period period, java.time.LocalDate start, java.time.LocalDate end) {
		return period.from().isBefore(start) || period.to().isAfter(end);
	}
}
