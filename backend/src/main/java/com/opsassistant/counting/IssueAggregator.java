package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.Urgency;
import java.util.List;
import java.util.Objects;

/** 이슈 하나의 집계를 방문자에게 보이는 소속으로 다시 센다 (기능명세서 4.1). 분모는 그 앱의 모든 REVIEW(C-5). */
public final class IssueAggregator {

	private IssueAggregator() {
	}

	public static IssueAggregate aggregate(String issueId, VisibleState st, FixedSnapshot s, CountRules r) {
		List<PostFact> posts = st.postsOf(issueId);
		UpdateFact base = BaseUpdateSelector.select(posts, s.updates(), r).orElse(null);
		List<CountLine> counts = base == null ? List.of() : count(base, posts, s, r);
		List<UpdateFact> overlaps = base == null ? List.of() : OverlapFinder.overlaps(base, s.updates(), r);
		List<Urgency> urgencies = posts.stream()
				.map(p -> s.judgments().get(p.id()))
				.filter(Objects::nonNull)
				.map(JudgmentFact::urgency)
				.toList();
		return new IssueAggregate(issueId, base, counts, overlaps,
				ChannelCounter.of(posts),
				AffectedVersionsCalculator.of(posts),
				MissingInfoCounter.count(posts, s.requiredInfoRules(), s.infoChecks()),
				UrgencyRank.highest(urgencies),
				posts.size(),
				posts.stream().anyMatch(p -> p.channel() == Channel.INQUIRY),
				posts.isEmpty(),
				st.stale(issueId));
	}

	/** 기준 업데이트를 고정한 채 현재 소속으로 다시 센 전후 건수(준비 카드 currentCounts). null이면 빈 목록. */
	public static List<CountLine> countsFor(String issueId, UpdateFact fixedBaseUpdate, VisibleState st,
			FixedSnapshot s, CountRules r) {
		if (fixedBaseUpdate == null) {
			return List.of();
		}
		return count(fixedBaseUpdate, st.postsOf(issueId), s, r);
	}

	private static List<CountLine> count(UpdateFact base, List<PostFact> posts, FixedSnapshot s, CountRules r) {
		List<PostFact> appReviews = s.posts().stream().filter(p -> p.channel() == Channel.REVIEW).toList();
		return CountCalculator.count(base, posts, appReviews, s.ranges(), s.appProcessed(), r);
	}
}
