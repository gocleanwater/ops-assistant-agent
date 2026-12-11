package com.opsassistant.post;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.MoveState;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.counting.PostState;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.visitor.VisitorPostMove;
import com.opsassistant.visitor.VisitorPostMoveRepository;
import com.opsassistant.visitor.VisitorService;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 글 옮기기 (API 1.3 POST /posts/{postId}/move, FR-18·FR-19, 기능명세서 4.1·4.2). 한 트랜잭션 안에서
 * ① 방문자 잠금 ② 옮길 수 있는 글인지(그 방문자에게 이슈 소속 또는 보류로 보이는 글만, 아니면 404) ③ 요청 검증(400)
 * ④ 대상 확인(보이지 않으면 404, 다른 앱·같은 이슈·보류 아닌 글의 OTHER는 409) ⑤ 방문자 이슈 생성과 옮긴 기록 저장
 * ⑥ 다시 센 방문자 상태로 응답. Claude·RAG 포트를 부르지 않고, 고정 데이터 표는 건드리지 않는다.
 */
@Service
public class MoveService {

	/** API 1.3: NEW_ISSUE의 title은 1~60자. API 문서가 정한 형식 값이다. */
	static final int TITLE_MAX_CHARS = 60;
	static final String VISITOR_ISSUE_PREFIX = "ISS-V-";
	private static final int VISITOR_ISSUE_SUFFIX_CHARS = 8;

	private enum Target {
		ISSUE, NEW_ISSUE, OTHER
	}

	private final VisitorService visitors;
	private final PostRepository posts;
	private final IssueRepository issues;
	private final VisitorPostMoveRepository moves;
	private final VisibleStateService visibleStates;
	private final PostViewAssembler postViews;
	private final Clock clock;
	private volatile Supplier<String> idSuffixes = MoveService::randomSuffix;

	public MoveService(VisitorService visitors, PostRepository posts, IssueRepository issues,
			VisitorPostMoveRepository moves, VisibleStateService visibleStates, PostViewAssembler postViews,
			Clock clock) {
		this.visitors = visitors;
		this.posts = posts;
		this.issues = issues;
		this.moves = moves;
		this.visibleStates = visibleStates;
		this.postViews = postViews;
		this.clock = clock;
	}

	@Transactional
	public MoveResponse move(String postId, String visitorId, MoveRequest request) {
		// ① 같은 방문자의 쓰기 요청은 여기서 줄을 선다.
		visitors.lock(visitorId);

		// ② 옮길 수 있는 글인지. 상태는 잠금 뒤에 센다.
		Post post = posts.findById(postId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		String packageId = post.getPackageId();
		VisibleState state = visibleStates.forVisitor(packageId, visitorId);
		PostState current = state.stateOf(postId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		boolean hold = current.result() == PostResult.HOLD;
		boolean grouped = isGrouped(current.result()) && current.issueId() != null
				&& state.isIssueVisible(current.issueId());
		if (!hold && !grouped) {
			throw new ApiException(ErrorCode.NOT_FOUND);
		}

		// ③ 요청 검증.
		Target target = parseTarget(request);
		String title = target == Target.NEW_ISSUE ? validTitle(request.title()) : null;
		if (target == Target.ISSUE && (request.issueId() == null || request.issueId().isBlank())) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}

		// ④ 대상 확인.
		Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
		String fromIssueId = grouped ? current.issueId() : null;
		String toIssueId;
		MoveState toState;
		switch (target) {
			case ISSUE -> {
				toIssueId = requireTargetIssue(request.issueId(), packageId, visitorId, state);
				if (toIssueId.equals(fromIssueId)) {
					throw new ApiException(ErrorCode.INVALID_MOVE);
				}
				toState = MoveState.ISSUE;
			}
			case NEW_ISSUE -> {
				// ⑤-1 방문자가 만든 이슈(origin VISITOR). 요약·해석·초안은 만들지 않는다(FR-19, FR-30).
				toIssueId = insertVisitorIssue(packageId, title, visitorId, now);
				toState = MoveState.ISSUE;
			}
			default -> {
				if (!hold) {
					throw new ApiException(ErrorCode.INVALID_MOVE);
				}
				toIssueId = null;
				toState = MoveState.OTHER;
			}
		}

		// ⑤-2 옮긴 기록. 기록은 지우지 않고 같은 글은 마지막 기록이 이긴다(ERD visitor_post_move).
		moves.saveAndFlush(new VisitorPostMove(visitorId, postId, fromIssueId, toIssueId, toState, now));

		// ⑥ 다시 센 방문자 상태로 응답.
		VisibleState after = visibleStates.forVisitor(packageId, visitorId);
		PostDto view = postViews.views(List.of(postId), after).getFirst();
		List<String> affected = new ArrayList<>();
		if (fromIssueId != null) {
			affected.add(fromIssueId);
		}
		if (toIssueId != null) {
			affected.add(toIssueId);
		}
		return new MoveResponse(view, fromIssueId, toIssueId, List.copyOf(affected));
	}

	/** 대상 이슈가 그 방문자에게 보이지 않으면 404, 보이지만 다른 앱이면 409. */
	private String requireTargetIssue(String issueId, String packageId, String visitorId, VisibleState state) {
		Issue issue = issues.findById(issueId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		if (issue.getPackageId().equals(packageId)) {
			if (!state.isIssueVisible(issue.getId())) {
				throw new ApiException(ErrorCode.NOT_FOUND);
			}
			return issue.getId();
		}
		VisibleState otherApp = visibleStates.forVisitor(issue.getPackageId(), visitorId);
		if (!otherApp.isIssueVisible(issue.getId())) {
			throw new ApiException(ErrorCode.NOT_FOUND);
		}
		throw new ApiException(ErrorCode.INVALID_MOVE);
	}

	/**
	 * 새 ID를 뽑아 같은 ID가 없을 때만 넣는다(insert … on conflict do nothing). 이미 있으면(다른 요청과 겹침) 덮어쓰지 않고 ID를 다시
	 * 뽑는다.
	 */
	private String insertVisitorIssue(String packageId, String title, String visitorId, Instant now) {
		while (true) {
			String id = VISITOR_ISSUE_PREFIX + idSuffixes.get();
			if (issues.insertVisitorIssueIfAbsent(id, packageId, title, visitorId, now) == 1) {
				return id;
			}
		}
	}

	private static String randomSuffix() {
		return UUID.randomUUID().toString().replace("-", "").substring(0, VISITOR_ISSUE_SUFFIX_CHARS);
	}

	/** 테스트용: 방문자 이슈 ID 뒷부분을 뽑는 곳을 바꾼다. null이면 무작위로 되돌린다. */
	void useIdSuffixes(Supplier<String> source) {
		this.idSuffixes = source == null ? MoveService::randomSuffix : source;
	}

	private static Target parseTarget(MoveRequest request) {
		if (request == null || request.target() == null) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
		for (Target t : Target.values()) {
			if (t.name().equals(request.target())) {
				return t;
			}
		}
		throw new ApiException(ErrorCode.INVALID_REQUEST);
	}

	/** 앞뒤 공백을 뺀 뒤 1~60자(코드 포인트 기준). */
	private static String validTitle(String raw) {
		if (raw == null) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
		String title = raw.strip();
		int length = title.codePointCount(0, title.length());
		if (length < 1 || length > TITLE_MAX_CHARS) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
		return title;
	}

	private static boolean isGrouped(PostResult r) {
		return r == PostResult.ATTACHED || r == PostResult.NEW_ISSUE;
	}
}
