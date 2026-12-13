package com.opsassistant.visitor;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "visitor_release_note")
public class VisitorReleaseNote {

	@EmbeddedId
	private VisitorReleaseNoteId id;

	private String releaseNoteId;

	private Instant registeredAt;

	protected VisitorReleaseNote() {
	}

	public VisitorReleaseNote(String visitorId, String updateId, String releaseNoteId, Instant registeredAt) {
		this.id = new VisitorReleaseNoteId(visitorId, updateId);
		this.releaseNoteId = releaseNoteId;
		this.registeredAt = registeredAt;
	}

	public String getVisitorId() {
		return id.visitorId();
	}

	public String getUpdateId() {
		return id.updateId();
	}

	public String getReleaseNoteId() {
		return releaseNoteId;
	}

	public Instant getRegisteredAt() {
		return registeredAt;
	}

	public VisitorReleaseNoteId getId() {
		return id;
	}

}
