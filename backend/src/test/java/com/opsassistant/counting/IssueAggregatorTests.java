package com.opsassistant.counting;

import static com.opsassistant.counting.CountingFixtures.RULES;
import static com.opsassistant.counting.CountingFixtures.d;
import static com.opsassistant.counting.CountingFixtures.inquiry;
import static com.opsassistant.counting.CountingFixtures.line;
import static com.opsassistant.counting.CountingFixtures.review;
import static com.opsassistant.counting.CountingFixtures.reviews;
import static com.opsassistant.counting.CountingFixtures.version;
import static com.opsassistant.counting.SnapshotBuilder.at;
import static com.opsassistant.counting.SnapshotBuilder.noneReview;
import static com.opsassistant.counting.SnapshotBuilder.pendingInquiry;
import static com.opsassistant.counting.SnapshotBuilder.snapshot;
import static com.opsassistant.counting.SnapshotBuilder.toIssue;
import static com.opsassistant.counting.SnapshotBuilder.toOther;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.Urgency;
import java.util.List;
import org.junit.jupiter.api.Test;

class IssueAggregatorTests {

	private static final UpdateFact V310 = version("UPD-3.1.0", d(11, 17));

	/** 이슈 A: JP 후 기간 리뷰 3건, 이슈 B: JP 후 기간 리뷰 1건. 분모 배경: 처리하지 않은 JP 리뷰 전 12건·후 12건. */
	private static SnapshotBuilder twoIssues() {
		return snapshot().update(V310).issue("ISS-A").issue("ISS-B")
				.attachedAll(reviews("A", Market.JP, d(11, 20), "3.1.0", 3), "ISS-A")
				.attachedAll(reviews("B", Market.JP, d(11, 21), "3.1.0", 1), "ISS-B")
				.unprocessedAll(List.of(
						noneReview("N-b1", Market.JP, d(11, 10)), noneReview("N-b2", Market.JP, d(11, 11)),
						noneReview("N-a1", Market.JP, d(11, 25)), noneReview("N-a2", Market.JP, d(11, 26))));
	}

	private static IssueAggregate agg(String issueId, VisibleState st, FixedSnapshot s) {
		return IssueAggregator.aggregate(issueId, st, s, RULES);
	}

	private static VisibleState none(FixedSnapshot s) {
		return VisibleState.of(s, List.of(), List.of(), List.of());
	}

	private static VisibleState moved(FixedSnapshot s, MoveFact... moves) {
		return VisibleState.of(s, List.of(), List.of(moves), List.of());
	}

	@Test
	void fr19_moveReviewChangesNumeratorsNotDenominator() {
		FixedSnapshot s = twoIssues().build();
		CountLine aBefore = line(agg("ISS-A", none(s), s).counts(), Market.JP);
		CountLine bBefore = line(agg("ISS-B", none(s), s).counts(), Market.JP);

		VisibleState st = moved(s, toIssue(1, "A-1", "ISS-A", "ISS-B", at(1)));
		CountLine aAfter = line(agg("ISS-A", st, s).counts(), Market.JP);
		CountLine bAfter = line(agg("ISS-B", st, s).counts(), Market.JP);

		assertThat(aBefore.after().related()).isEqualTo(3);
		assertThat(aAfter.after().related()).isEqualTo(2);
		assertThat(bBefore.after().related()).isEqualTo(1);
		assertThat(bAfter.after().related()).isEqualTo(2);
		assertThat(aAfter.after().total()).isEqualTo(aBefore.after().total()).isEqualTo(6);
		assertThat(bAfter.after().total()).isEqualTo(bBefore.after().total());
		assertThat(aAfter.before().total()).isEqualTo(aBefore.before().total()).isEqualTo(2);
	}

	@Test
	void fr18_holdReviewAndInquiryDenominatorGrowsByReviewOnly() {
		FixedSnapshot without = twoIssues().build();
		PostFact holdReview = review("H-R", Market.JP, d(11, 22), "3.1.0");
		PostFact holdInquiry = inquiry("H-Q", d(11, 22), null);
		FixedSnapshot with = twoIssues().hold(holdReview, Urgency.NORMAL).hold(holdInquiry, Urgency.NORMAL).build();

		CountLine jpWithout = line(agg("ISS-A", none(without), without).counts(), Market.JP);
		CountLine jpWith = line(agg("ISS-A", none(with), with).counts(), Market.JP);

		assertThat(jpWith.after().total()).isEqualTo(jpWithout.after().total() + 1);
		assertThat(jpWith.after().related()).isEqualTo(jpWithout.after().related());
		assertThat(none(with).holdPosts()).extracting(PostFact::id).containsExactlyInAnyOrder("H-R", "H-Q");
	}

