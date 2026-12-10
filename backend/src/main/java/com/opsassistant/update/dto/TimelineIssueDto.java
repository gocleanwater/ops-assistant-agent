package com.opsassistant.update.dto;

import com.opsassistant.common.type.IssueStatus;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;
import java.util.List;

public record TimelineIssueDto(String id, String title, TypeLabel typeLabel, Urgency urgency, IssueStatus status,
		boolean empty, boolean hasSynthetic, List<CountDto> counts, ChannelCountsDto channelCounts) {
}
