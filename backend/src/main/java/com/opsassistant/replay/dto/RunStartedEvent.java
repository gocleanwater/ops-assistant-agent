package com.opsassistant.replay.dto;

import com.opsassistant.common.type.RunKind;
import com.opsassistant.common.type.StepName;
import java.util.List;

/** SSE run.started의 data (API 1.6). */
public record RunStartedEvent(String runId, RunKind kind, boolean replay, String label, List<StepName> steps) {
}
