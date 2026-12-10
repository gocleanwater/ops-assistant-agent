package com.opsassistant.adapter.forbidden;

import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** 공개 서버용. 부르면 횟수를 올리고 예외를 던진다. */
public class ForbiddenRagAdapter implements RagSearchPort {

	private final AtomicInteger callCount = new AtomicInteger();

	@Override
	public List<PostHit> searchPosts(String text, String packageId, int topK, List<String> excludePostIds) {
		throw forbidden();
	}

	@Override
	public List<ClauseHit> searchManual(String query, int topK) {
		throw forbidden();
	}

	@Override
	public RagHealth health() {
		throw forbidden();
	}

	public int callCount() {
		return callCount.get();
	}

	private IllegalStateException forbidden() {
		callCount.incrementAndGet();
		return new IllegalStateException("공개 모드에서는 RAG 서버를 호출할 수 없습니다");
	}
}
