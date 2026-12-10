package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 영향 버전 (C-3): 이슈에 묶인 REVIEW 전체(모든 마켓, 기간 제한 없음)의 버전별 건수. 버전 미상은 맨 뒤 한 줄. */
public final class AffectedVersionsCalculator {

	private AffectedVersionsCalculator() {
	}

	public static List<VersionCount> of(Collection<PostFact> issuePosts) {
		Map<String, Integer> byVersion = new HashMap<>();
		int unknown = 0;
		for (PostFact p : issuePosts) {
			if (p.channel() != Channel.REVIEW) {
				continue;
			}
			if (p.versionUnknown()) {
				unknown++;
			} else {
				byVersion.merge(p.appVersion().trim(), 1, Integer::sum);
			}
		}
		List<VersionCount> result = new ArrayList<>();
		// 버전 문자열별 한 줄(3.1과 3.1.0은 다른 줄). 높은 버전 먼저, 같게 비교되면 문자열 내림차순.
		byVersion.entrySet().stream()
				.sorted(Map.Entry.<String, Integer>comparingByKey(VersionOrder::compare)
						.thenComparing(Map.Entry.comparingByKey())
						.reversed())
				.forEach(e -> result.add(new VersionCount(e.getKey(), e.getValue())));
		if (unknown > 0) {
			result.add(new VersionCount(null, unknown));
		}
		return result;
	}
}
