package com.opsassistant.seed.process;

import org.springframework.context.annotation.Lazy;
import static com.opsassistant.seed.process.TypeJudgeStep.blankToNull;

import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.prompt.CandidateIssue;
import com.opsassistant.seed.prompt.GroupingDecision;
import com.opsassistant.seed.prompt.LlmJson;
import com.opsassistant.seed.prompt.PostInput;
import com.opsassistant.seed.prompt.PromptFactory;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * 3단계 묶기 판단 (기능명세서 3.1). 검증 순서: decision 목록 밖 → ATTACH인데 후보에 없는 이슈 → NEW인데 이름이 빔 →
 * ATTACH·NEW인데 이유가 빔 (여기까지 HOLD(INVALID_OUTPUT)) → ATTACH·NEW인데 단계가 비었거나 "없음" → HOLD(STAGE_UNKNOWN).
 * Claude가 고른 HOLD는 STAGE_UNKNOWN. 저장하지 않고 계산만 한다.
 */
@Component
public class GroupingStep {

	static final String NO_STAGE_WORD = "없음";

	private final PromptFactory prompts;
	private final LlmPort llm;

	public GroupingStep(PromptFactory prompts, @Lazy LlmPort llm) {
		this.prompts = prompts;
		this.llm = llm;
	}

	/** symptomKo는 1단계의 증상 문장. 긴급도는 받지 않는다(FR-48). */
	public GroupingResult decide(PostInput post, String symptomKo, List<CandidateIssue> candidates, LlmUsage usage) {
		LlmReply reply = llm.call(prompts.grouping(post, symptomKo, candidates));
		usage.add(reply);
		return validate(reply.json(), candidates);
	}

	static GroupingResult validate(JsonNode json, List<CandidateIssue> candidates) {
		GroupingDecision decision = LlmJson.enumOrNull(json, "decision", GroupingDecision.class);
		String issueId = blankToNull(LlmJson.text(json, "issueId"));
		String stage = blankToNull(LlmJson.text(json, "stage"));
		String reason = blankToNull(LlmJson.text(json, "reason"));
		String newTitle = blankToNull(LlmJson.text(json, "newIssueTitle"));

		if (decision == null) {
			return invalid(stage, reason);
		}
		if (decision == GroupingDecision.HOLD) {
			return hold(HoldReason.STAGE_UNKNOWN, stage, reason);
		}
		Optional<CandidateIssue> target = Optional.empty();
		if (decision == GroupingDecision.ATTACH) {
			target = candidates.stream().filter(c -> c.issueId().equals(issueId)).findFirst();
			if (target.isEmpty()) {
				return invalid(stage, reason);
			}
		}
		if (decision == GroupingDecision.NEW && newTitle == null) {
			return invalid(stage, reason);
		}
		if (reason == null) {
			return invalid(stage, null);
		}
		if (stage == null || NO_STAGE_WORD.equals(stage)) {
			return hold(HoldReason.STAGE_UNKNOWN, stage, reason);
		}
		if (decision == GroupingDecision.ATTACH) {
			CandidateIssue c = target.orElseThrow();
			return new GroupingResult(PostResult.ATTACHED, null, c.issueId(), null, stage, reason,
					"'" + c.title() + "'에 붙임");
		}
		return new GroupingResult(PostResult.NEW_ISSUE, null, null, newTitle, stage, reason,
				"새 이슈 '" + newTitle + "' 만듦");
	}

	private static GroupingResult invalid(String stage, String reason) {
		return hold(HoldReason.INVALID_OUTPUT, stage, reason);
	}

	private static GroupingResult hold(HoldReason why, String stage, String reason) {
		String line = why == HoldReason.STAGE_UNKNOWN ? "보류(발생 단계 불명)" : "보류(출력 검증 실패)";
		return new GroupingResult(PostResult.HOLD, why, null, null, stage, reason, line);
	}
}
