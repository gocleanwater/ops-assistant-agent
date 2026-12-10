package com.opsassistant.seed.port;

import java.util.List;

/** RAG 서버 포트. 검색만 하고 ID와 점수를 돌려준다. */
public interface RagSearchPort {

	List<PostHit> searchPosts(String text, String packageId, int topK, List<String> excludePostIds);

	List<ClauseHit> searchManual(String query, int topK);

	RagHealth health();
}
