package com.opsassistant.issue.dto;

import com.opsassistant.common.dto.ClauseRefDto;
import com.opsassistant.common.type.ActionKind;

/** 이슈 상세의 actions 한 줄. owner·due·done이 null이면 화면은 "확인된 정보 없음". */
public record ActionDto(ActionKind kind, String text, ClauseRefDto clause, String owner, String due, Boolean done) {
}
