package com.opsassistant.prepcard.dto;

import com.opsassistant.common.type.ChangeKind;

/** 연결한 변경: 근거 이슈의 관련 가능성 항목과 그 업데이트 이름. */
public record LinkedChangeDto(String id, ChangeKind kind, String title, String updateLabel, boolean synthetic) {
}
