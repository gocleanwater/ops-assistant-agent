package com.opsassistant.seed.process;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostRepository;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.RagSearchPort;
import java.util.Set;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/** 공개 데모의 지정된 가상 문의만 외부 포트로 계산한다. 결과 저장은 방문자 재생 경로가 담당한다. */
@Service
public class LivePostProcessor {
	private static final Set<String> ENABLED_POSTS = Set.of("Q-021", "Q-022");
	private final PostRepository posts;
	private final PostProcessor processor;
	private final LlmPort llm;
	private final RagSearchPort rag;

	public LivePostProcessor(PostRepository posts, PostProcessor processor,
			@Lazy @Qualifier("liveLlmPort") LlmPort llm,
			@Lazy @Qualifier("liveRagSearchPort") RagSearchPort rag) {
		this.posts = posts;
		this.processor = processor;
		this.llm = llm;
		this.rag = rag;
	}

	public static boolean supports(String postId) {
		return postId != null && ENABLED_POSTS.contains(postId);
	}

	public boolean healthy() {
		return "ok".equals(rag.health().status());
	}

	public ProcessedPost compute(String postId, Consumer<StepLine> listener) {
		if (!supports(postId)) {
			throw new IllegalArgumentException("실시간 재생 대상이 아닙니다.");
		}
		Post post = posts.findById(postId).filter(p -> p.getSynthetic()
				&& p.getSeedRole() == SeedRole.PENDING && p.getChannel() == Channel.INQUIRY)
				.orElseThrow(() -> new IllegalArgumentException("실시간 재생 대상이 아닙니다."));
		return processor.computeLive(post, llm, rag, listener);
	}
}
