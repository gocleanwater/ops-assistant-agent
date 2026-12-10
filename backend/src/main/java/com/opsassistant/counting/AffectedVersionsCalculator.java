package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeMap;

/** 영향 버전 (C-3): 이슈에 묶인 REVIEW 전체(모든 마켓, 기간 제한 없음)의 버전별 건수. 버전 미상은 맨 뒤 한 줄. */
public final class AffectedVersionsCalculator {

	private AffectedVersionsCalculator() {
	}

	public static List<VersionCount> of(Collection<PostFact> issuePosts) {
		TreeMap<String, Integer> byVersion = new TreeMap<>(VersionOrder::compare);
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
		// 버전 높은 순
		byVersion.descendingMap().forEach((v, c) -> result.add(new VersionCount(v, c)));
		if (unknown > 0) {
			result.add(new VersionCount(null, unknown));
		}
		return result;
	}
}
