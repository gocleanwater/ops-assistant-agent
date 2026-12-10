package com.opsassistant.seed.process;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostInfoCheck;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.prompt.ClauseInput;
import com.opsassistant.seed.prompt.LlmJson;
import com.opsassistant.seed.prompt.PostInput;
import com.opsassistant.seed.prompt.PromptFactory;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * 필수 정보 확인 (기능명세서 3.3 2·3번, FR-28). 조항은 manual_clause의 REQUIRED_INFO 전부. 조항의 target_channels에 글의 채널이
 * 없으면 대상 아님(행 없음, 호출 입력에도 넣지 않음). APP_VERSION이고 REVIEW이며 버전 칸이 있으면 코드가 CONFIRMED로 두고 그 조항은
 * Claude 입력에서 뺀다. 목록 밖(또는 빠진) 값의 키는 그 키의 조항만 넣어 한 번 다시 묻고, 또 목록 밖이면 그 키는 행을 만들지 않는다.
 * 저장하지 않고 행을 계산만 한다.
 */
@Component
public class InfoCheckStep {

	private final PromptFactory prompts;
	private final LlmPort llm;

	public InfoCheckStep(PromptFactory prompts, @Lazy LlmPort llm) {
		this.prompts = prompts;
		this.llm = llm;
	}

	/** 글 한 건의 확인 행. requiredInfo는 REQUIRED_INFO 조항(ID 순). 같은 키의 조항이 여럿이면 앞의 것만 쓴다. */
	public List<PostInfoCheck> check(Post post, List<ManualClause> requiredInfo) {
		Map<InfoKey, ManualClause> targets = new LinkedHashMap<>();
		for (ManualClause c : requiredInfo) {
			if (c.getInfoKey() != null && c.getTargetChannels().contains(post.getChannel().name())) {
				targets.putIfAbsent(c.getInfoKey(), c);
			}
		}
		List<PostInfoCheck> rows = new ArrayList<>();
		Map<InfoKey, ManualClause> ask = new LinkedHashMap<>();
		targets.forEach((key, clause) -> {
			if (confirmedByCode(post, key)) {
				rows.add(new PostInfoCheck(post.getId(), key, clause.getId(), InfoStatus.CONFIRMED));
			} else {
				ask.put(key, clause);
			}
		});
		if (ask.isEmpty()) {
			return rows;
		}
		PostInput input = new PostInput(post.getId(), post.getChannel(), post.getLang(), post.getMarket(),
				post.getPostedOn(), post.getAppVersion(), post.getBody());
		Map<InfoKey, InfoStatus> found = statuses(llm.call(prompts.infoCheck(input, clauses(ask))).json(), ask);
		Map<InfoKey, ManualClause> retry = new LinkedHashMap<>(ask);
		retry.keySet().removeAll(found.keySet());
		if (!retry.isEmpty()) {
			found.putAll(statuses(llm.call(prompts.infoCheck(input, clauses(retry))).json(), retry));
		}
		ask.forEach((key, clause) -> {
			InfoStatus status = found.get(key);
			if (status != null) {
				rows.add(new PostInfoCheck(post.getId(), key, clause.getId(), status));
			}
		});
		return rows;
	}

	static boolean confirmedByCode(Post post, InfoKey key) {
		return key == InfoKey.APP_VERSION && post.getChannel() == Channel.REVIEW && post.getAppVersion() != null
				&& !post.getAppVersion().isBlank();
	}

	/** 물은 키 중 목록 안의 상태를 받은 키만. 같은 키가 여러 번 오면 처음 받은 유효한 값. */
	static Map<InfoKey, InfoStatus> statuses(JsonNode json, Map<InfoKey, ManualClause> asked) {
		Map<InfoKey, InfoStatus> result = new EnumMap<>(InfoKey.class);
		JsonNode list = json == null || !json.isObject() ? null : json.get("results");
		if (list == null || !list.isArray()) {
			return result;
		}
		for (JsonNode item : list) {
			InfoKey key = LlmJson.enumOrNull(item, "infoKey", InfoKey.class);
			InfoStatus status = LlmJson.enumOrNull(item, "status", InfoStatus.class);
			if (key != null && status != null && asked.containsKey(key)) {
				result.putIfAbsent(key, status);
			}
		}
		return result;
	}

	private static List<ClauseInput> clauses(Map<InfoKey, ManualClause> byKey) {
		return byKey.values().stream().map(InfoCheckStep::toInput).toList();
	}

	static ClauseInput toInput(ManualClause c) {
		return new ClauseInput(c.getId(), c.getNumber(), c.getTitle(), c.getBody(), c.getInfoKey());
	}
}
