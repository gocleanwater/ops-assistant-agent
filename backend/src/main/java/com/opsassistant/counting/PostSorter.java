package com.opsassistant.counting;

import java.util.Comparator;

/** 글 정렬 (FR-48, ERD 5장). */
public final class PostSorter {

	/** 보류함·묶이지 않은 글 목록: 긴급도 순위 → 날짜 늦은 순 → 글 ID 오름차순. */
	public static final Comparator<PostSortKey> BY_URGENCY_DATE_ID = Comparator
			.comparingInt((PostSortKey k) -> UrgencyRank.rank(k.urgency()))
			.thenComparing(Comparator.comparing(PostSortKey::postedOn).reversed())
			.thenComparing(PostSortKey::postId);

	/** 묶인 글 목록: 날짜 늦은 순 → 글 ID 오름차순. */
	public static final Comparator<PostSortKey> BY_DATE_ID = Comparator
			.comparing(PostSortKey::postedOn).reversed()
			.thenComparing(PostSortKey::postId);

	private PostSorter() {
	}
}