	@Test
	void fr18_movingHoldReviewIntoIssueRaisesNumeratorKeepsDenominatorLowersHoldCount() {
		PostFact holdReview = review("H-R", Market.JP, d(11, 22), "3.1.0");
		FixedSnapshot s = twoIssues().hold(holdReview, Urgency.NORMAL).build();
		VisibleState before = none(s);
		VisibleState after = moved(s, toIssue(1, "H-R", null, "ISS-A", at(1)));

		CountLine jpBefore = line(agg("ISS-A", before, s).counts(), Market.JP);
		CountLine jpAfter = line(agg("ISS-A", after, s).counts(), Market.JP);
		assertThat(jpAfter.after().related()).isEqualTo(jpBefore.after().related() + 1);
		assertThat(jpAfter.after().total()).isEqualTo(jpBefore.after().total());
		assertThat(HoldAndUngroupedCounter.holdCounts(before)).isEqualTo(new ChannelCounts(1, 0));
		assertThat(HoldAndUngroupedCounter.holdCounts(after)).isEqualTo(new ChannelCounts(0, 0));
	}

	@Test
	void fr23_attachingInquiryKeepsBeforeAfter() {
		PostFact holdInquiry = inquiry("H-Q", d(11, 22), null);
		FixedSnapshot s = twoIssues().hold(holdInquiry, Urgency.NORMAL).build();
		IssueAggregate before = agg("ISS-A", none(s), s);
		IssueAggregate after = agg("ISS-A", moved(s, toIssue(1, "H-Q", null, "ISS-A", at(1))), s);

		assertThat(after.counts()).isEqualTo(before.counts());
		assertThat(after.channelCounts()).isEqualTo(new ChannelCounts(before.channelCounts().review(),
				before.channelCounts().inquiry() + 1));
	}

	@Test
	void fr20_replayedPendingInquiryAddsOneInquiry() {
		FixedSnapshot s = twoIssues()
				.pending(pendingInquiry("P1", d(11, 25)), PostResult.ATTACHED, "ISS-A", Urgency.LOW).build();
		IssueAggregate before = agg("ISS-A", none(s), s);
		VisibleState replayedTwice = VisibleState.of(s, List.of(new ReplayFact("P1"), new ReplayFact("P1")),
				List.of(), List.of());
		IssueAggregate after = agg("ISS-A", replayedTwice, s);

		assertThat(before.channelCounts().inquiry()).isZero();
		assertThat(after.channelCounts().inquiry()).isEqualTo(1);
		assertThat(after.counts()).isEqualTo(before.counts());
		assertThat(after.postCount()).isEqualTo(before.postCount() + 1);
		assertThat(after.stale()).isFalse();
	}

	@Test
	void fr48_issueUrgencyIsHighestOfVisiblePosts_andDropsWhenHighPostMovedAway() {
		FixedSnapshot s = snapshot().update(V310).issue("ISS-A").issue("ISS-B")
				.attached(review("L1", Market.JP, d(11, 20), "3.1.0"), "ISS-A", Urgency.LOW)
				.attached(review("L2", Market.JP, d(11, 20), "3.1.0"), "ISS-A", Urgency.LOW)
				.attached(review("H1", Market.JP, d(11, 20), "3.1.0"), "ISS-A", Urgency.HIGH)
				.attached(review("B1", Market.JP, d(11, 20), "3.1.0"), "ISS-B", Urgency.LOW)
				.build();
		assertThat(agg("ISS-A", none(s), s).urgency()).isEqualTo(Urgency.HIGH);
		VisibleState st = moved(s, toIssue(1, "H1", "ISS-A", "ISS-B", at(1)));
		assertThat(agg("ISS-A", st, s).urgency()).isEqualTo(Urgency.LOW);
		assertThat(agg("ISS-B", st, s).urgency()).isEqualTo(Urgency.HIGH);
	}

