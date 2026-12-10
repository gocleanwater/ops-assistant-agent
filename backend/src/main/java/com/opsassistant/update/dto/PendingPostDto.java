package com.opsassistant.update.dto;

import com.opsassistant.common.type.Channel;

/** 본문 전체는 싣지 않는다. preview만. */
public record PendingPostDto(String id, Channel channel, String lang, String preview, boolean played,
		boolean synthetic) {
}
