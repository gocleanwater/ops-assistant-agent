package com.opsassistant.update.dto;

import com.opsassistant.counting.ChannelCounts;

public record ChannelCountsDto(int review, int inquiry) {

	public static ChannelCountsDto from(ChannelCounts c) {
		return new ChannelCountsDto(c.review(), c.inquiry());
	}
}
