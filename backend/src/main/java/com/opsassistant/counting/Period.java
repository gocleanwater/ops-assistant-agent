package com.opsassistant.counting;

import java.time.LocalDate;

/** 양 끝을 포함하는 날짜 구간. */
public record Period(LocalDate from, LocalDate to) {

	public boolean contains(LocalDate d) {
		return !d.isBefore(from) && !d.isAfter(to);
	}
}
