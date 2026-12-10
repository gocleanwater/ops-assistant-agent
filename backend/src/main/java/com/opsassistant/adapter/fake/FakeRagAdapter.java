package com.opsassistant.adapter.fake;

import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import java.time.Instant;
import java.util.List;

/** 개발 프로필용. 검색은 항상 빈 목록. */
public class FakeRagAdapter implements RagSearchPort {

	@Override
	public List<PostHit> searchPosts(String text, String packageId, int topK, List<String> excludePostIds) {
		return List.of();
	}

	@Override
	public List<ClauseHit> searchManual(String query, int topK) {
		return List.of();
	}

	@Override
	public RagHealth health() {
		return new RagHealth("ok", 0, 0, "fake", Instant.EPOCH);
	}
}
