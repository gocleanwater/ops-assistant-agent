package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.MoveState;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 고정 데이터 스냅샷을 짧게 만드는 테스트 도구. */
final class SnapshotBuilder {

	private final List<PostFact> posts = new ArrayList<>();
	private final Map<String, JudgmentFact> judgments = new LinkedHashMap<>();
	private final Map<String, String> membership = new LinkedHashMap<>();
	private final List<IssueFact> issues = new ArrayList<>();
	private final List<UpdateFact> updates = new ArrayList<>();
	private final List<InfoCheckFact> checks = new ArrayList<>();
	private final List<RequiredInfoRule> rules = new ArrayList<>();

	static SnapshotBuilder snapshot() {
		return new SnapshotBuilder();
	}

	static PostFact pendingInquiry(String id, LocalDate date) {
		return new PostFact(id, Channel.INQUIRY, null, "ko", date, null, SeedRole.PENDING);
	}

	static PostFact noneReview(String id, Market market, LocalDate date) {
		return new PostFact(id, Channel.REVIEW, market, market == Market.JP ? "ja" : "ko", date, "3.1.0",
				SeedRole.NONE);
	}

	static MoveFact toIssue(long id, String postId, String from, String to, Instant at) {
		return new MoveFact(id, postId, from, to, MoveState.ISSUE, at);
	}

	static MoveFact toOther(long id, String postId, String from, Instant at) {
		return new MoveFact(id, postId, from, null, MoveState.OTHER, at);
	}

	static Instant at(int minute) {
		return Instant.parse("2026-12-10T00:00:00Z").plusSeconds(60L * minute);
	}

	SnapshotBuilder issue(String id) {
		issues.add(new IssueFact(id, IssueOrigin.FIXED, null, id));
		return this;
	}

	SnapshotBuilder pendingIssue(String id) {
		issues.add(new IssueFact(id, IssueOrigin.PENDING_REPLAY, null, id));
		return this;
	}

	SnapshotBuilder update(UpdateFact u) {
		updates.add(u);
		return this;
	}

	SnapshotBuilder attached(PostFact p, String issueId, Urgency urgency) {
		posts.add(p);
		judgments.put(p.id(), new JudgmentFact(p.id(), PostResult.ATTACHED, null, issueId, TypeLabel.BUG, urgency));
		membership.put(p.id(), issueId);
		return this;
	}

	SnapshotBuilder attached(PostFact p, String issueId) {
		return attached(p, issueId, Urgency.NORMAL);
	}

	SnapshotBuilder attachedAll(List<PostFact> ps, String issueId) {
		ps.forEach(p -> attached(p, issueId));
		return this;
	}

	SnapshotBuilder hold(PostFact p, Urgency urgency) {
		posts.add(p);
		judgments.put(p.id(), new JudgmentFact(p.id(), PostResult.HOLD, HoldReason.STAGE_UNKNOWN, null,
				TypeLabel.BUG, urgency));
		return this;
	}

	SnapshotBuilder notGrouped(PostFact p, Urgency urgency) {
		posts.add(p);
		judgments.put(p.id(), new JudgmentFact(p.id(), PostResult.NOT_GROUPED, null, null, TypeLabel.OTHER, urgency));
		return this;
	}

	SnapshotBuilder unprocessed(PostFact p) {
		posts.add(p);
		return this;
	}

	SnapshotBuilder unprocessedAll(List<PostFact> ps) {
		posts.addAll(ps);
		return this;
	}

	/** 재생 대기 글. 판정은 재생했을 때의 결과다. 소속(issue_membership)에는 넣지 않는다. */
	SnapshotBuilder pending(PostFact p, PostResult result, String issueId, Urgency urgency) {
		posts.add(p);
		judgments.put(p.id(), new JudgmentFact(p.id(), result, null, issueId, TypeLabel.BUG, urgency));
		return this;
	}

	SnapshotBuilder check(String postId, InfoKey key, InfoStatus status) {
		checks.add(new InfoCheckFact(postId, key, status));
		return this;
	}

	SnapshotBuilder rule(InfoKey key, Channel... channels) {
		rules.add(new RequiredInfoRule(key, "bug-report#" + key.name(), key.name() + " 조항", Set.of(channels)));
		return this;
	}

	FixedSnapshot build() {
		return new FixedSnapshot("pkg", true, List.copyOf(posts), Map.copyOf(judgments), Map.copyOf(membership),
				List.copyOf(issues), List.copyOf(updates), CountingFixtures.RANGES, List.copyOf(checks),
				List.copyOf(rules));
	}
}
