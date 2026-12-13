package com.opsassistant.counting;

import static com.opsassistant.counting.CountingFixtures.RANGES;
import static com.opsassistant.counting.CountingFixtures.RULES;
import static com.opsassistant.counting.CountingFixtures.concat;
import static com.opsassistant.counting.CountingFixtures.d;
import static com.opsassistant.counting.CountingFixtures.inquiry;
import static com.opsassistant.counting.CountingFixtures.line;
import static com.opsassistant.counting.CountingFixtures.review;
import static com.opsassistant.counting.CountingFixtures.reviews;
import static com.opsassistant.counting.CountingFixtures.version;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.OutOfRangeReason;
import com.opsassistant.common.type.UpdateStatus;
import com.opsassistant.common.type.Verdict;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class CountCalculatorTests {

	private static final UpdateFact U310 = version("3.1.0", d(11, 17));

	private static List<CountLine> count(UpdateFact u, List<PostFact> issue, List<PostFact> all) {
		return CountCalculator.count(u, issue, all, RANGES, true, RULES);
	}

	@Test
	void c1_countsAreSeparatePerMarket() {
		List<PostFact> jp = reviews("jp", Market.JP, d(11, 20), "3.1.0", 4);
		List<PostFact> kr = reviews("kr", Market.KR, d(11, 20), "3.1.0", 2);
		List<PostFact> issue = concat(jp, kr);
		List<CountLine> lines = count(U310, issue, issue);

		assertThat(lines).extracting(CountLine::market).containsExactly(Market.JP, Market.KR);
		assertThat(line(lines, Market.JP).after().related()).isEqualTo(4);
		assertThat(line(lines, Market.JP).after().total()).isEqualTo(4);
		assertThat(line(lines, Market.KR).after().related()).isEqualTo(2);
		assertThat(line(lines, Market.KR).after().total()).isEqualTo(2);
	}

	@Test
	void c1_marketWithZeroRelatedStillHasLine() {
		List<PostFact> jp = reviews("jp", Market.JP, d(11, 20), "3.1.0", 4);
		List<CountLine> lines = count(U310, jp, jp);

		assertThat(lines).hasSize(2);
		CountLine kr = line(lines, Market.KR);
		assertThat(kr.before().related()).isZero();
		assertThat(kr.after().related()).isZero();
		assertThat(kr.before().total()).isZero();
		assertThat(kr.verdict()).isEqualTo(Verdict.LOW_SAMPLE);
	}

	@Test
	void c1_linesFollowMarketEnumOrderNotRangeOrder() {
		List<MarketRange> reversed = List.of(CountingFixtures.KR_RANGE, CountingFixtures.JP_RANGE);
		List<CountLine> lines = CountCalculator.count(U310, List.of(), List.of(), reversed, true, RULES);
		assertThat(lines).extracting(CountLine::market).containsExactly(Market.JP, Market.KR);
	}

	@Test
	void c2_periodBoundariesInclusive() {
		// D = 11-17. 전: 11-03~11-16, 후: 11-17~11-30. 10-31(D-17)이 아니라 D-15=11-02, D+14=12-01이 경계 밖.
		List<PostFact> issue = List.of(
				review("d-15", Market.JP, d(11, 2), "3.1.0"),
				review("d-14", Market.JP, d(11, 3), "3.1.0"),
				review("d-1", Market.JP, d(11, 16), "3.1.0"),
				review("d", Market.JP, d(11, 17), "3.1.0"),
				review("d+13", Market.JP, d(11, 30), "3.1.0"),
				review("d+14", Market.JP, d(12, 1), "3.1.0"));
		CountLine jp = line(count(U310, issue, issue), Market.JP);

		assertThat(jp.before().related()).isEqualTo(2);
		assertThat(jp.after().related()).isEqualTo(2);
		assertThat(jp.before().total()).isEqualTo(2);
		assertThat(jp.after().total()).isEqualTo(2);
		assertThat(jp.before().from()).isEqualTo(d(11, 3));
		assertThat(jp.before().to()).isEqualTo(d(11, 16));
		assertThat(jp.after().from()).isEqualTo(d(11, 17));
		assertThat(jp.after().to()).isEqualTo(d(11, 30));
	}

	@Test
	void c4_inquiriesNeverInBeforeAfter() {
		List<PostFact> issue = List.of(
				review("r1", Market.JP, d(11, 20), "3.1.0"),
				inquiry("q1", d(11, 20), "3.1.0"),
				inquiry("q2", d(11, 10), "3.0.0"));
		// 분모 쪽 목록에 문의가 섞여 와도 세지 않는다.
		List<CountLine> lines = count(U310, issue, issue);
		CountLine jp = line(lines, Market.JP);
		CountLine kr = line(lines, Market.KR);

		assertThat(jp.after().related()).isEqualTo(1);
		assertThat(jp.after().total()).isEqualTo(1);
		assertThat(jp.before().related()).isZero();
		assertThat(jp.before().total()).isZero();
		assertThat(kr.after().total()).isZero();
		assertThat(kr.before().total()).isZero();
	}

	@Test
	void c5_reviewsOutsideIssueCountInDenominatorOnly() {
		List<PostFact> issue = reviews("in", Market.JP, d(11, 20), "3.1.0", 3);
		List<PostFact> others = reviews("other", Market.JP, d(11, 21), "3.1.0", 7);
		List<PostFact> all = concat(issue, others);

		PeriodCount after = line(count(U310, issue, all), Market.JP).after();
		assertThat(after.related()).isEqualTo(3);
		assertThat(after.total()).isEqualTo(10);
	}

	@Test
	void fr24_case310ShapeJpIsIncreaseKrIsLowSample() {
		List<PostFact> jpIssueAfter = reviews("jp-issue", Market.JP, d(11, 20), "3.1.0", 10);
		List<PostFact> jpOtherAfter = reviews("jp-other", Market.JP, d(11, 22), "3.1.0", 18);
		List<PostFact> jpBefore = reviews("jp-before", Market.JP, d(11, 8), "3.0.0", 23);
		List<PostFact> krIssueAfter = reviews("kr-issue", Market.KR, d(11, 20), "3.1.0", 2);
		List<PostFact> krBefore = reviews("kr-before", Market.KR, d(11, 8), "3.0.0", 4);
		List<PostFact> issue = concat(jpIssueAfter, krIssueAfter);
		List<PostFact> all = concat(jpIssueAfter, jpOtherAfter, jpBefore, krIssueAfter, krBefore);

		List<CountLine> lines = count(U310, issue, all);
		CountLine jp = line(lines, Market.JP);
		CountLine kr = line(lines, Market.KR);

		assertThat(jp.before().related()).isZero();
		assertThat(jp.before().total()).isEqualTo(23);
		assertThat(jp.after().related()).isEqualTo(10);
		assertThat(jp.after().total()).isEqualTo(28);
		assertThat(jp.verdict()).isEqualTo(Verdict.INCREASE);
		assertThat(jp.outOfRangeReason()).isNull();
		assertThat(kr.verdict()).isEqualTo(Verdict.LOW_SAMPLE);
	}

	@Test
	void fr04_320ComparisonIsOutOfRangeCollection() {
		UpdateFact u320 = version("3.2.0", d(11, 26));
		List<CountLine> lines = count(u320, List.of(), List.of());
		assertThat(line(lines, Market.JP).verdict()).isEqualTo(Verdict.OUT_OF_RANGE);
		assertThat(line(lines, Market.JP).outOfRangeReason()).isEqualTo(OutOfRangeReason.COLLECTION);
		assertThat(line(lines, Market.KR).outOfRangeReason()).isEqualTo(OutOfRangeReason.COLLECTION);
	}

	@Test
	void unprocessedAppIsOutOfRangeProcessing() {
		List<CountLine> lines = CountCalculator.count(U310, List.of(), List.of(), RANGES, false, RULES);
		assertThat(line(lines, Market.JP).outOfRangeReason()).isEqualTo(OutOfRangeReason.PROCESSING);
	}

	@Test
	void updateWithoutBaseDateHasNoLines() {
		UpdateFact unknown = version("3.3.0", null);
		assertThat(count(unknown, List.of(), List.of())).isEmpty();
	}

	@Test
	void windowsBeforeAndAfter() {
		LocalDate base = d(11, 17);
		assertThat(Windows.before(base, 14)).isEqualTo(new Period(d(11, 3), d(11, 16)));
		assertThat(Windows.after(base, 14)).isEqualTo(new Period(d(11, 17), d(11, 30)));
		assertThat(Windows.after(base, 14).contains(d(11, 30))).isTrue();
		assertThat(Windows.after(base, 14).contains(d(12, 1))).isFalse();
	}

	// ---- 업데이트 상태 (FR-04) ----

	@Test
	void fr04_310Closed_320Watching_plannedPlanned() {
		UpdateFact planned = new UpdateFact("plan", "예정", com.opsassistant.common.type.UpdateKind.VERSION,
				d(12, 10), true, true);
		assertThat(UpdateStatusCalculator.status(version("3.1.0", d(11, 17)), RULES)).isEqualTo(UpdateStatus.CLOSED);
		assertThat(UpdateStatusCalculator.status(version("3.2.0", d(11, 26)), RULES)).isEqualTo(UpdateStatus.WATCHING);
		assertThat(UpdateStatusCalculator.status(planned, RULES)).isEqualTo(UpdateStatus.PLANNED);
	}

	@Test
	void fr04_noBaseDateIsDateUnknown() {
		assertThat(UpdateStatusCalculator.status(version("x", null), RULES)).isEqualTo(UpdateStatus.DATE_UNKNOWN);
	}

	@Test
	void fr04_statusBoundaries() {
		// 데모 기준일 12-04. 기준일 11-21이면 후 기간 끝이 12-04라 아직 감시 중, 11-20이면 마감.
		assertThat(UpdateStatusCalculator.status(version("a", d(11, 21)), RULES)).isEqualTo(UpdateStatus.WATCHING);
		assertThat(UpdateStatusCalculator.status(version("b", d(11, 20)), RULES)).isEqualTo(UpdateStatus.CLOSED);
		// 기준일이 데모 기준일과 같으면 감시 중, 하루 뒤면 예정.
		assertThat(UpdateStatusCalculator.status(version("c", d(12, 4)), RULES)).isEqualTo(UpdateStatus.WATCHING);
		assertThat(UpdateStatusCalculator.status(version("d", d(12, 5)), RULES)).isEqualTo(UpdateStatus.PLANNED);
	}
}
