package com.opsassistant.draft.dto;

import com.opsassistant.common.type.IssueStatus;

/** API 1.4 결정 응답: 결정을 반영한 초안과 그 방문자 기준으로 다시 계산한 이슈 상태. */
public record DecisionResponse(DraftResponse draft, IssueStatus issueStatus) {
}
