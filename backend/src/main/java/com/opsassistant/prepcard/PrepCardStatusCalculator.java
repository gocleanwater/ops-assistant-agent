package com.opsassistant.prepcard;

import com.opsassistant.common.type.PrepCardStatus;
import com.opsassistant.common.type.PrepItemStatus;
import java.util.Collection;

/**
 * 카드 상태 (FR-11, 기능명세서 2.5). 모든 항목이 결정되고 승인이 1개 이상이면 READY, 모든 항목이 반려면 REJECTED, 그 밖은 IN_PROGRESS.
 * 항목이 0개인 카드는 결정할 것이 없으므로 IN_PROGRESS로 둔다(사람 승인 없이 READY가 되지 않게, NFR-06).
 */
public final class PrepCardStatusCalculator {

	private PrepCardStatusCalculator() {
	}

	public static PrepCardStatus of(Collection<PrepItemStatus> items) {
		if (items.isEmpty() || items.contains(PrepItemStatus.PENDING)) {
			return PrepCardStatus.IN_PROGRESS;
		}
		return items.contains(PrepItemStatus.APPROVED) ? PrepCardStatus.READY : PrepCardStatus.REJECTED;
	}
}
