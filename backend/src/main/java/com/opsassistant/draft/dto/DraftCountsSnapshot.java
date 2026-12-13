package com.opsassistant.draft.dto;

import com.opsassistant.common.dto.ChannelCountsDto;
import com.opsassistant.common.dto.CountDto;
import com.opsassistant.common.dto.MissingSummaryDto;
import com.opsassistant.counting.IssueAggregate;
import java.util.List;

/**
 * approval_record.counts_snapshot의 모양(target_type = DRAFT, ERD 4장). 결정 API가 {@link #of(IssueAggregate)}로 만들어 저장하고,
 * 조회는 이 모양으로 읽어 approval.countsAtDecision, channelCountsAtDecision, postCountAtDecision으로 내려 준다.
 */
public record DraftCountsSnapshot(List<CountDto> counts, ChannelCountsDto channelCounts, Integer postCount,
		List<MissingSummaryDto> missingInfo) {

	public static DraftCountsSnapshot of(IssueAggregate a) {
		return new DraftCountsSnapshot(a.counts().stream().map(CountDto::from).toList(),
				ChannelCountsDto.from(a.channelCounts()), a.postCount(),
				a.missingInfo().stream().map(MissingSummaryDto::from).toList());
	}

	public static DraftCountsSnapshot empty() {
		return new DraftCountsSnapshot(null, null, null, null);
	}
}
