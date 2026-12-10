package com.opsassistant.counting;

import com.opsassistant.common.type.Urgency;
import java.util.Collection;

/** 긴급도 순위 (FR-48): 높음 0, 보통 1, 낮음 2, 없음 3. enum 순서나 글자순에 기대지 않고 순위 숫자로 비교한다. */
public final class UrgencyRank {

	private UrgencyRank() {
	}

	public static int rank(Urgency urgency) {
		if (urgency == null) {
			return 3;
		}
		return switch (urgency) {
			case HIGH -> 0;
			case NORMAL -> 1;
			case LOW -> 2;
		};
	}

	/** 가장 높은 값. 비었거나 전부 null이면 null. */
	public static Urgency highest(Collection<Urgency> values) {
		Urgency best = null;
		for (Urgency u : values) {
			if (u != null && (best == null || rank(u) < rank(best))) {
				best = u;
			}
		}
		return best;
	}
}
