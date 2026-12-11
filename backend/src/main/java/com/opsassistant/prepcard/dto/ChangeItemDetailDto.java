package com.opsassistant.prepcard.dto;

import com.opsassistant.common.type.ChangeKind;
import com.opsassistant.update.ChangeItem;

/** 준비 카드 항목의 changeItem: 설명까지 준다. */
public record ChangeItemDetailDto(String id, ChangeKind kind, String title, String description, boolean synthetic) {

	public static ChangeItemDetailDto from(ChangeItem c) {
		return c == null ? null
				: new ChangeItemDetailDto(c.getId(), c.getKind(), c.getTitle(), c.getDescription(), c.getSynthetic());
	}
}
