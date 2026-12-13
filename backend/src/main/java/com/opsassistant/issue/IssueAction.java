package com.opsassistant.issue;

import com.opsassistant.common.type.ActionKind;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "issue_action")
public class IssueAction {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String issueId;

	@Enumerated(EnumType.STRING)
	private ActionKind kind;

	private String text;

	private String clauseId;

	private int seq;

	private String owner;

	private String due;

	private Boolean done;

	protected IssueAction() {
	}

	public IssueAction(String issueId, ActionKind kind, String text, String clauseId, int seq, String owner, String due, Boolean done) {
		this.issueId = issueId;
		this.kind = kind;
		this.text = text;
		this.clauseId = clauseId;
		this.seq = seq;
		this.owner = owner;
		this.due = due;
		this.done = done;
	}

	public Long getId() {
		return id;
	}

	public String getIssueId() {
		return issueId;
	}

	public ActionKind getKind() {
		return kind;
	}

	public String getText() {
		return text;
	}

	public String getClauseId() {
		return clauseId;
	}

	public int getSeq() {
		return seq;
	}

	public String getOwner() {
		return owner;
	}

	public String getDue() {
		return due;
	}

	public Boolean getDone() {
		return done;
	}

}
