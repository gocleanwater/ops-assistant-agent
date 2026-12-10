package com.opsassistant.visitor;

import com.opsassistant.common.type.MoveState;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "visitor_post_move")
public class VisitorPostMove {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String visitorId;

	private String postId;

	private String fromIssueId;

	private String toIssueId;

	@Enumerated(EnumType.STRING)
	private MoveState toState;

	private Instant movedAt;

	protected VisitorPostMove() {
	}

	public VisitorPostMove(String visitorId, String postId, String fromIssueId, String toIssueId, MoveState toState, Instant movedAt) {
		this.visitorId = visitorId;
		this.postId = postId;
		this.fromIssueId = fromIssueId;
		this.toIssueId = toIssueId;
		this.toState = toState;
		this.movedAt = movedAt;
	}

	public Long getId() {
		return id;
	}

	public String getVisitorId() {
		return visitorId;
	}

	public String getPostId() {
		return postId;
	}

	public String getFromIssueId() {
		return fromIssueId;
	}

	public String getToIssueId() {
		return toIssueId;
	}

	public MoveState getToState() {
		return toState;
	}

	public Instant getMovedAt() {
		return movedAt;
	}

}
