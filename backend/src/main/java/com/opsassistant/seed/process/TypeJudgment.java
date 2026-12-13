package com.opsassistant.seed.process;

import com.opsassistant.common.type.BugSymptom;
import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;

/**
 * 1단계 결과. 저장할 값은 목록 안의 값만(밖이면 null). endResult가 null이면 묶기로 넘어가고, 아니면 1단계에서 끝난다
 * (NOT_GROUPED 또는 HOLD).
 */
public record TypeJudgment(TypeLabel typeLabel, BugSymptom bugSymptom, String symptomKo, Urgency urgency,
		String urgencyReason, PostResult endResult, HoldReason holdReason, String line) {

	public boolean continues() {
		return endResult == null;
	}
}
