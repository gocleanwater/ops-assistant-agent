package com.opsassistant.common.dto;

import com.opsassistant.common.type.ChangeKind;
import com.opsassistant.update.ChangeItem;

/** Impact·티켓의 relatedChangeItem. */
public record ChangeItemRefDto(String id, ChangeKind kind, String title, boolean synthetic) {

	public static ChangeItemRefDto from(ChangeItem c) {
		return c == null ? null : new ChangeItemRefDto(c.getId(), c.getKind(), c.getTitle(), c.getSynthetic());
	}
}
