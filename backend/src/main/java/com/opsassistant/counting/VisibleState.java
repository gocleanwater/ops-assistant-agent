package com.opsassistant.counting;

import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.MoveState;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.visitor.LiveResult.Judgment;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 방문자 한 명에게 보이는 글 상태와 이슈 (ERD 5장, 기능명세서 4.1). 고정 데이터 위에 그 방문자의 재생과 옮긴 기록을 얹는다.
 * 만든 뒤에는 바뀌지 않는다.
 */
public final class VisibleState {

	private static final Comparator<MoveFact> MOVE_ORDER = Comparator
			.comparing(MoveFact::movedAt)
			.thenComparingLong(MoveFact::id);

	/** 보이는 글만, 스냅샷의 글 순서. */
	private final Map<String, PostState> states;
	private final Map<String, PostFact> posts;
	private final Map<String, Judgment> liveJudgments;

	private final Map<String, IssueFact> issues;
	/** 옮기기 전(고정 소속 + 재생 반영)의 이슈별 글 ID 집합. */
	private final Map<String, Set<String>> baseline;

	private VisibleState(Map<String, PostState> states, Map<String, PostFact> posts, Map<String, IssueFact> issues,
			Map<String, Set<String>> baseline, Map<String, Judgment> liveJudgments) {
		this.liveJudgments = liveJudgments;
		this.states = states;
		this.posts = posts;
		this.issues = issues;
		this.baseline = baseline;
	}

	public static VisibleState of(FixedSnapshot s, Collection<ReplayFact> replays, Collection<MoveFact> moves,
			Collection<IssueFact> visitorIssues) {
		Set<String> replayed = replays.stream().map(ReplayFact::postId).collect(Collectors.toSet());

		Set<String> replayedIssueIds = new HashSet<>();
		var live = replays.stream().filter(r -> r.liveJudgment() != null)
				.collect(Collectors.toUnmodifiableMap(ReplayFact::postId, ReplayFact::liveJudgment));
		Map<String, PostState> states = new LinkedHashMap<>();
		Map<String, PostFact> posts = new LinkedHashMap<>();
		for (PostFact p : s.posts()) {
			JudgmentFact j = live.containsKey(p.id()) ? live.get(p.id()).fact() : s.judgments().get(p.id());
			PostState st;
			if (p.seedRole() == SeedRole.PENDING) {
				if (!replayed.contains(p.id()) || j == null) {
					continue; // 재생하지 않은 재생 대기 글은 보이지 않는다.
				}
				if (j.issueId() != null) {
					replayedIssueIds.add(j.issueId());
				}
				st = new PostState(p.id(), j.result(), grouped(j.result()) ? j.issueId() : null, j.holdReason(),
						false);
			} else if (j == null) {
				st = new PostState(p.id(), PostResult.UNPROCESSED, null, null, false);
			} else {
				st = new PostState(p.id(), j.result(), s.initialMembership().get(p.id()), j.holdReason(), false);
			}
			states.put(p.id(), st);
			posts.put(p.id(), p);
		}

		Map<String, Set<String>> baseline = membersByIssue(states);

		Map<String, MoveFact> lastMove = new HashMap<>();
		for (MoveFact m : moves) {
			lastMove.merge(m.postId(), m, (a, b) -> MOVE_ORDER.compare(a, b) >= 0 ? a : b);
		}
		lastMove.forEach((postId, m) -> {
			if (!states.containsKey(postId)) {
				return; // 보이지 않는 글의 이동 기록은 무시한다.
			}
			PostState moved = m.toState() == MoveState.ISSUE
					? new PostState(postId, PostResult.ATTACHED, m.toIssueId(), null, true)
					: new PostState(postId, PostResult.NOT_GROUPED, null, null, true);
			states.put(postId, moved);
		});

		Map<String, IssueFact> issues = new LinkedHashMap<>();
		for (IssueFact i : s.issues()) {
			if (i.origin() == IssueOrigin.FIXED
					|| (i.origin() == IssueOrigin.PENDING_REPLAY && replayedIssueIds.contains(i.id()))) {
				issues.put(i.id(), i);
			}
		}
		for (IssueFact i : visitorIssues) {
			if (i.origin() == IssueOrigin.VISITOR) {
				issues.put(i.id(), i);
			}
		}
		return new VisibleState(states, posts, issues, baseline, live);
	}

	public Judgment liveJudgment(String postId) {
		return liveJudgments.get(postId);
	}

	public JudgmentFact judgment(FixedSnapshot snapshot, String postId) {
		var live = liveJudgment(postId);
		return live == null ? snapshot.judgments().get(postId) : live.fact();
	}

	/** 고정 데이터만(재생·옮기기·방문자 이슈 없음). */
	public static VisibleState basis(FixedSnapshot s) {
		return of(s, List.of(), List.of(), List.of());
	}

	public Optional<PostState> stateOf(String postId) {
		return Optional.ofNullable(states.get(postId));
	}

	/** 현재 그 이슈에 속한 보이는 글. */
	public List<PostFact> postsOf(String issueId) {
		return states.values().stream()
				.filter(st -> grouped(st.result()) && Objects.equals(st.issueId(), issueId))
				.map(st -> posts.get(st.postId()))
				.toList();
	}

	public boolean isIssueVisible(String issueId) {
		return issues.containsKey(issueId);
	}

	public List<IssueFact> visibleIssues() {
		return List.copyOf(issues.values());
	}

	public List<PostFact> holdPosts() {
		return postsWith(PostResult.HOLD);
	}

	public List<PostFact> notGroupedPosts() {
		return postsWith(PostResult.NOT_GROUPED);
	}

	/** 현재 글 집합이 (고정 소속 + 재생 반영) 집합과 다르면 true. 방문자가 만든 이슈는 false. */
	public boolean stale(String issueId) {
		IssueFact issue = issues.get(issueId);
		if (issue != null && issue.origin() == IssueOrigin.VISITOR) {
			return false;
		}
		Set<String> current = postsOf(issueId).stream().map(PostFact::id).collect(Collectors.toSet());
		return !current.equals(baseline.getOrDefault(issueId, Set.of()));
	}

	private List<PostFact> postsWith(PostResult result) {
		return states.values().stream()
				.filter(st -> st.result() == result)
				.map(st -> posts.get(st.postId()))
				.toList();
	}

	private static boolean grouped(PostResult r) {
		return r == PostResult.ATTACHED || r == PostResult.NEW_ISSUE;
	}

	private static Map<String, Set<String>> membersByIssue(Map<String, PostState> states) {
		Map<String, Set<String>> result = new HashMap<>();
		for (PostState st : states.values()) {
			if (grouped(st.result()) && st.issueId() != null) {
				result.computeIfAbsent(st.issueId(), k -> new HashSet<>()).add(st.postId());
			}
		}
		return result;
	}
}
