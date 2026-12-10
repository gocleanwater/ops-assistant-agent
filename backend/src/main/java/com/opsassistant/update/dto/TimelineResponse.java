package com.opsassistant.update.dto;

import java.util.List;

/** API 1.2 GET /apps/{packageId}/timeline. */
public record TimelineResponse(String packageId, ChannelCountsDto holdCounts, ChannelCountsDto ungroupedHighCounts,
		List<PendingPostDto> pendingPosts, List<TimelineUpdateDto> updates, List<TimelineIssueDto> unboundIssues) {
}
