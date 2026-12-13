package com.opsassistant.replay;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostRepository;
import com.opsassistant.replay.dto.PlayResponse;
import com.opsassistant.snapshot.FixedSnapshotProvider;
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
	private final FixedSnapshotProvider snapshots;

	public ReplayService(PostRepository posts, RunRepository runs, VisitorReplayRepository replays,
			FixedSnapshotProvider snapshots) {
		this.posts = posts;
		this.runs = runs;
		this.replays = replays;
		this.snapshots = snapshots;
	}

	/**
	 * 재생 대기 글이 아니거나 없는 글, 저장된 과정이 없는 글, 지금 쓰는 고정 데이터 스냅샷에 판정이 없는 글(타임라인 목록에 없는 글)이면 404
	 * NOT_FOUND. 마지막 조건은 처리 전이거나 백엔드가 예전 스냅샷을 쓰는 동안 재생돼 반영 없이 "재생함"만 남는 것을 막는다.
	 */
	@Transactional(readOnly = true)
	public PlayResponse play(String postId, String visitorId) {
		Post post = posts.findById(postId)
				.filter(p -> p.getSeedRole() == SeedRole.PENDING)
				.filter(p -> snapshots.get(p.getPackageId()).judgments().containsKey(p.getId()))
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		Run run = runs.findByPostId(post.getId()).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		boolean alreadyApplied = replays.existsById(new VisitorReplayId(visitorId, post.getId()));
		return new PlayResponse(run.getId(), alreadyApplied);
	}
}
