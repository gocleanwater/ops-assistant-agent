package com.opsassistant.update.dto;

import com.opsassistant.counting.PeriodCount;
import java.time.LocalDate;

public record PeriodCountDto(int related, int total, int versionUnknown, LocalDate from, LocalDate to) {

	public static PeriodCountDto from(PeriodCount p) {
		return new PeriodCountDto(p.related(), p.total(), p.versionUnknown(), p.from(), p.to());
	}
}
