package com.opsassistant.replay;

import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.RunKind;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostDto;
import com.opsassistant.post.PostRepository;
import com.opsassistant.post.PostViewAssembler;
import com.opsassistant.replay.dto.PostRunCompletedEvent;
import com.opsassistant.seed.process.ProcessedPost;
import com.opsassistant.seed.process.StepLine;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.visitor.LiveResult;
import com.opsassistant.visitor.VisitorReplay;
import com.opsassistant.visitor.VisitorReplayId;
import com.opsassistant.visitor.VisitorReplayRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 재생 대기 글의 재생 끝 반영(FR-20, 기능명세서 4.1 ②·4.5). (방문자, 글)마다 visitor_replay 한 행. 고정 데이터 표는 건드리지 않고
 * Claude·RAG 포트를 부르지 않는다.
 */
@Component
public class PostRunCompletion implements RunCompletion {

	private final PostRepository posts;
	private final VisitorReplayRepository replays;
	private final VisibleStateService visibleStates;
	private final PostViewAssembler postViews;
	private final Clock clock;
	private final FixedSnapshotProvider snapshots;

	public PostRunCompletion(PostRepository posts, VisitorReplayRepository replays, VisibleStateService visibleStates,
			PostViewAssembler postViews, Clock clock, FixedSnapshotProvider snapshots) {
		this.snapshots = snapshots;
		this.posts = posts;
		this.replays = replays;
		this.visibleStates = visibleStates;
		this.postViews = postViews;
		this.clock = clock;
	}

	@Override
	public RunKind kind() {
		return RunKind.POST;
	}

	/** 재생 대기 글이고, 지금 쓰는 고정 데이터 스냅샷에 판정이 있는 글(타임라인 목록에 보이는 글)만 공개 재생 대상이다(ReplayService와 같은 기준). */
	@Override
	public boolean isPublicTarget(Run run) {
		return run.getPostId() != null && posts.findById(run.getPostId())
				.map(p -> p.getSeedRole() == SeedRole.PENDING
						&& snapshots.get(p.getPackageId()).judgments().containsKey(p.getId()))
				.orElse(false);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public PostRunCompletedEvent complete(Run run, String visitorId) {
		return apply(run, visitorId, null);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public PostRunCompletedEvent completeLive(Run run, String visitorId, ProcessedPost processed) {
		if (!run.getPostId().equals(processed.postId()) || !processed.postId().equals(processed.judgment().getPostId())
				|| processed.newIssue() != null || processed.judgment().getResult() == PostResult.NEW_ISSUE) {
			throw new IllegalArgumentException("invalid live post result");
		}
		return apply(run, visitorId, new LiveResult(LiveResult.Judgment.from(processed.judgment()), processed.steps()));
	}

	public boolean alreadyApplied(String visitorId, String postId) {
		return replays.existsById(new VisitorReplayId(visitorId, postId));
	}

	public List<StepLine> existingLive(String visitorId, String postId) {
		return replays.findById(new VisitorReplayId(visitorId, postId)).map(VisitorReplay::getLiveResult)
				.map(LiveResult::steps).orElse(List.of());
	}

	private PostRunCompletedEvent apply(Run run, String visitorId, LiveResult result) {
		Post post = posts.findById(run.getPostId())
				.orElseThrow(() -> new IllegalStateException("run without post: " + run.getId()));
		VisitorReplayId key = new VisitorReplayId(visitorId, post.getId());
		boolean applied = !replays.existsById(key);
		if (applied) {
			replays.saveAndFlush(new VisitorReplay(visitorId, post.getId(),
					Instant.now(clock).truncatedTo(ChronoUnit.MICROS), result));
		}
		return event(run, post, visitorId, applied);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public PostRunCompletedEvent notApplied(Run run, String visitorId) {
		// 되돌린 방문자에게 이 글은 재생 전 상태라 보이는 글 모양이 없다. post는 null, 바뀐 이슈도 없다.
		return new PostRunCompletedEvent(run.getId(), false, List.of(), null);
	}

	private PostRunCompletedEvent event(Run run, Post post, String visitorId, boolean applied) {
		VisibleState state = visibleStates.forVisitor(post.getPackageId(), visitorId);
		PostDto view = postViews.views(List.of(post.getId()), state).getFirst();
		List<String> affected = view.issueId() == null ? List.of() : List.of(view.issueId());
		return new PostRunCompletedEvent(run.getId(), applied, affected, view);
	}
}
