package com.opsassistant.replay;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostRepository;
import com.opsassistant.replay.dto.PlayResponse;
import com.opsassistant.visitor.VisitorReplayId;
import com.opsassistant.visitor.VisitorReplayRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 재생 시작 (API 1.6 POST /pending-posts/{postId}/play, FR-20). 재생할 runId만 돌려주고 방문자 상태는 바꾸지 않는다. 반영은 스트림 끝에서
 * {@link RunStreamer}가 한다.
 */
@Service
public class ReplayService {

	private final PostRepository posts;
	private final RunRepository runs;
	private final VisitorReplayRepository replays;

	public ReplayService(PostRepository posts, RunRepository runs, VisitorReplayRepository replays) {
		this.posts = posts;
		this.runs = runs;
		this.replays = replays;
	}

	/** 재생 대기 글이 아니거나 없는 글, 저장된 과정이 없는 글이면 404 NOT_FOUND. */
	@Transactional(readOnly = true)
	public PlayResponse play(String postId, String visitorId) {
		Post post = posts.findById(postId)
				.filter(p -> p.getSeedRole() == SeedRole.PENDING)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		Run run = runs.findByPostId(post.getId()).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		boolean alreadyApplied = replays.existsById(new VisitorReplayId(visitorId, post.getId()));
		return new PlayResponse(run.getId(), alreadyApplied);
	}
}
