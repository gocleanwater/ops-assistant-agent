package com.opsassistant.replay.dto;

import com.opsassistant.post.PostDto;
import java.util.List;

/**
 * 글 재생의 SSE run.completed data (API 1.6). applied=false면 건수가 바뀌지 않았다: 이미 반영된 재생이거나, 스트림을 연 뒤 되돌리기가 있어
 * 반영하지 않은 경우(FR-37, 이때 post는 null, affectedIssueIds는 빈 목록).
 */
public record PostRunCompletedEvent(String runId, boolean applied, List<String> affectedIssueIds, PostDto post) {
}
