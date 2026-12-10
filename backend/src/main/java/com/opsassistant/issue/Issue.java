package com.opsassistant.issue;

import com.opsassistant.common.type.IssueOrigin;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "issue")
public class Issue {

	@Id
	private String id;

	private String packageId;

	private String title;

	private String summary;

	@Enumerated(EnumType.STRING)
	private IssueOrigin origin;

	private String visitorId;

	private Instant createdAt;

	protected Issue() {
	}

	public Issue(String id, String packageId, String title, String summary, IssueOrigin origin, String visitorId, Instant createdAt) {
		this.id = id;
		this.packageId = packageId;
		this.title = title;
		this.summary = summary;
		this.origin = origin;
		this.visitorId = visitorId;
		this.createdAt = createdAt;
	}

	public String getId() {
		return id;
	}

	public String getPackageId() {
		return packageId;
	}

	public String getTitle() {
		return title;
	}

	public String getSummary() {
		return summary;
	}

	public void setSummary(String summary) {
		this.summary = summary;
	}

	public IssueOrigin getOrigin() {
		return origin;
	}

	public String getVisitorId() {
		return visitorId;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
