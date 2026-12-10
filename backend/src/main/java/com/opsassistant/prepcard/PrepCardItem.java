package com.opsassistant.prepcard;

import com.opsassistant.common.type.BasisType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;

@Entity
@Table(name = "prep_card_item")
public class PrepCardItem {

	@Id
	private String id;

	private String cardId;

	private String changeItemId;

	private int seq;

	@Enumerated(EnumType.STRING)
	private BasisType basisType;

	private String basisIssueId;

	@JdbcTypeCode(SqlTypes.ARRAY)
	private List<String> basisClauseIds;

	private String basisReason;

	@JdbcTypeCode(SqlTypes.JSON)
	private JsonNode basisCounts;

	@JdbcTypeCode(SqlTypes.JSON)
	private JsonNode narrative;

	protected PrepCardItem() {
	}

	public PrepCardItem(String id, String cardId, String changeItemId, int seq, BasisType basisType, String basisIssueId, List<String> basisClauseIds, String basisReason, JsonNode basisCounts, JsonNode narrative) {
		this.id = id;
		this.cardId = cardId;
		this.changeItemId = changeItemId;
		this.seq = seq;
		this.basisType = basisType;
		this.basisIssueId = basisIssueId;
		this.basisClauseIds = basisClauseIds;
		this.basisReason = basisReason;
		this.basisCounts = basisCounts;
		this.narrative = narrative;
	}

	public String getId() {
		return id;
	}

	public String getCardId() {
		return cardId;
	}

	public String getChangeItemId() {
		return changeItemId;
	}

	public int getSeq() {
		return seq;
	}

	public BasisType getBasisType() {
		return basisType;
	}

	public String getBasisIssueId() {
		return basisIssueId;
	}

	public List<String> getBasisClauseIds() {
		return basisClauseIds;
	}

	public String getBasisReason() {
		return basisReason;
	}

	public JsonNode getBasisCounts() {
		return basisCounts;
	}

	public JsonNode getNarrative() {
		return narrative;
	}

}
