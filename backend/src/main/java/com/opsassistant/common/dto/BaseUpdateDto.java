package com.opsassistant.common.dto;

import com.opsassistant.counting.UpdateFact;
import java.time.LocalDate;

/** Impact·티켓의 baseUpdate. null이면 기준 업데이트 없음. */
public record BaseUpdateDto(String id, String label, LocalDate baseDate, boolean baseDateEstimated) {

	public static BaseUpdateDto from(UpdateFact u) {
		return u == null ? null : new BaseUpdateDto(u.id(), u.label(), u.baseDate(), u.baseDateEstimated());
	}
}
