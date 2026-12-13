package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.Market;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** 전후 건수 (C-1 ~ C-8). 마켓마다 한 줄, 마켓 enum 선언 순서(JP, KR). */
public final class CountCalculator {

	private CountCalculator() {
	}

	public static List<CountLine> count(UpdateFact update, Collection<PostFact> issuePosts,
			Collection<PostFact> appReviews, List<MarketRange> ranges, boolean appProcessed, CountRules rules) {
		if (update.baseDate() == null) {
			return List.of();
		}
		Period before = Windows.before(update.baseDate(), rules.windowDays());
		Period after = Windows.after(update.baseDate(), rules.windowDays());
		return ranges.stream()
				.sorted(Comparator.comparing(MarketRange::market))
				.map(range -> {
					PeriodCount b = periodCount(range.market(), before, issuePosts, appReviews);
					PeriodCount a = periodCount(range.market(), after, issuePosts, appReviews);
					VerdictResult v = VerdictCalculator.verdict(before, after, b.related(), b.total(),
							a.related(), a.total(), range, appProcessed, rules);
					return new CountLine(range.market(), b, a, v.verdict(), v.reason());
				})
				.toList();
	}

	private static PeriodCount periodCount(Market market, Period period, Collection<PostFact> issuePosts,
			Collection<PostFact> appReviews) {
		List<PostFact> related = issuePosts.stream().filter(p -> isReviewIn(p, market, period)).toList();
		int total = (int) appReviews.stream().filter(p -> isReviewIn(p, market, period)).count();
		int unknown = (int) related.stream().filter(PostFact::versionUnknown).count();
		return new PeriodCount(related.size(), total, unknown, period.from(), period.to());
	}

	private static boolean isReviewIn(PostFact p, Market market, Period period) {
		return p.channel() == Channel.REVIEW && p.market() == market && period.contains(p.postedOn());
	}
}
