package com.opsassistant.common.dto;

import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.OutOfRangeReason;
import com.opsassistant.common.type.Verdict;
import com.opsassistant.counting.CountLine;

/** API 0.3의 Count. */
public record CountDto(Market market, PeriodCountDto before, PeriodCountDto after, Verdict verdict,
		OutOfRangeReason outOfRangeReason) {

	public static CountDto from(CountLine l) {
		return new CountDto(l.market(), PeriodCountDto.from(l.before()), PeriodCountDto.from(l.after()), l.verdict(),
				l.outOfRangeReason());
	}
}
