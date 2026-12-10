package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 빠진 정보 n·m (기능명세서 3.3 4번, FR-28). 조항마다 한 줄, InfoKey 선언 순서. */
public final class MissingInfoCounter {

	private static final Comparator<RequiredInfoRule> RULE_ORDER = Comparator
			.comparing(RequiredInfoRule::infoKey)
			.thenComparing(RequiredInfoRule::clauseId);

	private MissingInfoCounter() {
	}

	public static List<MissingInfo> count(Collection<PostFact> issuePosts, List<RequiredInfoRule> rules,
			Collection<InfoCheckFact> checks) {
		Map<String, InfoStatus> statusByPostKey = new HashMap<>();
		for (InfoCheckFact c : checks) {
			statusByPostKey.put(key(c.postId(), c.infoKey()), c.status());
		}
		List<PostFact> sortedPosts = issuePosts.stream().sorted(Comparator.comparing(PostFact::id)).toList();
		return rules.stream()
				.sorted(RULE_ORDER)
				.map(rule -> {
					int required = 0;
					List<String> missing = new ArrayList<>();
					for (PostFact p : sortedPosts) {
						if (!rule.targetChannels().contains(p.channel())) {
							continue; // 대상 아님
						}
						required++;
						if (!confirmed(p, rule.infoKey(), statusByPostKey.get(key(p.id(), rule.infoKey())))) {
							missing.add(p.id());
						}
					}
					return new MissingInfo(rule.infoKey(), rule.label(), rule.clauseId(), required, missing.size(),
							List.copyOf(missing));
				})
				.toList();
	}

	/** ① APP_VERSION이고 REVIEW이며 버전 칸이 있으면 행과 관계없이 확인됨. ② 그 밖에는 행이 CONFIRMED일 때만. */
	private static boolean confirmed(PostFact p, InfoKey infoKey, InfoStatus status) {
		if (infoKey == InfoKey.APP_VERSION && p.channel() == Channel.REVIEW && !p.versionUnknown()) {
			return true;
		}
		return status == InfoStatus.CONFIRMED;
	}

	private static String key(String postId, InfoKey infoKey) {
		return postId + "\u0000" + infoKey.name();
	}
}
