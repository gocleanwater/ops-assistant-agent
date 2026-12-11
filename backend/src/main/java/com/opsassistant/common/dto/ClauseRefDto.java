package com.opsassistant.common.dto;

import com.opsassistant.manual.ManualClause;

/** API 0.3의 ClauseRef. */
public record ClauseRefDto(String id, String number, String title, boolean synthetic) {

	public static ClauseRefDto from(ManualClause c) {
		return new ClauseRefDto(c.getId(), c.getNumber(), c.getTitle(), c.getSynthetic());
	}
}
