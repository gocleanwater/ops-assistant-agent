package com.opsassistant.seed.process;

import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.PostResult;
import java.util.List;

/** 글 한 건을 처리한 결과. steps는 저장한 run_step과 같은 다섯 줄. */
public record PostOutcome(String postId, PostResult result, HoldReason holdReason, String issueId, String runId,
		List<StepLine> steps) {
}
