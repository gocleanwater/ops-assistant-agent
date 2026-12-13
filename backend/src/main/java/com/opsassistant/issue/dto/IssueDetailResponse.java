package com.opsassistant.issue.dto;

import com.opsassistant.common.dto.ChannelCountsDto;
import com.opsassistant.common.dto.VersionCountDto;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.IssueStatus;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;
import java.util.List;

/**
 * API 1.3 GET /issues/{issueId}와 GET /issues/{issueId}/snapshot?at=basis.
 * preparedBy, resolution은 2순위라 항상 null. 스냅샷이면 drafts는 빈 배열, countsVersion은 null.
 */
public record IssueDetailResponse(String id, String packageId, String title, TypeLabel typeLabel, Urgency urgency,
		IssueOrigin origin, IssueStatus status, boolean empty, boolean hasSynthetic, String summary,
		boolean summaryStale, ImpactDto impact, ChannelCountsDto channelCounts, List<VersionCountDto> affectedVersions,
		List<MissingInfoDto> missingInfo, List<ActionDto> actions, boolean manualStale, List<DraftRefDto> drafts,
		Object preparedBy, Object resolution, String countsVersion) {
}
