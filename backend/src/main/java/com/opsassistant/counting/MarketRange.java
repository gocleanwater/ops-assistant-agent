package com.opsassistant.counting;

import com.opsassistant.common.type.Market;
import java.time.LocalDate;

/** 그 앱·마켓의 수집 범위. */
public record MarketRange(Market market, LocalDate rangeStart, LocalDate rangeEnd) {
}
