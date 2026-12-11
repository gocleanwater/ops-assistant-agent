package com.opsassistant.prepcard;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "prep_card")
public class PrepCard {

	@Id
	private String id;

	private String releaseNoteId;

	private Instant basisAt;

	protected PrepCard() {
	}

	public PrepCard(String id, String releaseNoteId, Instant basisAt) {
		this.id = id;
		this.releaseNoteId = releaseNoteId;
		this.basisAt = basisAt;
	}

	public String getId() {
		return id;
	}

	public String getReleaseNoteId() {
		return releaseNoteId;
	}

	public Instant getBasisAt() {
		return basisAt;
	}

}
