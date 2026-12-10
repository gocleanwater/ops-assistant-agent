package com.opsassistant.update;

import com.opsassistant.common.type.ChangeKind;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "change_item")
public class ChangeItem {

	@Id
	private String id;

	private String updateId;

	private String releaseNoteId;

	@Enumerated(EnumType.STRING)
	private ChangeKind kind;

	private String title;

	private String description;

	private boolean synthetic;

	protected ChangeItem() {
	}

	public ChangeItem(String id, String updateId, String releaseNoteId, ChangeKind kind, String title, String description, boolean synthetic) {
		this.id = id;
		this.updateId = updateId;
		this.releaseNoteId = releaseNoteId;
		this.kind = kind;
		this.title = title;
		this.description = description;
		this.synthetic = synthetic;
	}

	public String getId() {
		return id;
	}

	public String getUpdateId() {
		return updateId;
	}

	public String getReleaseNoteId() {
		return releaseNoteId;
	}

	public ChangeKind getKind() {
		return kind;
	}

	public String getTitle() {
		return title;
	}

	public String getDescription() {
		return description;
	}

	public boolean getSynthetic() {
		return synthetic;
	}

}
