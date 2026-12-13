package com.opsassistant.seed.process;

import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.PostResult;

/**
 * 3단계 결과. result는 ATTACHED / NEW_ISSUE / HOLD. issueId는 ATTACHED일 때만, newIssueTitle은 NEW_ISSUE일 때만.
 * stage·reason은 Claude가 준 값(앞뒤 공백 제거, 비면 null)이고 HOLD여도 남긴다.
 */
public record GroupingResult(PostResult result, HoldReason holdReason, String issueId, String newIssueTitle,
		String stage, String reason, String line) {

	public boolean grouped() {
		return result == PostResult.ATTACHED || result == PostResult.NEW_ISSUE;
	}
}
