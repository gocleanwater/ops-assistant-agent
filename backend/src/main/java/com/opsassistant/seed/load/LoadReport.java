package com.opsassistant.seed.load;

import com.opsassistant.common.type.Market;
import java.time.LocalDate;
import java.util.List;

/** 적재 결과. 건수와 날짜만 담는다(본문·원본 리뷰 ID 없음). */
public record LoadReport(
		List<Combination> combinations,
		int skippedUnmappedRows,
		int droppedOutsideDemoPeriod,
		int reviewsLoaded,
		int inquiriesLoaded,
		int versionUpdates,
		int lowerVersionsExcluded,
		int plannedUpdates,
		int changeItems,
		int clauses,
		int exportedPosts) {

	/** (CSV 앱, 언어) 조합별 원본 수집 결과. */
	public record Combination(String csvApp, String lang, String packageId, Market market, int collected,
			boolean capReached, LocalDate firstReviewOn, LocalDate rangeStart, LocalDate rangeEnd) {
	}

	LoadReport withExportedPosts(int exported) {
		return new LoadReport(combinations, skippedUnmappedRows, droppedOutsideDemoPeriod, reviewsLoaded,
				inquiriesLoaded, versionUpdates, lowerVersionsExcluded, plannedUpdates, changeItems, clauses, exported);
	}
}
