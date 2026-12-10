package com.opsassistant.counting;

import static com.opsassistant.counting.CountingFixtures.d;
import static com.opsassistant.counting.CountingFixtures.inquiry;
import static com.opsassistant.counting.CountingFixtures.review;
import static com.opsassistant.counting.SnapshotBuilder.at;
import static com.opsassistant.counting.SnapshotBuilder.pendingInquiry;
import static com.opsassistant.counting.SnapshotBuilder.snapshot;
import static com.opsassistant.counting.SnapshotBuilder.toIssue;
import static com.opsassistant.counting.SnapshotBuilder.toOther;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.Urgency;
import java.util.List;
import org.junit.jupiter.api.Test;

class VisibleStateTests {

	private static final PostFact A1 = review("A1", Market.JP, d(11, 20), "3.1.0");
	private static final PostFact A2 = review("A2", Market.JP, d(11, 21), "3.1.0");
	private static final PostFact B1 = review("B1", Market.KR, d(11, 20), "3.1.0");
	private static final PostFact H1 = review("H1", Market.JP, d(11, 22), "3.1.0");
	private static final PostFact P1 = pendingInquiry("P1", d(11, 25));
	private static final PostFact P2 = pendingInquiry("P2", d(11, 26));

	private static FixedSnapshot base() {
		return snapshot().issue("ISS-A").issue("ISS-B").pendingIssue("ISS-P")
				.attached(A1, "ISS-A").attached(A2, "ISS-A").attached(B1, "ISS-B")
				.hold(H1, Urgency.HIGH)
				.pending(P1, PostResult.ATTACHED, "ISS-A", Urgency.LOW)
				.pending(P2, PostResult.NEW_ISSUE, "ISS-P", Urgency.HIGH)
				.build();
	}

	private static List<String> ids(List<PostFact> posts) {
		return posts.stream().map(PostFact::id).toList();
	}

	private static VisibleState state(List<ReplayFact> replays, List<MoveFact> moves) {
		return VisibleState.of(base(), replays, moves, List.of());
	}

	@Test
	void visibleState_initialMembershipOnly() {
		VisibleState st = state(List.of(), List.of());
		assertThat(ids(st.postsOf("ISS-A"))).containsExactlyInAnyOrder("A1", "A2");
		assertThat(ids(st.postsOf("ISS-B"))).containsExactly("B1");
		PostState a1 = st.stateOf("A1").orElseThrow();
		assertThat(a1).isEqualTo(new PostState("A1", PostResult.ATTACHED, "ISS-A", null, false));
		assertThat(st.stateOf("H1").orElseThrow().result()).isEqualTo(PostResult.HOLD);
	}

	@Test
	void visibleState_postWithoutJudgmentIsUnprocessed() {
		PostFact none = SnapshotBuilder.noneReview("N1", Market.KR, d(11, 20));
		FixedSnapshot s = snapshot().issue("ISS-A").unprocessed(none).build();
		VisibleState st = VisibleState.of(s, List.of(), List.of(), List.of());
		assertThat(st.stateOf("N1").orElseThrow())
				.isEqualTo(new PostState("N1", PostResult.UNPROCESSED, null, null, false));
		assertThat(st.holdPosts()).isEmpty();
		assertThat(st.notGroupedPosts()).isEmpty();
	}

	@Test
	void visibleState_pendingPostInvisibleUntilReplayed() {
		VisibleState st = state(List.of(), List.of());
		assertThat(st.stateOf("P1")).isEmpty();
		assertThat(ids(st.postsOf("ISS-A"))).doesNotContain("P1");
	}

	@Test
	void visibleState_replayAddsPostToJudgedIssue() {
		VisibleState st = state(List.of(new ReplayFact("P1"), new ReplayFact("P1")), List.of());
		assertThat(st.stateOf("P1").orElseThrow())
				.isEqualTo(new PostState("P1", PostResult.ATTACHED, "ISS-A", null, false));
		assertThat(ids(st.postsOf("ISS-A"))).containsExactlyInAnyOrder("A1", "A2", "P1");
	}

	@Test
	void visibleState_lastMoveWins() {
		VisibleState st = state(List.of(), List.of(
				toIssue(2, "A1", "ISS-B", "ISS-A", at(5)),
				toIssue(1, "A1", "ISS-A", "ISS-B", at(1))));
		assertThat(st.stateOf("A1").orElseThrow())
				.isEqualTo(new PostState("A1", PostResult.ATTACHED, "ISS-A", null, true));
	}

	@Test
	void visibleState_sameTimeMovesBrokenByLargerId() {
		VisibleState st = state(List.of(), List.of(
				toIssue(7, "A1", "ISS-A", "ISS-B", at(3)),
				toOther(5, "A1", "ISS-A", at(3))));
		assertThat(st.stateOf("A1").orElseThrow().issueId()).isEqualTo("ISS-B");
		assertThat(ids(st.postsOf("ISS-B"))).containsExactlyInAnyOrder("B1", "A1");
	}

	@Test
	void visibleState_moveToOtherBecomesNotGrouped() {
		VisibleState st = state(List.of(), List.of(toOther(1, "A1", "ISS-A", at(1))));
		assertThat(st.stateOf("A1").orElseThrow())
				.isEqualTo(new PostState("A1", PostResult.NOT_GROUPED, null, null, true));
		assertThat(ids(st.notGroupedPosts())).containsExactly("A1");
		assertThat(ids(st.postsOf("ISS-A"))).containsExactly("A2");
	}

