package com.opsassistant.post;

/**
 * API 1.3 POST /posts/{postId}/move 요청. target은 ISSUE / NEW_ISSUE / OTHER. 모르는 target도 400 INVALID_REQUEST로
 * 같은 길을 타도록 문자열로 받고 MoveService가 확인한다.
 */
public record MoveRequest(String target, String issueId, String title) {
}
