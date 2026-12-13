package com.opsassistant.visitor;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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

	@Convert(converter = LiveResult.JsonConverter.class)
	@Column(columnDefinition = "text")
	private LiveResult liveResult;

	public VisitorReplay(String visitorId, String postId, Instant appliedAt, LiveResult liveResult) {
		this(visitorId, postId, appliedAt);
		this.liveResult = liveResult;
	}

	public LiveResult getLiveResult() {
		return liveResult;
	}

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
