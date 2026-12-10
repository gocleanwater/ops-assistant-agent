package com.opsassistant.issue;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "issue_membership")
public class IssueMembership {

	@Id
	private String postId;

	private String issueId;

	protected IssueMembership() {
	}

	public IssueMembership(String postId, String issueId) {
		this.postId = postId;
		this.issueId = issueId;
	}

	public String getPostId() {
		return postId;
	}

	public String getIssueId() {
		return issueId;
	}

}
