package com.opsassistant.draft;

import com.opsassistant.common.type.DraftKind;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;

@Entity
@Table(name = "draft")
public class Draft {

	@Id
	private String id;

	@Enumerated(EnumType.STRING)
	private DraftKind kind;

	private String issueId;

	private String postId;

	private String lang;

	@JdbcTypeCode(SqlTypes.JSON)
	private JsonNode narrative;

	protected Draft() {
	}

	public Draft(String id, DraftKind kind, String issueId, String postId, String lang, JsonNode narrative) {
		this.id = id;
		this.kind = kind;
		this.issueId = issueId;
		this.postId = postId;
		this.lang = lang;
		this.narrative = narrative;
	}

	public String getId() {
		return id;
	}

	public DraftKind getKind() {
		return kind;
	}

	public String getIssueId() {
		return issueId;
	}

	public String getPostId() {
		return postId;
	}

	public String getLang() {
		return lang;
	}

	public JsonNode getNarrative() {
		return narrative;
	}

}
