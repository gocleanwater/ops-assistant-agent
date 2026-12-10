package com.opsassistant.post;

import com.opsassistant.common.type.BugSymptom;
import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "post_judgment")
public class PostJudgment {

	@Id
	private String postId;

	@Enumerated(EnumType.STRING)
	private TypeLabel typeLabel;

	@Enumerated(EnumType.STRING)
	private BugSymptom bugSymptom;

	private String symptomKo;

	@Enumerated(EnumType.STRING)
	private Urgency urgency;

	private String urgencyReason;

	private String stage;

	@Enumerated(EnumType.STRING)
	private PostResult result;

	@Enumerated(EnumType.STRING)
	private HoldReason holdReason;

	private String issueId;

	private String reason;

	private String issueSummaryAfter;

	protected PostJudgment() {
	}

	public PostJudgment(String postId, TypeLabel typeLabel, BugSymptom bugSymptom, String symptomKo, Urgency urgency, String urgencyReason, String stage, PostResult result, HoldReason holdReason, String issueId, String reason, String issueSummaryAfter) {
		this.postId = postId;
		this.typeLabel = typeLabel;
		this.bugSymptom = bugSymptom;
		this.symptomKo = symptomKo;
		this.urgency = urgency;
		this.urgencyReason = urgencyReason;
		this.stage = stage;
		this.result = result;
		this.holdReason = holdReason;
		this.issueId = issueId;
		this.reason = reason;
		this.issueSummaryAfter = issueSummaryAfter;
	}

	public String getPostId() {
		return postId;
	}

	public TypeLabel getTypeLabel() {
		return typeLabel;
	}

	public BugSymptom getBugSymptom() {
		return bugSymptom;
	}

	public String getSymptomKo() {
		return symptomKo;
	}

	public Urgency getUrgency() {
		return urgency;
	}

	public String getUrgencyReason() {
		return urgencyReason;
	}

	public String getStage() {
		return stage;
	}

	public PostResult getResult() {
		return result;
	}

	public HoldReason getHoldReason() {
		return holdReason;
	}

	public String getIssueId() {
		return issueId;
	}

	public String getReason() {
		return reason;
	}

	public String getIssueSummaryAfter() {
		return issueSummaryAfter;
	}

}
