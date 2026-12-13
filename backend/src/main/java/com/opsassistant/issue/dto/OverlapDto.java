package com.opsassistant.issue.dto;

import com.opsassistant.counting.UpdateFact;
import java.time.LocalDate;

/** Impact.overlaps 한 줄. */
public record OverlapDto(String id, String label, LocalDate baseDate) {

	public static OverlapDto from(UpdateFact u) {
		return new OverlapDto(u.id(), u.label(), u.baseDate());
	}
}
