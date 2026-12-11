package com.opsassistant.support;

import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 테스트가 결과를 정하는 가짜 RAG 서버. */
public class ScriptedRag implements RagSearchPort {

	public record PostSearch(String text, String packageId, int topK, List<String> excludePostIds) {
	}

	private final List<PostSearch> postSearches = Collections.synchronizedList(new ArrayList<>());
	private final List<String> manualQueries = Collections.synchronizedList(new ArrayList<>());
	private int callCount;
	private List<PostHit> posts = List.of();
	private List<ClauseHit> manual = List.of();
	private RagHealth health = new RagHealth("ok", 0, 0, "scripted", Instant.EPOCH);
	private RuntimeException failure;

	public synchronized void postsResult(List<PostHit> posts) {
		this.posts = posts;
	}

	public synchronized void manualResult(List<ClauseHit> manual) {
		this.manual = manual;
	}

	public synchronized void healthResult(RagHealth health) {
		this.health = health;
	}

	public synchronized void failWith(RuntimeException failure) {
		this.failure = failure;
	}

	@Override
	public synchronized List<PostHit> searchPosts(String text, String packageId, int topK, List<String> excludePostIds) {
		callCount++;
		postSearches.add(new PostSearch(text, packageId, topK, List.copyOf(excludePostIds)));
		failIfScripted();
		return posts;
	}

	@Override
	public synchronized List<ClauseHit> searchManual(String query, int topK) {
		callCount++;
		manualQueries.add(query);
		failIfScripted();
		return manual;
	}

	@Override
	public synchronized RagHealth health() {
		callCount++;
		failIfScripted();
		return health;
	}

	private void failIfScripted() {
		if (failure != null) {
			throw failure;
		}
	}

	public List<PostSearch> postSearches() {
		synchronized (postSearches) {
			return List.copyOf(postSearches);
		}
	}

	public List<String> manualQueries() {
		synchronized (manualQueries) {
			return List.copyOf(manualQueries);
		}
	}

	public synchronized int callCount() {
		return callCount;
	}
}
