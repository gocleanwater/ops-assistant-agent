package com.opsassistant.draft;

import com.opsassistant.common.type.ApprovalTargetType;
import com.opsassistant.common.type.DecisionAction;
import com.opsassistant.common.type.RejectReason;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;

@Entity
@Table(name = "approval_record")
public class ApprovalRecord {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String visitorId;

	@Enumerated(EnumType.STRING)
	private ApprovalTargetType targetType;

	private String draftId;

	private String prepCardItemId;

	@Enumerated(EnumType.STRING)
	private DecisionAction action;

	private boolean edited;

	@JdbcTypeCode(SqlTypes.JSON)
	private JsonNode bodySnapshot;

	@JdbcTypeCode(SqlTypes.JSON)
	private JsonNode basisSnapshot;

	@JdbcTypeCode(SqlTypes.JSON)
	private JsonNode countsSnapshot;

	private String countsVersion;

	@Enumerated(EnumType.STRING)
	private RejectReason rejectReasonCode;

	private String rejectReasonText;

	private Instant decidedAt;

	private boolean superseded;

	protected ApprovalRecord() {
	}

	public ApprovalRecord(String visitorId, ApprovalTargetType targetType, String draftId, String prepCardItemId, DecisionAction action, boolean edited, JsonNode bodySnapshot, JsonNode basisSnapshot, JsonNode countsSnapshot, String countsVersion, RejectReason rejectReasonCode, String rejectReasonText, Instant decidedAt, boolean superseded) {
		this.visitorId = visitorId;
		this.targetType = targetType;
		this.draftId = draftId;
		this.prepCardItemId = prepCardItemId;
		this.action = action;
		this.edited = edited;
		this.bodySnapshot = bodySnapshot;
		this.basisSnapshot = basisSnapshot;
		this.countsSnapshot = countsSnapshot;
		this.countsVersion = countsVersion;
		this.rejectReasonCode = rejectReasonCode;
		this.rejectReasonText = rejectReasonText;
		this.decidedAt = decidedAt;
		this.superseded = superseded;
	}

	public Long getId() {
		return id;
	}

	public String getVisitorId() {
		return visitorId;
	}

	public ApprovalTargetType getTargetType() {
		return targetType;
	}

	public String getDraftId() {
		return draftId;
	}

	public String getPrepCardItemId() {
		return prepCardItemId;
	}

	public DecisionAction getAction() {
		return action;
	}

	public boolean getEdited() {
		return edited;
	}

	public JsonNode getBodySnapshot() {
		return bodySnapshot;
	}

	public JsonNode getBasisSnapshot() {
		return basisSnapshot;
	}

	public JsonNode getCountsSnapshot() {
		return countsSnapshot;
	}

	public String getCountsVersion() {
		return countsVersion;
	}

	public RejectReason getRejectReasonCode() {
		return rejectReasonCode;
	}

	public String getRejectReasonText() {
		return rejectReasonText;
	}

	public Instant getDecidedAt() {
		return decidedAt;
	}

	public boolean getSuperseded() {
		return superseded;
	}

	public void setSuperseded(boolean superseded) {
		this.superseded = superseded;
	}

}
