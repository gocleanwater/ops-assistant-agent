package com.opsassistant.replay.dto;

import com.opsassistant.post.PostDto;
import java.util.List;

/** 글 재생의 SSE run.completed data (API 1.6). applied=false면 이미 반영된 재생이라 건수가 바뀌지 않았다. */
public record PostRunCompletedEvent(String runId, boolean applied, List<String> affectedIssueIds, PostDto post) {
}
