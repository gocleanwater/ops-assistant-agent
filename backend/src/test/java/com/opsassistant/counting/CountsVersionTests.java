package com.opsassistant.counting;

import static com.opsassistant.counting.CountingFixtures.RULES;
import static com.opsassistant.counting.CountingFixtures.d;
import static com.opsassistant.counting.CountingFixtures.review;
import static com.opsassistant.counting.CountingFixtures.reviews;
import static com.opsassistant.counting.CountingFixtures.version;
import static com.opsassistant.counting.SnapshotBuilder.at;
import static com.opsassistant.counting.SnapshotBuilder.snapshot;
import static com.opsassistant.counting.SnapshotBuilder.toIssue;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.Urgency;
import java.util.List;
import org.junit.jupiter.api.Test;

class CountsVersionTests {

	private static FixedSnapshot snap() {
		return snapshot().update(version("UPD-3.1.0", d(11, 17))).issue("ISS-A").issue("ISS-B")
				.attachedAll(reviews("A", Market.JP, d(11, 20), "3.1.0", 3), "ISS-A")
				.attached(review("A-x", Market.KR, d(11, 21), null), "ISS-A", Urgency.HIGH)
				.attachedAll(reviews("B", Market.JP, d(11, 21), "3.1.1", 2), "ISS-B")
				.rule(InfoKey.DEVICE, Channel.REVIEW)
				.build();
	}

	private static String hash(VisibleState st, FixedSnapshot s, String issueId) {
		return CountsVersion.of(IssueAggregator.aggregate(issueId, st, s, RULES));
	}

	@Test
	void countsVersion_sameAggregateSameHash() {
		FixedSnapshot s = snap();
		String first = hash(VisibleState.basis(s), s, "ISS-A");
		String second = hash(VisibleState.of(snap(), List.of(), List.of(), List.of()), snap(), "ISS-A");
		assertThat(first).isEqualTo(second);
		assertThat(first).isNotEqualTo(hash(VisibleState.basis(s), s, "ISS-B"));
	}

	@Test
	void countsVersion_changesWhenMembershipChanges() {
		FixedSnapshot s = snap();
		VisibleState moved = VisibleState.of(s, List.of(), List.of(toIssue(1, "A-1", "ISS-A", "ISS-B", at(1))),
				List.of());
		assertThat(hash(moved, s, "ISS-A")).isNotEqualTo(hash(VisibleState.basis(s), s, "ISS-A"));
		assertThat(hash(moved, s, "ISS-B")).isNotEqualTo(hash(VisibleState.basis(s), s, "ISS-B"));
	}

	@Test
	void countsVersion_returnsToOriginalAfterMoveBack() {
		FixedSnapshot s = snap();
		VisibleState back = VisibleState.of(s, List.of(), List.of(
				toIssue(1, "A-1", "ISS-A", "ISS-B", at(1)),
				toIssue(2, "A-1", "ISS-B", "ISS-A", at(2))), List.of());
		assertThat(hash(back, s, "ISS-A")).isEqualTo(hash(VisibleState.basis(s), s, "ISS-A"));
	}

	@Test
	void countsVersion_ignoresUrgencyAndStale() {
		IssueAggregate a = IssueAggregator.aggregate("ISS-A", VisibleState.basis(snap()), snap(), RULES);
		IssueAggregate changed = new IssueAggregate(a.issueId(), a.baseUpdate(), a.counts(), a.overlaps(),
				a.channelCounts(), a.affectedVersions(), a.missingInfo(), Urgency.LOW, a.postCount(),
				a.hasSynthetic(), a.empty(), !a.stale());
		assertThat(CountsVersion.of(changed)).isEqualTo(CountsVersion.of(a));
	}

	@Test
	void countsVersion_changesWithAffectedVersionsAndMissingInfo() {
		IssueAggregate a = IssueAggregator.aggregate("ISS-A", VisibleState.basis(snap()), snap(), RULES);
		IssueAggregate otherVersions = new IssueAggregate(a.issueId(), a.baseUpdate(), a.counts(), a.overlaps(),
				a.channelCounts(), List.of(new VersionCount("3.1.0", 4)), a.missingInfo(), a.urgency(),
				a.postCount(), a.hasSynthetic(), a.empty(), a.stale());
		MissingInfo m = a.missingInfo().getFirst();
		IssueAggregate otherMissing = new IssueAggregate(a.issueId(), a.baseUpdate(), a.counts(), a.overlaps(),
				a.channelCounts(), a.affectedVersions(),
				List.of(new MissingInfo(m.infoKey(), m.label(), m.clauseId(), m.required(), m.missing() - 1,
						m.missingPostIds())),
				a.urgency(), a.postCount(), a.hasSynthetic(), a.empty(), a.stale());
		assertThat(CountsVersion.of(otherVersions)).isNotEqualTo(CountsVersion.of(a));
		assertThat(CountsVersion.of(otherMissing)).isNotEqualTo(CountsVersion.of(a));
	}

	@Test
	void countsVersion_is64HexChars() {
		FixedSnapshot s = snap();
		assertThat(hash(VisibleState.basis(s), s, "ISS-A")).matches("[0-9a-f]{64}");
		IssueAggregate empty = IssueAggregator.aggregate("ISS-NONE", VisibleState.basis(s), s, RULES);
		assertThat(CountsVersion.of(empty)).matches("[0-9a-f]{64}");
	}
}
