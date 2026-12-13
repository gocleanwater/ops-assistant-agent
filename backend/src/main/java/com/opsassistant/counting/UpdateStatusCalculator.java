package com.opsassistant.counting;

import com.opsassistant.common.type.UpdateStatus;

/** 업데이트 상태 (FR-04). 저장하지 않고 데모 기준일로 그때그때 계산한다. */
public final class UpdateStatusCalculator {

	private UpdateStatusCalculator() {
	}

	public static UpdateStatus status(UpdateFact update, CountRules rules) {
		if (update.baseDate() == null) {
			return UpdateStatus.DATE_UNKNOWN;
		}
		if (update.baseDate().isAfter(rules.demoDate())) {
			return UpdateStatus.PLANNED;
		}
		if (Windows.after(update.baseDate(), rules.windowDays()).contains(rules.demoDate())) {
			return UpdateStatus.WATCHING;
		}
		return UpdateStatus.CLOSED;
	}
}
