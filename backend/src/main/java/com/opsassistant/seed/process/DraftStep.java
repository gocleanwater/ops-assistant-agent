package com.opsassistant.seed.process;

import com.opsassistant.common.type.DraftKind;
import com.opsassistant.common.type.Severity;
import com.opsassistant.counting.CountLine;
import com.opsassistant.counting.MissingInfo;
import com.opsassistant.draft.Draft;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.prompt.ClauseInput;
import com.opsassistant.seed.prompt.LlmJson;
import com.opsassistant.seed.prompt.PromptFactory;
import com.opsassistant.seed.prompt.SymptomStage;
import java.util.List;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * 초안 생성 (기능명세서 3.4, FR-30, FR-32). 저장하는 것은 Claude가 채우는 서술 칸(draft.narrative)뿐이다. Spring이 채우는 칸(영향 버전,
 * 전후 건수, 대표 글, 관련 가능성 항목, 근거 조항, 빠진 정보 요약)은 Claude 출력에 있어도 버리고 조회할 때 만든다(ERD 3.3).
 * 필수 칸이 비었거나 형이 다르면 한 번 다시 요청한다({@link StructuredCall}).
 */
@Component
public class DraftStep {

	static final List<String> TICKET_KEYS = List.of("title", "symptom", "reproHints", "severity", "severityReason");

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	private final PromptFactory prompts;
	private final LlmPort llm;

	public DraftStep(PromptFactory prompts, @Lazy LlmPort llm) {
		this.prompts = prompts;
		this.llm = llm;
	}

	public static String ticketId(String issueId) {
		return "DRF-" + issueId + "-TICKET";
	}

	public static String questionId(String issueId) {
		return "DRF-" + issueId + "-QUESTION";
	}

	/** 개발팀 티켓 초안. handoffClauses는 매뉴얼의 전달 기준(HANDOFF) 조항. */
	public Draft ticket(String issueId, String issueSummary, List<SymptomStage> posts, List<CountLine> counts,
			List<ClauseInput> handoffClauses) {
		ObjectNode narrative = StructuredCall.callTwice(llm,
				prompts.ticket(issueSummary, posts, counts, handoffClauses), DraftStep::ticketNarrative, issueId);
		return new Draft(ticketId(issueId), DraftKind.TICKET, issueId, null, null, narrative);
	}

	/** 확인 질문 초안. missingInfo와 조항은 m ≥ 1인 키만 넘긴다. */
	public Draft question(String issueId, String issueSummary, List<MissingInfo> missingInfo,
			List<ClauseInput> requiredInfoClauses) {
		ObjectNode narrative = StructuredCall.callTwice(llm,
				prompts.question(issueSummary, missingInfo, requiredInfoClauses), DraftStep::questionNarrative,
				issueId);
		return new Draft(questionId(issueId), DraftKind.QUESTION, issueId, null, null, narrative);
	}

	/** TICKET의 다섯 키만. 하나라도 비었거나 severity가 목록 밖이면 null. */
	static ObjectNode ticketNarrative(JsonNode json) {
		ObjectNode node = NODES.objectNode();
		for (String key : TICKET_KEYS) {
			String value = LlmJson.text(json, key);
			if (value == null || value.isEmpty()) {
				return null;
			}
			node.put(key, value);
		}
		if (LlmJson.enumOrNull(json, "severity", Severity.class) == null) {
			return null;
		}
		return node;
	}

	static ObjectNode questionNarrative(JsonNode json) {
		String body = LlmJson.text(json, "body");
		if (body == null || body.isEmpty()) {
			return null;
		}
		return NODES.objectNode().put("body", body);
	}
}
