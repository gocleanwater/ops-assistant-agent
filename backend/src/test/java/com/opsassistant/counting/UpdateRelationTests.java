package com.opsassistant.counting;

import static com.opsassistant.counting.CountingFixtures.RULES;
import static com.opsassistant.counting.CountingFixtures.d;
import static com.opsassistant.counting.CountingFixtures.inquiry;
import static com.opsassistant.counting.CountingFixtures.review;
import static com.opsassistant.counting.CountingFixtures.update;
import static com.opsassistant.counting.CountingFixtures.version;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.UpdateKind;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class UpdateRelationTests {

	// ---- C-9 기간 겹침 ----

	@Test
	void c9_overlapsListOtherUpdatesInsideWindows() {
		UpdateFact u310 = version("3.1.0", d(11, 17));
		UpdateFact u320 = version("3.2.0", d(11, 26));
		UpdateFact u311 = version("3.1.1", d(11, 23));
		UpdateFact u300 = version("3.0.0", d(11, 4));
		UpdateFact far = version("2.9.0", d(9, 1));
		UpdateFact tooLate = version("3.3.0", d(12, 1));

		List<UpdateFact> overlaps = OverlapFinder.overlaps(u310,
				List.of(u320, far, u310, tooLate, u311, u300), RULES);

		assertThat(overlaps).extracting(UpdateFact::id).containsExactly("3.0.0", "3.1.1", "3.2.0");
	}

	@Test
	void c9_windowEdgesAreInclusive() {
		UpdateFact u = version("3.1.0", d(11, 17));
		UpdateFact first = version("a", d(11, 3));
		UpdateFact last = version("b", d(11, 30));
		UpdateFact beforeFirst = version("c", d(11, 2));
		UpdateFact afterLast = version("d", d(12, 1));

		assertThat(OverlapFinder.overlaps(u, List.of(first, last, beforeFirst, afterLast), RULES))
				.extracting(UpdateFact::id).containsExactly("a", "b");
	}

	@Test
	void c9_sameBaseDateOrderedById() {
		UpdateFact u = version("3.1.0", d(11, 17));
		List<UpdateFact> overlaps = OverlapFinder.overlaps(u,
				List.of(update("z", UpdateKind.EVENT, d(11, 20)), update("a", UpdateKind.VERSION, d(11, 20))), RULES);
		assertThat(overlaps).extracting(UpdateFact::id).containsExactly("a", "z");
	}

	@Test
	void c9_dateUnknownUpdatesExcluded() {
		UpdateFact u = version("3.1.0", d(11, 17));
		assertThat(OverlapFinder.overlaps(u, List.of(version("x", null), version("3.1.1", d(11, 23))), RULES))
				.extracting(UpdateFact::id).containsExactly("3.1.1");
	}

	@Test
	void c9_updateWithoutBaseDateHasNoOverlaps() {
		UpdateFact unknown = version("x", null);
		assertThat(OverlapFinder.overlaps(unknown, List.of(version("3.1.1", d(11, 23))), RULES)).isEmpty();
	}

	// ---- C-10 기준 업데이트 ----

	@Test
	void c10_mostAfterPeriodReviewsWins() {
		UpdateFact a = version("A", d(11, 4)); // 후 11-04~11-17
		UpdateFact b = version("B", d(11, 17)); // 후 11-17~11-30
		List<PostFact> issue = List.of(
				review("r1", Market.JP, d(11, 10), "3.0.0"),
				review("r2", Market.JP, d(11, 11), "3.0.0"),
				review("r3", Market.KR, d(11, 20), "3.1.0"),
				review("r4", Market.JP, d(11, 21), "3.1.0"),
				review("r5", Market.KR, d(11, 22), "3.1.0"));
		assertThat(BaseUpdateSelector.select(issue, List.of(a, b), RULES)).map(UpdateFact::id).contains("B");
	}

	@Test
	void c10_tieGoesToEarlierBaseDate() {
		UpdateFact a = version("A", d(11, 4)); // 후 11-04~11-17
		UpdateFact b = version("B", d(11, 10)); // 후 11-10~11-23
		List<PostFact> issue = List.of(review("r1", Market.JP, d(11, 12), "3.0.0"));
		assertThat(BaseUpdateSelector.select(issue, List.of(b, a), RULES)).map(UpdateFact::id).contains("A");
	}

	@Test
	void c10_tieOnDateGoesToVersionKindThenId() {
		UpdateFact event = update("A-event", UpdateKind.EVENT, d(11, 10));
		UpdateFact versionB = update("B-ver", UpdateKind.VERSION, d(11, 10));
		UpdateFact versionC = update("C-ver", UpdateKind.VERSION, d(11, 10));
		List<PostFact> issue = List.of(review("r1", Market.JP, d(11, 12), "3.0.0"));

		assertThat(BaseUpdateSelector.select(issue, List.of(event, versionC, versionB), RULES))
				.map(UpdateFact::id).contains("B-ver");
		assertThat(BaseUpdateSelector.select(issue, List.of(versionC, event), RULES))
				.map(UpdateFact::id).contains("C-ver");
		// 종류가 같으면 ID 순
		UpdateFact eventZ = update("Z", UpdateKind.EVENT, d(11, 10));
		assertThat(BaseUpdateSelector.select(issue, List.of(eventZ, event), RULES))
				.map(UpdateFact::id).contains("A-event");
	}

	@Test
	void c10_noAfterPeriodReviewFallsBackToNearestEarlierUpdate() {
		UpdateFact old = version("old", d(10, 1));
		UpdateFact near = version("near", d(11, 10));
		UpdateFact later = version("later", d(12, 1));
		// 리뷰 11-30은 near의 후 기간(11-10~11-23) 밖이고 later보다 앞이라 ①이 없다. old, near 중 가장 가까운 near.
		List<PostFact> issue = List.of(review("r1", Market.JP, d(11, 30), "3.1.0"));
		assertThat(BaseUpdateSelector.select(issue, List.of(old, later, near), RULES)).map(UpdateFact::id)
				.contains("near");
	}

	@Test
	void c10_fallbackTieOnBaseDateGoesToVersionKindThenId() {
		UpdateFact event = update("A-event", UpdateKind.EVENT, d(10, 1));
		UpdateFact ver = update("B-ver", UpdateKind.VERSION, d(10, 1));
		List<PostFact> issue = List.of(inquiry("q1", d(12, 1), "3.1.0"));
		assertThat(BaseUpdateSelector.select(issue, List.of(event, ver), RULES)).map(UpdateFact::id)
				.contains("B-ver");
	}

	@Test
	void c10_fallbackUsesEarliestPostAcrossAllChannels() {
		UpdateFact u1 = version("U1", d(10, 1));
		UpdateFact u2 = version("U2", d(11, 20));
		// 가장 이른 글은 문의(10-20). 리뷰(12-30)는 어느 후 기간에도 안 들어간다. 10-20 이하 기준일 중 가까운 U1.
		List<PostFact> issue = List.of(inquiry("q1", d(10, 20), null), review("r1", Market.JP, d(12, 30), "3.1.0"));
		assertThat(BaseUpdateSelector.select(issue, List.of(u1, u2), RULES)).map(UpdateFact::id).contains("U1");
	}

	@Test
	void c10_inquiryOnlyIssueUsesFallback() {
		UpdateFact u1 = version("U1", d(11, 1));
		UpdateFact u2 = version("U2", d(11, 10));
		List<PostFact> issue = List.of(inquiry("q1", d(11, 12), "3.1.0"));
		assertThat(BaseUpdateSelector.select(issue, List.of(u1, u2), RULES)).map(UpdateFact::id).contains("U2");
	}

	@Test
	void c10_emptyIssueHasNoBaseUpdate() {
		assertThat(BaseUpdateSelector.select(List.of(), List.of(version("U1", d(11, 1))), RULES)).isEmpty();
	}

	@Test
	void c10_noEarlierUpdateMeansNoBase() {
		List<PostFact> issue = List.of(review("r1", Market.JP, d(10, 1), "3.0.0"));
		Optional<UpdateFact> base = BaseUpdateSelector.select(issue, List.of(version("U1", d(11, 1))), RULES);
		assertThat(base).isEmpty();
	}

	@Test
	void c10_dateUnknownIsNeverBase() {
		List<PostFact> issue = List.of(review("r1", Market.JP, d(11, 12), "3.1.0"));
		assertThat(BaseUpdateSelector.select(issue, List.of(version("U0", null)), RULES)).isEmpty();
		assertThat(BaseUpdateSelector.select(issue, List.of(version("U0", null), version("U1", d(11, 10))), RULES))
				.map(UpdateFact::id).contains("U1");
	}
}