	@Test
	void fr48_emptyIssueHasNullUrgency() {
		FixedSnapshot s = snapshot().update(V310).issue("ISS-A").issue("ISS-B")
				.attached(review("H1", Market.JP, d(11, 20), "3.1.0"), "ISS-A", Urgency.HIGH)
				.attached(review("B1", Market.JP, d(11, 20), "3.1.0"), "ISS-B", Urgency.LOW)
				.build();
		IssueAggregate a = agg("ISS-A", moved(s, toIssue(1, "H1", "ISS-A", "ISS-B", at(1))), s);
		assertThat(a.urgency()).isNull();
		assertThat(a.empty()).isTrue();
	}

	@Test
	void holdCounter_countsHoldPostsByChannel() {
		FixedSnapshot s = snapshot().issue("ISS-A")
				.hold(review("HR1", Market.JP, d(11, 20), "3.1.0"), Urgency.HIGH)
				.hold(review("HR2", Market.KR, d(11, 20), null), null)
				.hold(inquiry("HQ1", d(11, 20), null), Urgency.LOW)
				.notGrouped(review("NG", Market.JP, d(11, 20), "3.1.0"), Urgency.HIGH)
				.build();
		assertThat(HoldAndUngroupedCounter.holdCounts(none(s))).isEqualTo(new ChannelCounts(2, 1));
	}

	@Test
	void fr48_ungroupedHighOnlyHighNotGroupedExcludingUnprocessedAndUnplayedPending() {
		FixedSnapshot s = snapshot().issue("ISS-A")
				.notGrouped(review("NG-H", Market.JP, d(11, 20), "3.1.0"), Urgency.HIGH)
				.notGrouped(review("NG-L", Market.JP, d(11, 20), "3.1.0"), Urgency.LOW)
				.notGrouped(inquiry("NGQ-H", d(11, 20), null), Urgency.HIGH)
				.unprocessed(noneReview("UNP", Market.JP, d(11, 20)))
				.pending(pendingInquiry("P-NG", d(11, 25)), PostResult.NOT_GROUPED, null, Urgency.HIGH)
				.hold(review("HOLD-H", Market.JP, d(11, 20), "3.1.0"), Urgency.HIGH)
				.build();
		VisibleState st = none(s);
		assertThat(HoldAndUngroupedCounter.ungroupedHighCounts(st, s)).isEqualTo(new ChannelCounts(1, 1));
		assertThat(HoldAndUngroupedCounter.ungroupedHighPosts(st, s)).extracting(PostFact::id)
				.containsExactlyInAnyOrder("NG-H", "NGQ-H");

		VisibleState replayed = VisibleState.of(s, List.of(new ReplayFact("P-NG")), List.of(), List.of());
		assertThat(HoldAndUngroupedCounter.ungroupedHighCounts(replayed, s)).isEqualTo(new ChannelCounts(1, 2));
	}

	@Test
	void fr48_closingHighHoldAddsToUngroupedHigh() {
		FixedSnapshot s = snapshot().issue("ISS-A")
				.hold(review("HOLD-H", Market.JP, d(11, 20), "3.1.0"), Urgency.HIGH)
				.build();
		VisibleState other = none(s);
		VisibleState closer = moved(s, toOther(1, "HOLD-H", null, at(1)));
		assertThat(HoldAndUngroupedCounter.ungroupedHighCounts(other, s)).isEqualTo(new ChannelCounts(0, 0));
		assertThat(HoldAndUngroupedCounter.ungroupedHighCounts(closer, s)).isEqualTo(new ChannelCounts(1, 0));
		assertThat(HoldAndUngroupedCounter.holdCounts(closer)).isEqualTo(new ChannelCounts(0, 0));
	}

	@Test
	void missingInfo_followsPostWhenMoved() {
		FixedSnapshot s = twoIssues().rule(InfoKey.DEVICE, Channel.REVIEW, Channel.INQUIRY)
				.check("A-1", InfoKey.DEVICE, InfoStatus.MISSING)
				.check("A-2", InfoKey.DEVICE, InfoStatus.CONFIRMED)
				.check("A-3", InfoKey.DEVICE, InfoStatus.CONFIRMED)
				.check("B-1", InfoKey.DEVICE, InfoStatus.CONFIRMED)
				.build();
		VisibleState st = moved(s, toIssue(1, "A-1", "ISS-A", "ISS-B", at(1)));
		MissingInfo aBefore = agg("ISS-A", none(s), s).missingInfo().getFirst();
		MissingInfo a = agg("ISS-A", st, s).missingInfo().getFirst();
		MissingInfo b = agg("ISS-B", st, s).missingInfo().getFirst();

		assertThat(aBefore.required()).isEqualTo(3);
		assertThat(aBefore.missing()).isEqualTo(1);
		assertThat(a.required()).isEqualTo(2);
		assertThat(a.missing()).isZero();
		assertThat(b.required()).isEqualTo(2);
		assertThat(b.missing()).isEqualTo(1);
		assertThat(b.missingPostIds()).containsExactly("A-1");
	}

