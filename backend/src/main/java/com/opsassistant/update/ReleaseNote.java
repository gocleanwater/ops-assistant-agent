package com.opsassistant.update;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "release_note")
public class ReleaseNote {

	@Id
	private String id;

	private String updateId;

	private int revision;

	private String contentHash;

	private boolean superseded;

	private boolean synthetic;

	protected ReleaseNote() {
	}

	public ReleaseNote(String id, String updateId, int revision, String contentHash, boolean superseded, boolean synthetic) {
		this.id = id;
		this.updateId = updateId;
		this.revision = revision;
		this.contentHash = contentHash;
		this.superseded = superseded;
		this.synthetic = synthetic;
	}

	public String getId() {
		return id;
	}

	public String getUpdateId() {
		return updateId;
	}

	public int getRevision() {
		return revision;
	}

	public String getContentHash() {
		return contentHash;
	}

	public boolean getSuperseded() {
		return superseded;
	}

	public boolean getSynthetic() {
		return synthetic;
	}

}
