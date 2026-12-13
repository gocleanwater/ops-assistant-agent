package com.opsassistant.issue;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "issue_impact")
public class IssueImpact {

	@Id
	private String issueId;

	private String relatedChangeItemId;

	private String reason;

	private Boolean evidenceInsufficient;

	@JdbcTypeCode(SqlTypes.ARRAY)
	private List<String> clauseIds;

	protected IssueImpact() {
	}

	public IssueImpact(String issueId, String relatedChangeItemId, String reason, Boolean evidenceInsufficient, List<String> clauseIds) {
		this.issueId = issueId;
		this.relatedChangeItemId = relatedChangeItemId;
		this.reason = reason;
		this.evidenceInsufficient = evidenceInsufficient;
		this.clauseIds = clauseIds;
	}

	public String getIssueId() {
		return issueId;
	}

	public String getRelatedChangeItemId() {
		return relatedChangeItemId;
	}

	public String getReason() {
		return reason;
	}

	public Boolean getEvidenceInsufficient() {
		return evidenceInsufficient;
	}

	public List<String> getClauseIds() {
		return clauseIds;
	}

}
