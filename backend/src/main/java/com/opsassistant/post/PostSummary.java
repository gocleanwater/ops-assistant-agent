package com.opsassistant.post;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** 글 요약(FR-42). 시드 처리 ⑦에서 만든 한국어·일본어·영어 요약. 글 본문에만 달려 있다. */
@Entity
@Table(name = "post_summary")
public class PostSummary {

	@Id
	private String postId;

	private String ko;

	private String ja;

	private String en;

	private Instant createdAt;

	protected PostSummary() {
	}

	public PostSummary(String postId, String ko, String ja, String en, Instant createdAt) {
		this.postId = postId;
		this.ko = ko;
		this.ja = ja;
		this.en = en;
		this.createdAt = createdAt;
	}

	public String getPostId() {
		return postId;
	}

	public String getKo() {
		return ko;
	}

	public String getJa() {
		return ja;
	}

	public String getEn() {
		return en;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
