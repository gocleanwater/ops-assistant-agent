package com.opsassistant.visitor;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "visitor_resolution")
public class VisitorResolution {

	@EmbeddedId
	private VisitorResolutionId id;

	private String memo;

	private Instant resolvedAt;

	private Instant cancelledAt;

	protected VisitorResolution() {
	}

	public VisitorResolution(String visitorId, String issueId, String memo, Instant resolvedAt, Instant cancelledAt) {
		this.id = new VisitorResolutionId(visitorId, issueId);
		this.memo = memo;
		this.resolvedAt = resolvedAt;
		this.cancelledAt = cancelledAt;
	}

	public String getVisitorId() {
		return id.visitorId();
	}

	public String getIssueId() {
		return id.issueId();
	}

	public String getMemo() {
		return memo;
	}

	public void setMemo(String memo) {
		this.memo = memo;
	}

	public Instant getResolvedAt() {
		return resolvedAt;
	}

	public void setResolvedAt(Instant resolvedAt) {
		this.resolvedAt = resolvedAt;
	}

	public Instant getCancelledAt() {
		return cancelledAt;
	}

	public void setCancelledAt(Instant cancelledAt) {
		this.cancelledAt = cancelledAt;
	}

	public VisitorResolutionId getId() {
		return id;
	}

}
