package com.opsassistant.prepcard.dto;

import com.opsassistant.common.dto.ChannelCountsDto;
import com.opsassistant.common.dto.CountDto;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * 관측한 사실(PAST_ISSUE). baseUpdate·counts·channelCounts는 근거 기준 시각에 복사해 둔 basis_counts 그대로이고,
 * currentCounts·currentChannelCounts는 baseUpdate를 고정한 채 방문자의 현재 소속으로 다시 센 값이다.
 */
public record ObservedDto(IssueRefDto issue, String evidenceLabel, JsonNode baseUpdate, JsonNode counts,
		List<CountDto> currentCounts, JsonNode channelCounts, ChannelCountsDto currentChannelCounts) {
}
