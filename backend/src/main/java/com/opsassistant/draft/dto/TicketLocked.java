package com.opsassistant.draft.dto;

import com.opsassistant.common.dto.BaseUpdateDto;
import com.opsassistant.common.dto.ChangeItemRefDto;
import com.opsassistant.common.dto.ClauseRefDto;
import com.opsassistant.common.dto.CountDto;
import com.opsassistant.common.dto.VersionCountDto;
import com.opsassistant.post.PostDto;
import java.util.List;

/** TICKET 초안의 locked(Spring이 채우는 칸, 기능명세서 3.4). 조회할 때마다 현재 소속으로 만든다. */
public record TicketLocked(List<VersionCountDto> affectedVersions, List<CountDto> beforeAfter,
		BaseUpdateDto baseUpdate, String baseDateNote, List<PostDto> representativePosts,
		ChangeItemRefDto relatedChangeItem, List<ClauseRefDto> clauses) {
}
