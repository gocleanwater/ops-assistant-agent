package com.opsassistant.seed.process;

import org.springframework.context.annotation.Lazy;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueMembership;
import com.opsassistant.issue.IssueMembershipRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostRepository;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.seed.prompt.CandidateIssue;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 2단계 후보 검색 (기능명세서 3.1, FR-15). RAG가 준 비슷한 글의 <b>현재 고정 소속</b> 이슈를 최고 점수 순으로 먼저 넣고,
 * 같은 앱의 글 1건 이상인 이슈를 마지막으로 글이 붙은 순서의 역순으로 채워 {@code ops.candidate-issue-max}까지 만든다.
 * 고정 데이터를 읽기만 한다.
 */
@Component
public class CandidateFinder {

	private static final Comparator<Post> LATEST_FIRST = Comparator
			.comparing(Post::getPostedOn, Comparator.nullsLast(Comparator.reverseOrder()))
			.thenComparing(Post::getId);

	private final RagSearchPort rag;
	private final PostRepository posts;
	private final IssueRepository issues;
	private final IssueMembershipRepository memberships;
	private final OpsProperties ops;

	public CandidateFinder(@Lazy RagSearchPort rag, PostRepository posts, IssueRepository issues,
			IssueMembershipRepository memberships, OpsProperties ops) {
		this.rag = rag;
		this.posts = posts;
		this.issues = issues;
		this.memberships = memberships;
		this.ops = ops;
	}

	/** RAG 호출이 실패하면 {@link com.opsassistant.seed.port.PortCallException}이 그대로 나간다. */
	@Transactional(readOnly = true)
	public CandidateResult find(Post post) {
		String packageId = post.getPackageId();
		// RAG 요청 형식이 text 길이를 제한한다(04-api.md 2부). 넘는 글은 앞부분만 보낸다.
		List<PostHit> hits = rag.searchPosts(excerpt(post.getBody(), ops.ragTextMaxChars()), packageId,
				ops.similarPostTopK(), List.of(post.getId()));

		// 같은 앱의 고정 이슈와 그 이슈들의 현재 고정 소속(같은 앱의 글만).
		Map<String, Issue> appIssues = issues
				.findByPackageIdAndOriginInOrderById(packageId, EnumSet.of(IssueOrigin.FIXED)).stream()
				.collect(Collectors.toMap(Issue::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
		Map<String, String> issueOfPost = new HashMap<>();
		for (IssueMembership m : memberships.findByPackageId(packageId)) {
			if (appIssues.containsKey(m.getIssueId())) {
				issueOfPost.put(m.getPostId(), m.getIssueId());
			}
		}
		Map<String, List<Post>> membersOf = posts.findAllById(issueOfPost.keySet()).stream()
				.collect(Collectors.groupingBy(p -> issueOfPost.get(p.getId())));

		// ① 비슷한 글에서 나온 이슈: 모르는 글·소속 없는 글·다른 앱 글은 issueOfPost에 없어 버려진다.
		Map<String, Double> bestScore = new HashMap<>();
		for (PostHit hit : hits) {
			if (hit.postId() == null || hit.postId().equals(post.getId())) {
				continue;
			}
			String issueId = issueOfPost.get(hit.postId());
			if (issueId != null) {
				bestScore.merge(issueId, hit.score(), Math::max);
			}
		}
		List<String> similar = bestScore.keySet().stream()
				.sorted(Comparator.comparing((String id) -> bestScore.get(id)).reversed()
						.thenComparing(Comparator.naturalOrder()))
				.toList();

		// ② 나머지 같은 앱 이슈(글 1건 이상): 마지막으로 글이 붙은 순서(가장 큰 seed_order)의 역순, 같으면 이슈 ID 순.
		List<String> recent = membersOf.keySet().stream()
				.filter(id -> !bestScore.containsKey(id))
				.sorted(Comparator.comparing((String id) -> lastAttachedOrder(membersOf.get(id))).reversed()
						.thenComparing(Comparator.naturalOrder()))
				.toList();

		List<CandidateIssue> candidates = new ArrayList<>();
		for (String id : similar) {
			if (candidates.size() >= ops.candidateIssueMax()) {
				break;
			}
			candidates.add(candidate(appIssues.get(id), membersOf.get(id), true));
		}
		for (String id : recent) {
			if (candidates.size() >= ops.candidateIssueMax()) {
				break;
			}
			candidates.add(candidate(appIssues.get(id), membersOf.get(id), false));
		}
		return new CandidateResult(List.copyOf(candidates), line(candidates));
	}

	private static int lastAttachedOrder(List<Post> members) {
		return members.stream()
				.map(Post::getSeedOrder)
				.filter(o -> o != null)
				.max(Integer::compare)
				.orElse(Integer.MIN_VALUE);
	}

	private CandidateIssue candidate(Issue issue, List<Post> members, boolean fromSimilarPost) {
		List<String> excerpts = members.stream()
				.sorted(LATEST_FIRST)
				.limit(2)
				.map(p -> excerpt(p.getBody(), ops.reviewExcerptChars()))
				.toList();
		return new CandidateIssue(issue.getId(), issue.getTitle(), issue.getSummary(), excerpts, fromSimilarPost);
	}

	/** 앞 n자(코드 포인트 기준이라 이모지가 경계에서 깨지지 않는다). */
	static String excerpt(String body, int chars) {
		if (body == null) {
			return "";
		}
		if (body.codePointCount(0, body.length()) <= chars) {
			return body;
		}
		return body.substring(0, body.offsetByCodePoints(0, chars));
	}

	/** "후보 이슈 3개 (비슷한 글에서: '타이틀 복귀 오류')" — 비슷한 글에서 나온 후보 이름을 점수 순으로 최대 3개. */
	private static String line(List<CandidateIssue> candidates) {
		List<String> names = candidates.stream()
				.filter(CandidateIssue::fromSimilarPost)
				.limit(3)
				.map(c -> "'" + c.title() + "'")
				.toList();
		String similar = names.isEmpty() ? "없음" : String.join(", ", names);
		return "후보 이슈 " + candidates.size() + "개 (비슷한 글에서: " + similar + ")";
	}
}
