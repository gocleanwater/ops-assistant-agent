package com.opsassistant.counting;

import static com.opsassistant.counting.CountingFixtures.RANGES;
import static com.opsassistant.counting.CountingFixtures.RULES;
import static com.opsassistant.counting.CountingFixtures.d;
import static com.opsassistant.counting.CountingFixtures.inquiry;
import static com.opsassistant.counting.CountingFixtures.line;
import static com.opsassistant.counting.CountingFixtures.review;
import static com.opsassistant.counting.CountingFixtures.version;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.Urgency;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class SummaryAndSortingTests {

	@Test
	void fr23_versionUnknownCountedByDateAndListedSeparately() {
		PostFact jpAfterUnknown = review("jp-unknown", Market.JP, d(11, 20), null);
		PostFact krBeforeUnknown = review("kr-unknown", Market.KR, d(11, 10), "  ");
		PostFact outside = review("old", Market.JP, d(8, 1), "3.0.0");
		List<PostFact> issue = List.of(jpAfterUnknown, krBeforeUnknown, outside);
		List<CountLine> lines = CountCalculator.count(version("3.1.0", d(11, 17)), issue, issue, RANGES, true, RULES);

		CountLine jp = line(lines, Market.JP);
		CountLine kr = line(lines, Market.KR);
		assertThat(jp.after().versionUnknown()).isEqualTo(1);
		assertThat(jp.after().related()).isEqualTo(1);
		assertThat(jp.before().versionUnknown()).isZero();
		assertThat(kr.before().versionUnknown()).isEqualTo(1);
		assertThat(kr.before().related()).isEqualTo(1);
		assertThat(kr.after().versionUnknown()).isZero();

		List<VersionCount> versions = AffectedVersionsCalculator.of(issue);
		assertThat(versions).containsExactly(new VersionCount("3.0.0", 1), new VersionCount(null, 2));
		assertThat(versions.stream().mapToInt(VersionCount::count).sum()).isEqualTo(3);
	}

	@Test
	void versionOrder_numericNotLexical() {
		assertThat(VersionOrder.compare("2.40.1", "2.93.0")).isNegative();
		assertThat(VersionOrder.compare("2.93.0", "3.1.0")).isNegative();
		assertThat(VersionOrder.compare("3.1.0", "3.1.1")).isNegative();
		assertThat(VersionOrder.compare("3.1.1", "3.10.0")).isNegative();
		assertThat(VersionOrder.compare("3.10.0", "3.9.0")).isPositive();
		assertThat(VersionOrder.compare("3.1.0", "3.1.0")).isZero();
		// 조각 수가 다르면 없는 조각은 0
		assertThat(VersionOrder.compare("3.1", "3.1.0")).isZero();
		assertThat(VersionOrder.compare("3.1", "3.1.1")).isNegative();
		// 숫자가 아닌 조각은 문자열 비교
		assertThat(VersionOrder.compare("3.1.0-a", "3.1.0-b")).isNegative();
		assertThat(VersionOrder.compare("3.1.0-b", "3.1.0-a")).isPositive();
	}

	@Test
	void affectedVersions_highestFirstUnknownLast() {
		List<PostFact> issue = List.of(
				review("a", Market.JP, d(11, 1), "2.93.0"),
				review("b", Market.JP, d(11, 2), "3.10.0"),
				review("c", Market.KR, d(11, 3), "3.1.0"),
				review("d", Market.KR, d(11, 4), ""),
				review("e", Market.JP, d(11, 5), "3.1.0"),
				review("f", Market.JP, d(1, 5), "2.40.1"),
				inquiry("q", d(11, 6), "9.9.9"));

		assertThat(AffectedVersionsCalculator.of(issue)).containsExactly(
				new VersionCount("3.10.0", 1), new VersionCount("3.1.0", 2), new VersionCount("2.93.0", 1),
				new VersionCount("2.40.1", 1), new VersionCount(null, 1));
	}

	@Test
	void affectedVersions_distinctStringsStayDistinctRows() {
		PostFact a = review("a", Market.JP, d(11, 1), "3.1");
		PostFact b = review("b", Market.JP, d(11, 2), "3.1");
		PostFact c = review("c", Market.KR, d(11, 3), "3.1.0");
		List<VersionCount> expected = List.of(new VersionCount("3.1.0", 1), new VersionCount("3.1", 2));
		assertThat(AffectedVersionsCalculator.of(List.of(a, b, c))).containsExactlyElementsOf(expected);
		assertThat(AffectedVersionsCalculator.of(List.of(c, a, b))).containsExactlyElementsOf(expected);
	}

	@Test
	void affectedVersions_noUnknownLineWhenZero() {
		assertThat(AffectedVersionsCalculator.of(List.of(review("a", Market.JP, d(11, 1), "3.1.0"))))
				.containsExactly(new VersionCount("3.1.0", 1));
		assertThat(AffectedVersionsCalculator.of(List.of())).isEmpty();
	}

	@Test
	void channelCounts_reviewAndInquiry() {
		List<PostFact> issue = List.of(
				review("a", Market.JP, d(11, 1), "3.1.0"),
				review("b", Market.KR, d(11, 1), "3.1.0"),
				inquiry("q1", d(11, 2), "3.1.0"));
		assertThat(ChannelCounter.of(issue)).isEqualTo(new ChannelCounts(2, 1));
		assertThat(ChannelCounter.of(List.of())).isEqualTo(new ChannelCounts(0, 0));
	}

	// ---- FR-48 긴급도 ----

	@Test
	void fr48_issueUrgencyIsHighestOfPosts() {
		assertThat(UrgencyRank.highest(List.of(Urgency.LOW, Urgency.LOW, Urgency.HIGH))).isEqualTo(Urgency.HIGH);
		assertThat(UrgencyRank.highest(Arrays.asList(Urgency.LOW, null, Urgency.NORMAL))).isEqualTo(Urgency.NORMAL);
		assertThat(UrgencyRank.highest(List.of(Urgency.LOW))).isEqualTo(Urgency.LOW);
	}

	@Test
	void fr48_noUrgencyValuesGivesNull() {
		assertThat(UrgencyRank.highest(List.of())).isNull();
		assertThat(UrgencyRank.highest(Arrays.asList(null, null))).isNull();
	}

	@Test
	void fr48_nullUrgencySortsLast() {
		assertThat(UrgencyRank.rank(Urgency.HIGH)).isEqualTo(0);
		assertThat(UrgencyRank.rank(Urgency.NORMAL)).isEqualTo(1);
		assertThat(UrgencyRank.rank(Urgency.LOW)).isEqualTo(2);
		assertThat(UrgencyRank.rank(null)).isEqualTo(3);
	}

	@Test
	void fr48_issuesSortedByUrgencyThenPostCountThenId() {
		List<IssueSortKey> issues = new ArrayList<>(List.of(
				new IssueSortKey("i-null", null, 99),
				new IssueSortKey("i-low", Urgency.LOW, 50),
				new IssueSortKey("i-normal-b", Urgency.NORMAL, 3),
				new IssueSortKey("i-normal-a", Urgency.NORMAL, 3),
				new IssueSortKey("i-normal-many", Urgency.NORMAL, 8),
				new IssueSortKey("i-high-few", Urgency.HIGH, 1)));
		Collections.shuffle(issues);
		issues.sort(IssueSorter.COMPARATOR);
		assertThat(issues).extracting(IssueSortKey::issueId).containsExactly(
				"i-high-few", "i-normal-many", "i-normal-a", "i-normal-b", "i-low", "i-null");
	}

	@Test
	void fr48_holdsSortedByUrgencyThenDateDescThenId() {
		List<PostSortKey> posts = new ArrayList<>(List.of(
				new PostSortKey("p-null", null, d(12, 1)),
				new PostSortKey("p-low", Urgency.LOW, d(12, 1)),
				new PostSortKey("p-high-old", Urgency.HIGH, d(11, 1)),
				new PostSortKey("p-high-new-b", Urgency.HIGH, d(11, 20)),
				new PostSortKey("p-high-new-a", Urgency.HIGH, d(11, 20)),
				new PostSortKey("p-normal", Urgency.NORMAL, d(11, 5))));
		Collections.shuffle(posts);
		posts.sort(PostSorter.BY_URGENCY_DATE_ID);
		assertThat(posts).extracting(PostSortKey::postId).containsExactly(
				"p-high-new-a", "p-high-new-b", "p-high-old", "p-normal", "p-low", "p-null");
	}

	@Test
	void postsSortedByDateDescThenId() {
		List<PostSortKey> posts = new ArrayList<>(List.of(
				new PostSortKey("b", Urgency.LOW, d(11, 20)),
				new PostSortKey("a", Urgency.HIGH, d(11, 20)),
				new PostSortKey("c", null, d(11, 25)),
				new PostSortKey("d", Urgency.HIGH, d(11, 1))));
		Collections.shuffle(posts);
		posts.sort(PostSorter.BY_DATE_ID);
		assertThat(posts).extracting(PostSortKey::postId).containsExactly("c", "a", "b", "d");
	}
}
