package com.opsassistant.seed.process;

import org.springframework.context.annotation.Lazy;
import com.opsassistant.common.type.BugSymptom;
import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.prompt.LlmJson;
import com.opsassistant.seed.prompt.PostInput;
import com.opsassistant.seed.prompt.PromptFactory;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * 1단계 유형 판단 (기능명세서 3.1). 검증 순서: ① 유형·버그 증상이 목록 밖 → HOLD(INVALID_OUTPUT) ② HAS인데 증상 문장이 빔 →
 * HOLD(INVALID_OUTPUT) ③ UNKNOWN → HOLD(SYMPTOM_UNKNOWN) ④ NONE → NOT_GROUPED. 긴급도는 따로 본다: 목록 밖이면 null.
 * 저장하지 않고 계산만 한다.
 */
@Component
public class TypeJudgeStep {

	static final Map<TypeLabel, String> TYPE_KO = Map.of(TypeLabel.BUG, "버그", TypeLabel.ACCOUNT, "계정·정지",
			TypeLabel.REPORT, "신고 관련", TypeLabel.OTHER, "그 외");
	static final Map<Urgency, String> URGENCY_KO = Map.of(Urgency.HIGH, "높음", Urgency.NORMAL, "보통",
			Urgency.LOW, "낮음");

	private final PromptFactory prompts;
	private final LlmPort llm;

	public TypeJudgeStep(PromptFactory prompts, @Lazy LlmPort llm) {
		this.prompts = prompts;
		this.llm = llm;
	}

	public TypeJudgment judge(PostInput post, LlmUsage usage) {
		LlmReply reply = llm.call(prompts.typeJudge(post));
		usage.add(reply);
		return validate(reply.json());
	}

	static TypeJudgment validate(JsonNode json) {
		TypeLabel type = LlmJson.enumOrNull(json, "typeLabel", TypeLabel.class);
		BugSymptom symptom = LlmJson.enumOrNull(json, "bugSymptom", BugSymptom.class);
		String symptomText = blankToNull(LlmJson.text(json, "symptomKo"));
		Urgency urgency = LlmJson.enumOrNull(json, "urgency", Urgency.class);
		String urgencyReason = blankToNull(LlmJson.text(json, "urgencyReason"));
		String symptomKo = symptom == BugSymptom.HAS ? symptomText : null;

		PostResult end;
		HoldReason hold = null;
		String text;
		if (type == null || symptom == null) {
			end = PostResult.HOLD;
			hold = HoldReason.INVALID_OUTPUT;
			text = "유형이나 버그 증상 값이 목록 밖: 보류(출력 검증 실패)";
		} else if (symptom == BugSymptom.HAS && symptomKo == null) {
			end = PostResult.HOLD;
			hold = HoldReason.INVALID_OUTPUT;
			text = "버그 증상 있음인데 증상 문장이 비어 있음: 보류(출력 검증 실패)";
		} else if (symptom == BugSymptom.UNKNOWN) {
			end = PostResult.HOLD;
			hold = HoldReason.SYMPTOM_UNKNOWN;
			text = "버그 증상 모름: 보류(증상 불명)";
		} else if (symptom == BugSymptom.NONE) {
			end = PostResult.NOT_GROUPED;
			text = "버그 증상 없음: 유형 '" + TYPE_KO.get(type) + "'만 기록";
		} else {
			end = null;
			text = "버그 증상 있음: " + symptomKo;
		}
		String line = text + " · " + (urgency == null ? "긴급도 없음" : "긴급 " + URGENCY_KO.get(urgency));
		return new TypeJudgment(type, symptom, symptomKo, urgency, urgencyReason, end, hold, line);
	}

	static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s;
	}
}
