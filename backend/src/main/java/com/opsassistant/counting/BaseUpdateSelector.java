package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.UpdateKind;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** 이슈의 기준 업데이트 (C-10). */
public final class BaseUpdateSelector {

	/** 같을 때 버전 업데이트가 먼저, 그 다음 업데이트 ID 순. */
	private static final Comparator<UpdateFact> KIND_THEN_ID = Comparator
			.comparing((UpdateFact u) -> u.kind() == UpdateKind.VERSION ? 0 : 1)
			.thenComparing(UpdateFact::id);

	private BaseUpdateSelector() {
	}

	public static Optional<UpdateFact> select(Collection<PostFact> issuePosts, Collection<UpdateFact> sameAppUpdates,
			CountRules rules) {
		if (issuePosts.isEmpty()) {
			return Optional.empty();
		}
		List<UpdateFact> dated = sameAppUpdates.stream().filter(u -> u.baseDate() != null).toList();

		// ① 후 기간에 든 REVIEW(모든 마켓)가 1건 이상이면서 가장 많은 업데이트.
		Comparator<UpdateFact> byAfterCount = Comparator.comparingLong((UpdateFact u) -> afterReviewCount(u, issuePosts, rules))
				.reversed()
				.thenComparing(UpdateFact::baseDate)
				.thenComparing(KIND_THEN_ID);
		Optional<UpdateFact> counted = dated.stream()
				.filter(u -> afterReviewCount(u, issuePosts, rules) >= 1)
				.min(byAfterCount);
		if (counted.isPresent()) {
			return counted;
		}

		// ② 가장 이른 글 날짜 이하의 기준일 중 가장 가까운(가장 늦은) 업데이트.
		LocalDate earliest = issuePosts.stream().map(PostFact::postedOn).min(Comparator.naturalOrder()).orElseThrow();
		Comparator<UpdateFact> nearest = Comparator.comparing(UpdateFact::baseDate).reversed()
				.thenComparing(KIND_THEN_ID);
		return dated.stream()
				.filter(u -> !u.baseDate().isAfter(earliest))
				.min(nearest);
	}

	private static long afterReviewCount(UpdateFact update, Collection<PostFact> issuePosts, CountRules rules) {
		Period after = Windows.after(update.baseDate(), rules.windowDays());
		return issuePosts.stream()
				.filter(p -> p.channel() == Channel.REVIEW && after.contains(p.postedOn()))
				.count();
	}
}
