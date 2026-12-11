package com.opsassistant.seed.process;

import com.opsassistant.common.type.StepName;
import com.opsassistant.common.type.StepStatus;

/** 단계 하나의 화면용 결과 한 줄. gapMs는 앞 단계가 끝난 뒤 이 단계가 끝날 때까지 걸린 시간. */
public record StepLine(StepName step, StepStatus status, String summary, int gapMs) {
}
