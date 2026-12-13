package com.opsassistant.issue.dto;

import com.opsassistant.common.type.DraftKind;
import com.opsassistant.common.type.DraftStatus;

/** 이슈 상세의 drafts 한 줄. status는 그 방문자의 승인 기록에서 계산한다. */
public record DraftRefDto(String id, DraftKind kind, DraftStatus status) {
}
