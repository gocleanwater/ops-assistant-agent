package com.opsassistant.counting;

import java.time.LocalDate;

/** 세는 규칙의 기준값. 모든 기준 숫자는 설정에서 와서 여기로 들어온다. */
public record CountRules(int windowDays, int minDenominator, int increaseMinCount, int increaseMinRatePoint,
		LocalDate processedFrom, LocalDate processedTo, LocalDate demoDate) {
}
