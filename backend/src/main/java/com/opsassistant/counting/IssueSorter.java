package com.opsassistant.counting;

import java.util.Comparator;

/** 이슈 정렬 (FR-48): 긴급도 순위 → 글 수 많은 순 → 이슈 ID 오름차순. */
public final class IssueSorter {

	public static final Comparator<IssueSortKey> COMPARATOR = Comparator
			.comparingInt((IssueSortKey k) -> UrgencyRank.rank(k.urgency()))
			.thenComparing(Comparator.comparingInt(IssueSortKey::postCount).reversed())
			.thenComparing(IssueSortKey::issueId);

	private IssueSorter() {
	}
}
