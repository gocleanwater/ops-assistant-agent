package com.opsassistant.counting;

import java.time.LocalDate;

/** 전 기간과 후 기간. 기준일 D는 후 기간에 들어간다 (C-2, D-08). */
public final class Windows {

	private Windows() {
	}

	/** D-windowDays ~ D-1 */
	public static Period before(LocalDate baseDate, int windowDays) {
		return new Period(baseDate.minusDays(windowDays), baseDate.minusDays(1));
	}

	/** D ~ D+windowDays-1 */
	public static Period after(LocalDate baseDate, int windowDays) {
		return new Period(baseDate, baseDate.plusDays(windowDays - 1L));
	}
}
