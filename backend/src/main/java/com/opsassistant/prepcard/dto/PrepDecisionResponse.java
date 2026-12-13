package com.opsassistant.prepcard.dto;

import com.opsassistant.common.type.PrepCardStatus;

/** API 1.5 항목 결정 응답: 결정을 반영한 항목과 다시 계산한 카드 상태. */
public record PrepDecisionResponse(PrepItemDto item, PrepCardStatus cardStatus) {
}
