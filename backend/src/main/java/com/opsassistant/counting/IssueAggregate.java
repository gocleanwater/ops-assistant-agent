package com.opsassistant.counting;

import com.opsassistant.common.type.Urgency;
import java.util.List;

/** 방문자에게 보이는 소속으로 다시 센 이슈 집계. baseUpdate null = 기준 업데이트 없음. */
public record IssueAggregate(String issueId, UpdateFact baseUpdate, List<CountLine> counts, List<UpdateFact> overlaps,
		ChannelCounts channelCounts, List<VersionCount> affectedVersions, List<MissingInfo> missingInfo,
		Urgency urgency, int postCount, boolean hasSynthetic, boolean empty, boolean stale) {
}
