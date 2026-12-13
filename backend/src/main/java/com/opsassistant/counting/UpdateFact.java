package com.opsassistant.counting;

import com.opsassistant.common.type.UpdateKind;
import java.time.LocalDate;

/** 계산에 쓰는 업데이트 한 건. baseDate null = 출시일 알 수 없음. */
public record UpdateFact(String id, String label, UpdateKind kind, LocalDate baseDate,
		boolean baseDateEstimated, boolean planned) {
}
