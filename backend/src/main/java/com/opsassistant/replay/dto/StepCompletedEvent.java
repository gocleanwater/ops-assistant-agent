package com.opsassistant.replay.dto;

import com.opsassistant.common.type.StepName;
import com.opsassistant.common.type.StepStatus;

/** SSE step.completed의 data (API 1.6). summary는 저장된 문구 그대로. */
public record StepCompletedEvent(int seq, StepName step, String label, StepStatus status, String summary) {
}
