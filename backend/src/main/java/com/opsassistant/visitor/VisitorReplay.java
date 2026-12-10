package com.opsassistant.visitor;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "visitor_replay")
public class VisitorReplay {

	@EmbeddedId
	private VisitorReplayId id;

	private Instant appliedAt;

	protected VisitorReplay() {
	}

	public VisitorReplay(String visitorId, String postId, Instant appliedAt) {
		this.id = new VisitorReplayId(visitorId, postId);
		this.appliedAt = appliedAt;
	}

	public String getVisitorId() {
		return id.visitorId();
	}

	public String getPostId() {
		return id.postId();
	}

	public Instant getAppliedAt() {
		return appliedAt;
	}

	public VisitorReplayId getId() {
		return id;
	}

}