	@Test
	void aggregate_issueWithoutBaseUpdateHasEmptyCounts() {
		// 업데이트가 글보다 늦어 후 기간에 든 리뷰도 없고 이전 업데이트도 없다.
		FixedSnapshot s = snapshot().update(version("UPD-later", d(11, 28))).issue("ISS-A")
				.attached(review("A1", Market.JP, d(11, 5), "3.0.0"), "ISS-A").build();
		IssueAggregate a = agg("ISS-A", none(s), s);
		assertThat(a.baseUpdate()).isNull();
		assertThat(a.counts()).isEmpty();
		assertThat(a.overlaps()).isEmpty();
		assertThat(a.postCount()).isEqualTo(1);
	}

	@Test
	void aggregate_hasSyntheticWhenInquiryAttached() {
		FixedSnapshot s = twoIssues().hold(inquiry("H-Q", d(11, 22), null), Urgency.NORMAL).build();
		assertThat(agg("ISS-A", none(s), s).hasSynthetic()).isFalse();
		assertThat(agg("ISS-A", moved(s, toIssue(1, "H-Q", null, "ISS-A", at(1))), s).hasSynthetic()).isTrue();
	}

	@Test
	void aggregate_emptyAfterAllPostsMovedAway() {
		FixedSnapshot s = twoIssues().build();
		VisibleState st = moved(s, toIssue(1, "B-1", "ISS-B", "ISS-A", at(1)));
		IssueAggregate b = agg("ISS-B", st, s);
		assertThat(b.empty()).isTrue();
		assertThat(b.postCount()).isZero();
		assertThat(b.baseUpdate()).isNull();
		assertThat(b.counts()).isEmpty();
		assertThat(b.channelCounts()).isEqualTo(new ChannelCounts(0, 0));
		assertThat(b.affectedVersions()).isEmpty();
		assertThat(b.stale()).isTrue();
	}

	@Test
	void aggregate_basicFields() {
		UpdateFact v311 = version("UPD-3.1.1", d(11, 23));
		FixedSnapshot s = twoIssues().update(v311).build();
		IssueAggregate a = agg("ISS-A", none(s), s);
		assertThat(a.issueId()).isEqualTo("ISS-A");
		assertThat(a.baseUpdate()).isEqualTo(V310);
		assertThat(a.overlaps()).containsExactly(v311);
		assertThat(a.counts()).extracting(CountLine::market).containsExactly(Market.JP, Market.KR);
		assertThat(a.affectedVersions()).containsExactly(new VersionCount("3.1.0", 3));
		assertThat(a.channelCounts()).isEqualTo(new ChannelCounts(3, 0));
		assertThat(a.empty()).isFalse();
		assertThat(a.stale()).isFalse();
	}

	@Test
	void countsFor_keepsGivenBaseUpdate() {
		UpdateFact earlier = version("UPD-3.0.9", d(11, 1));
		FixedSnapshot s = twoIssues().update(earlier).build();
		VisibleState st = none(s);
		assertThat(agg("ISS-A", st, s).baseUpdate()).isEqualTo(V310);

		List<CountLine> fixed = IssueAggregator.countsFor("ISS-A", earlier, st, s, RULES);
		CountLine jp = line(fixed, Market.JP);
		assertThat(jp.after().from()).isEqualTo(d(11, 1));
		assertThat(jp.after().to()).isEqualTo(d(11, 14));
		assertThat(jp.after().related()).isZero();
		assertThat(jp.before().total()).isEqualTo(0);
		assertThat(fixed).isEqualTo(CountCalculator.count(earlier, st.postsOf("ISS-A"),
				s.posts().stream().filter(p -> p.channel() == Channel.REVIEW).toList(), s.ranges(), true, RULES));
		assertThat(IssueAggregator.countsFor("ISS-A", null, st, s, RULES)).isEmpty();
	}
}