	@Test
	void visibleState_holdMovedToIssueBecomesAttached() {
		VisibleState st = state(List.of(), List.of(toIssue(1, "H1", null, "ISS-B", at(1))));
		assertThat(st.stateOf("H1").orElseThrow())
				.isEqualTo(new PostState("H1", PostResult.ATTACHED, "ISS-B", null, true));
		assertThat(st.holdPosts()).isEmpty();
	}

	@Test
	void visibleState_moveOfUnplayedPendingPostIgnored() {
		VisibleState st = state(List.of(), List.of(toIssue(1, "P1", "ISS-A", "ISS-B", at(1))));
		assertThat(st.stateOf("P1")).isEmpty();
		assertThat(ids(st.postsOf("ISS-B"))).containsExactly("B1");
	}

	@Test
	void visibleState_pendingReplayIssueVisibleOnlyAfterReplay() {
		VisibleState before = state(List.of(), List.of());
		assertThat(before.isIssueVisible("ISS-P")).isFalse();
		assertThat(before.visibleIssues()).extracting(IssueFact::id).containsExactly("ISS-A", "ISS-B");

		VisibleState onlyP1 = state(List.of(new ReplayFact("P1")), List.of());
		assertThat(onlyP1.isIssueVisible("ISS-P")).isFalse();

		VisibleState after = state(List.of(new ReplayFact("P2")), List.of());
		assertThat(after.isIssueVisible("ISS-P")).isTrue();
		assertThat(ids(after.postsOf("ISS-P"))).containsExactly("P2");
		assertThat(after.stateOf("P2").orElseThrow().result()).isEqualTo(PostResult.NEW_ISSUE);
	}

	@Test
	void visibleState_visitorIssueVisibleOnlyWhenPassedIn() {
		IssueFact mine = new IssueFact("ISS-V-1", IssueOrigin.VISITOR, "v1", "내 이슈");
		MoveFact move = toIssue(1, "A1", "ISS-A", "ISS-V-1", at(1));

		VisibleState withIssue = VisibleState.of(base(), List.of(), List.of(move), List.of(mine));
		assertThat(withIssue.isIssueVisible("ISS-V-1")).isTrue();
		assertThat(withIssue.visibleIssues()).extracting(IssueFact::id).contains("ISS-V-1");
		assertThat(ids(withIssue.postsOf("ISS-V-1"))).containsExactly("A1");

		VisibleState without = VisibleState.of(base(), List.of(), List.of(), List.of());
		assertThat(without.isIssueVisible("ISS-V-1")).isFalse();
	}

	@Test
	void basisState_ignoresReplaysAndMovesAndHidesPendingReplayIssues() {
		VisibleState st = VisibleState.basis(base());
		assertThat(st.stateOf("P1")).isEmpty();
		assertThat(st.stateOf("P2")).isEmpty();
		assertThat(st.isIssueVisible("ISS-P")).isFalse();
		assertThat(st.visibleIssues()).extracting(IssueFact::id).containsExactly("ISS-A", "ISS-B");
		assertThat(ids(st.postsOf("ISS-A"))).containsExactlyInAnyOrder("A1", "A2");
		assertThat(st.stateOf("A1").orElseThrow().moved()).isFalse();
		assertThat(ids(st.holdPosts())).containsExactly("H1");
	}

	@Test
	void stale_falseAfterMovingPostAwayAndBack() {
		VisibleState st = state(List.of(), List.of(
				toIssue(1, "A1", "ISS-A", "ISS-B", at(1)),
				toIssue(2, "A1", "ISS-B", "ISS-A", at(2))));
		assertThat(st.stale("ISS-A")).isFalse();
		assertThat(st.stale("ISS-B")).isFalse();
		assertThat(st.stateOf("A1").orElseThrow().moved()).isTrue();
	}

	@Test
	void stale_trueWhenSetDiffers() {
		VisibleState st = state(List.of(), List.of(toIssue(1, "H1", null, "ISS-A", at(1))));
		assertThat(st.stale("ISS-A")).isTrue();
		assertThat(st.stale("ISS-B")).isFalse();
	}

	@Test
	void stale_replayAloneIsNotStale() {
		VisibleState st = state(List.of(new ReplayFact("P1"), new ReplayFact("P2")), List.of());
		assertThat(st.stale("ISS-A")).isFalse();
		assertThat(st.stale("ISS-P")).isFalse();
	}

	@Test
	void stale_bothIssuesStaleAfterMove() {
		VisibleState st = state(List.of(), List.of(toIssue(1, "A1", "ISS-A", "ISS-B", at(1))));
		assertThat(st.stale("ISS-A")).isTrue();
		assertThat(st.stale("ISS-B")).isTrue();
	}

	@Test
	void stale_visitorIssueIsNeverStale() {
		IssueFact mine = new IssueFact("ISS-V-1", IssueOrigin.VISITOR, "v1", "내 이슈");
		VisibleState st = VisibleState.of(base(), List.of(),
				List.of(toIssue(1, "A1", "ISS-A", "ISS-V-1", at(1))), List.of(mine));
		assertThat(st.stale("ISS-V-1")).isFalse();
	}

	@Test
	void inquiryHelperStillInitial() {
		// 초기 문의는 보이는 글이다(재생 대기 글과 구분).
		PostFact q = inquiry("Q1", d(11, 20), null);
		FixedSnapshot s = snapshot().issue("ISS-A").attached(q, "ISS-A").build();
		assertThat(VisibleState.basis(s).stateOf("Q1")).isPresent();
	}
}
