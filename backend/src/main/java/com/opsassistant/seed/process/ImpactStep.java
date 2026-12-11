package com.opsassistant.seed.process;

import com.opsassistant.common.type.Verdict;
import com.opsassistant.counting.CountLine;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.UpdateFact;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.prompt.ChangeItemInput;
import com.opsassistant.seed.prompt.LlmJson;
import com.opsassistant.seed.prompt.PromptFactory;
import com.opsassistant.update.ChangeItem;
import com.opsassistant.update.ChangeItemRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * 영향 해석 (기능명세서 3.2, FR-26). 입력 변경 항목은 기준 업데이트 자체의 항목 전부 + C-9로 겹치는 다른 업데이트의 항목 전부.
 * 검증: ID가 넘긴 목록에 없으면 "관련 항목 없음". reason에 "원인"이 있으면 한 번 다시 요청하고, 또 있으면 "관련 항목 없음".
 * 응답이 구조에 맞지 않아도(ID·reason이 문자열이 아니거나 reason이 빔) "관련 항목 없음". 기준 업데이트가 없으면 호출하지 않는다.
 */
@Component
public class ImpactStep {

	static final String FORBIDDEN_WORD = "원인";

	private final PromptFactory prompts;
	private final LlmPort llm;
	private final ChangeItemRepository changeItems;

	public ImpactStep(PromptFactory prompts, @Lazy LlmPort llm, ChangeItemRepository changeItems) {
		this.prompts = prompts;
		this.llm = llm;
		this.changeItems = changeItems;
	}

	/** 해석 결과. 기준 업데이트가 없으면 {@link ImpactResult#notRun()}. */
	public ImpactResult interpret(String issueSummary, IssueAggregate aggregate) {
		if (aggregate.baseUpdate() == null) {
			return ImpactResult.notRun();
		}
		List<ChangeItemInput> items = itemsFor(aggregate);
		Set<String> passed = items.stream().map(ChangeItemInput::id).collect(Collectors.toSet());
		boolean insufficient = evidenceInsufficient(aggregate.counts());

		LlmReply reply = llm.call(prompts.impact(issueSummary, aggregate.counts(), items));
		String reason = LlmJson.text(reply.json(), "reason");
		if (reason != null && reason.contains(FORBIDDEN_WORD)) {
			reply = llm.call(prompts.impactRetry(issueSummary, aggregate.counts(), items));
			reason = LlmJson.text(reply.json(), "reason");
			if (reason != null && reason.contains(FORBIDDEN_WORD)) {
				return ImpactResult.noRelatedItem(insufficient);
			}
		}
		return validate(reply.json(), passed, insufficient);
	}

	static ImpactResult validate(JsonNode json, Set<String> passed, boolean insufficient) {
		String reason = LlmJson.text(json, "reason");
		JsonNode idNode = json == null ? null : json.get("relatedChangeItemId");
		if (reason == null || reason.isEmpty() || reason.contains(FORBIDDEN_WORD) || idNode == null
				|| !idNode.isString()) {
			return ImpactResult.noRelatedItem(insufficient);
		}
		String id = idNode.asString().strip();
		if (id.isEmpty()) {
			return new ImpactResult(true, null, reason, insufficient);
		}
		if (!passed.contains(id)) {
			return ImpactResult.noRelatedItem(insufficient);
		}
		return new ImpactResult(true, id, reason, insufficient);
	}

	/** 기준 업데이트 + 겹치는 업데이트의 change_item 전부. 업데이트 순서(기준 먼저, 겹침은 C-9 순서), 그 안은 항목 ID 순. */
	List<ChangeItemInput> itemsFor(IssueAggregate aggregate) {
		List<UpdateFact> updates = new ArrayList<>();
		updates.add(aggregate.baseUpdate());
		updates.addAll(aggregate.overlaps());
		List<ChangeItemInput> items = new ArrayList<>();
		for (UpdateFact u : updates) {
			changeItems.findByUpdateId(u.id()).stream()
					.sorted(Comparator.comparing(ChangeItem::getId))
					.map(c -> new ChangeItemInput(c.getId(), c.getKind(), c.getTitle(), c.getDescription()))
					.forEach(items::add);
		}
		return items;
	}

	/** 모든 마켓의 판정이 판단 보류나 비교 불가면 근거 부족. */
	static boolean evidenceInsufficient(List<CountLine> counts) {
		return counts.stream()
				.allMatch(c -> c.verdict() == Verdict.LOW_SAMPLE || c.verdict() == Verdict.OUT_OF_RANGE);
	}

	/**
	 * @param run 해석을 돌렸는가. false면 related·reason·evidenceInsufficient 모두 null로 저장한다.
	 */
	public record ImpactResult(boolean run, String relatedChangeItemId, String reason, Boolean evidenceInsufficient) {

		static ImpactResult notRun() {
			return new ImpactResult(false, null, null, null);
		}

		static ImpactResult noRelatedItem(boolean insufficient) {
			return new ImpactResult(true, null, IssueStage.NO_RELATED_ITEM, insufficient);
		}
	}
}
