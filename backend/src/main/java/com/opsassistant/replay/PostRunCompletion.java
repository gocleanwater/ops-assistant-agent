package com.opsassistant.replay;

import com.opsassistant.common.type.RunKind;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostDto;
import com.opsassistant.post.PostRepository;
import com.opsassistant.post.PostViewAssembler;
import com.opsassistant.replay.dto.PostRunCompletedEvent;
import com.opsassistant.snapshot.VisibleStateService;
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

	public PostRunCompletion(PostRepository posts, VisitorReplayRepository replays, VisibleStateService visibleStates,
			PostViewAssembler postViews, Clock clock) {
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

	@Override
	public boolean isPublicTarget(Run run) {
		return run.getPostId() != null && posts.findById(run.getPostId())
				.map(p -> p.getSeedRole() == SeedRole.PENDING)
				.orElse(false);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public PostRunCompletedEvent complete(Run run, String visitorId) {
		Post post = posts.findById(run.getPostId())
				.orElseThrow(() -> new IllegalStateException("run without post: " + run.getId()));
		VisitorReplayId key = new VisitorReplayId(visitorId, post.getId());
		boolean applied = !replays.existsById(key);
		if (applied) {
			replays.saveAndFlush(new VisitorReplay(visitorId, post.getId(),
					Instant.now(clock).truncatedTo(ChronoUnit.MICROS)));
		}
		VisibleState state = visibleStates.forVisitor(post.getPackageId(), visitorId);
		PostDto view = postViews.views(List.of(post.getId()), state).getFirst();
		List<String> affected = view.issueId() == null ? List.of() : List.of(view.issueId());
		return new PostRunCompletedEvent(run.getId(), applied, affected, view);
	}
}
