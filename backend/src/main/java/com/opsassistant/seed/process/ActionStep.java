package com.opsassistant.seed.process;

import com.opsassistant.common.type.ActionKind;
import com.opsassistant.counting.CountLine;
import com.opsassistant.counting.MissingInfo;
import com.opsassistant.issue.IssueAction;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.prompt.ClauseInput;
import com.opsassistant.seed.prompt.LlmJson;
import com.opsassistant.seed.prompt.PromptFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * 다음 할 일 (기능명세서 3.3 5번, FR-29). 입력: 이슈 요약, 키별 n·m, 판정, 받은 조항(issue_impact.clause_ids). 받은 조항 목록에 없는
 * clauseId의 항목은 버린다. owner·due는 비면 null, done은 boolean이 아니면 null. items가 배열이 아니거나 어느 항목의 kind가 목록 밖,
 * text가 빔, owner·due·done의 형이 다르면 구조에 맞지 않는 응답으로 보고 한 번 다시 요청한다({@link StructuredCall}).
 */
@Component
public class ActionStep {

	private final PromptFactory prompts;
	private final LlmPort llm;

	public ActionStep(PromptFactory prompts, @Lazy LlmPort llm) {
		this.prompts = prompts;
		this.llm = llm;
	}

	public List<IssueAction> plan(String issueId, String issueSummary, List<MissingInfo> missingInfo,
			List<CountLine> counts, List<ClauseInput> receivedClauses) {
		Set<String> allowed = receivedClauses.stream().map(ClauseInput::clauseId).collect(Collectors.toSet());
		return StructuredCall.callTwice(llm, prompts.actions(issueSummary, missingInfo, counts, receivedClauses),
				json -> parse(json, issueId, allowed), issueId);
	}

	/** 구조에 맞지 않으면 null. 받은 조항에 없는 항목은 버리고 seq를 1부터 다시 매긴다. */
	static List<IssueAction> parse(JsonNode json, String issueId, Set<String> allowedClauseIds) {
		JsonNode items = json == null || !json.isObject() ? null : json.get("items");
		if (items == null || !items.isArray()) {
			return null;
		}
		List<IssueAction> rows = new ArrayList<>();
		for (JsonNode item : items) {
			ActionKind kind = LlmJson.enumOrNull(item, "kind", ActionKind.class);
			String text = LlmJson.text(item, "text");
			if (kind == null || text == null || text.isEmpty() || !optionalString(item, "owner")
					|| !optionalString(item, "due") || !optionalBoolean(item, "done")) {
				return null;
			}
			String clauseId = LlmJson.text(item, "clauseId");
			if (clauseId == null || !allowedClauseIds.contains(clauseId)) {
				continue;
			}
			JsonNode done = item.get("done");
			rows.add(new IssueAction(issueId, kind, text, clauseId, rows.size() + 1, blankToNull(item, "owner"),
					blankToNull(item, "due"), done != null && done.isBoolean() ? done.asBoolean() : null));
		}
		return rows;
	}

	private static boolean optionalString(JsonNode item, String key) {
		JsonNode v = item.get(key);
		return v == null || v.isNull() || v.isString();
	}

	private static boolean optionalBoolean(JsonNode item, String key) {
		JsonNode v = item.get(key);
		return v == null || v.isNull() || v.isBoolean();
	}

	private static String blankToNull(JsonNode item, String key) {
		String v = LlmJson.text(item, key);
		return v == null || v.isEmpty() ? null : v;
	}
}
