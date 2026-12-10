package com.opsassistant.seed.guard;

import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import java.util.List;

/** RAG 포트를 감싸 실패(PortCallException) 때 ops.retry-count번 다시 부른다(NFR-09, 04-api.md 2부). */
public class RetryingRag implements RagSearchPort {

	private final RagSearchPort delegate;
	private final int retryCount;

	public RetryingRag(RagSearchPort delegate, int retryCount) {
		this.delegate = delegate;
		this.retryCount = retryCount;
	}

	@Override
	public List<PostHit> searchPosts(String text, String packageId, int topK, List<String> excludePostIds) {
		return RetryingCalls.run(retryCount, "RAG 글 검색", () -> delegate.searchPosts(text, packageId, topK, excludePostIds));
	}

	@Override
	public List<ClauseHit> searchManual(String query, int topK) {
		return RetryingCalls.run(retryCount, "RAG 매뉴얼 검색", () -> delegate.searchManual(query, topK));
	}

	@Override
	public RagHealth health() {
		return RetryingCalls.run(retryCount, "RAG 상태 확인", delegate::health);
	}
}
