package com.opsassistant.post;

import java.util.List;

/** API 1.3 POST /posts/{postId}/move 응답. post는 옮긴 뒤 다시 계산한 그 방문자 기준의 글. */
public record MoveResponse(PostDto post, String fromIssueId, String toIssueId, List<String> affectedIssueIds) {
}
