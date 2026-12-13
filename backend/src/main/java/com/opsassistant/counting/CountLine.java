package com.opsassistant.counting;

import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.OutOfRangeReason;
import com.opsassistant.common.type.Verdict;

public record CountLine(Market market, PeriodCount before, PeriodCount after, Verdict verdict,
		OutOfRangeReason outOfRangeReason) {
}
