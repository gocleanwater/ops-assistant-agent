package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.UpdateKind;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 계산기 테스트가 함께 쓰는 입력 만들기 도구. */
final class CountingFixtures {

	static final CountRules RULES = new CountRules(14, 10, 3, 10,
			LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 4));

	static final LocalDate COLLECTION_END = LocalDate.of(2026, 12, 3);
	static final MarketRange JP_RANGE = new MarketRange(Market.JP, LocalDate.of(2026, 3, 30), COLLECTION_END);
	static final MarketRange KR_RANGE = new MarketRange(Market.KR, LocalDate.of(2025, 12, 4), COLLECTION_END);
	static final List<MarketRange> RANGES = List.of(JP_RANGE, KR_RANGE);

	private CountingFixtures() {
	}

	static LocalDate d(int month, int day) {
		return LocalDate.of(2026, month, day);
	}

	static PostFact review(String id, Market market, LocalDate date, String version) {
		return new PostFact(id, Channel.REVIEW, market, market == Market.JP ? "ja" : "ko", date, version,
				SeedRole.INITIAL);
	}

	static PostFact inquiry(String id, LocalDate date, String version) {
		return new PostFact(id, Channel.INQUIRY, null, "ko", date, version, SeedRole.INITIAL);
	}

	static UpdateFact update(String id, UpdateKind kind, LocalDate baseDate) {
		return new UpdateFact(id, id, kind, baseDate, true, false);
	}

	static UpdateFact version(String id, LocalDate baseDate) {
		return update(id, UpdateKind.VERSION, baseDate);
	}

	/** 같은 마켓·날짜에 n건의 리뷰를 만든다. ID는 prefix-1 ... prefix-n. */
	static List<PostFact> reviews(String prefix, Market market, LocalDate date, String version, int n) {
		List<PostFact> list = new ArrayList<>();
		for (int i = 1; i <= n; i++) {
			list.add(review(prefix + "-" + i, market, date, version));
		}
		return list;
	}

	@SafeVarargs
	static List<PostFact> concat(List<PostFact>... lists) {
		List<PostFact> all = new ArrayList<>();
		for (List<PostFact> l : lists) {
			all.addAll(l);
		}
		return all;
	}

	static CountLine line(List<CountLine> lines, Market market) {
		return lines.stream().filter(l -> l.market() == market).findFirst().orElseThrow();
	}
}
