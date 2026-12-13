package com.opsassistant.post;

import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.PostState;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.visitor.LiveResult.Judgment;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 글 ID 목록을 API의 Post로 만든다. 본문은 넘겨받은 글만 DB에서 읽는다.
 * 소속(result, holdReason, issueId, moved)은 넘겨받은 VisibleState에서 가져온다.
 */
@Component
public class PostViewAssembler {

	private final PostRepository posts;
	private final PostJudgmentRepository judgments;
	private final PostSummaryRepository summaries;
	private final OpsProperties props;

	public PostViewAssembler(PostRepository posts, PostJudgmentRepository judgments, PostSummaryRepository summaries,
			OpsProperties props) {
		this.posts = posts;
		this.judgments = judgments;
		this.summaries = summaries;
		this.props = props;
	}

	/** 넘겨받은 순서를 지킨다. 그 상태에서 보이지 않는 글은 넣지 않는다. */
	@Transactional(readOnly = true)
	public List<PostDto> views(List<String> orderedPostIds, VisibleState state) {
		if (orderedPostIds.isEmpty()) {
			return List.of();
		}
		Map<String, Post> postById = posts.findAllById(orderedPostIds).stream()
				.collect(Collectors.toMap(Post::getId, Function.identity()));
		Map<String, PostJudgment> judgmentById = judgments.findAllById(orderedPostIds).stream()
				.collect(Collectors.toMap(PostJudgment::getPostId, Function.identity()));
		// 요약은 이 목록의 글만 한 번에 읽는다(글마다 따로 읽지 않는다).
		Map<String, PostSummary> summaryById = summaries.findAllById(orderedPostIds).stream()
				.collect(Collectors.toMap(PostSummary::getPostId, Function.identity()));
		return orderedPostIds.stream()
				.filter(id -> postById.containsKey(id) && state.stateOf(id).isPresent())
				.map(id -> view(postById.get(id), Judgment.effective(state.liveJudgment(id), judgmentById.get(id)), summaryById.get(id),
						state.stateOf(id).orElseThrow()))
				.toList();
	}

	private PostDto view(Post p, Judgment j, PostSummary s, PostState st) {
		Excerpt excerpt = Excerpt.of(p.getBody(), props.reviewExcerptChars());
		return new PostDto(p.getId(), p.getChannel(), p.getMarket(), p.getLang(), p.getPostedOn(), p.getRating(),
				p.getAppVersion(), excerpt.text(), excerpt.truncated(), null, p.getSynthetic(),
				st.result(), st.holdReason(),
				j == null ? null : j.typeLabel(),
				j == null ? null : j.symptomKo(),
				j == null ? null : j.stage(),
				j == null ? null : j.reason(),
				j == null ? null : j.urgency(),
				j == null ? null : j.urgencyReason(),
				st.issueId(), st.moved(),
				s == null ? null : new PostDto.Summary(s.getKo(), s.getJa(), s.getEn()));
	}
}
