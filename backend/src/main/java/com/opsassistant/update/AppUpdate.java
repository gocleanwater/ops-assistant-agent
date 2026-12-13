package com.opsassistant.update;

import com.opsassistant.common.type.UpdateKind;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

@Entity
@Table(name = "app_update")
public class AppUpdate {

	@Id
	private String id;

	private String packageId;

	@Enumerated(EnumType.STRING)
	private UpdateKind kind;

	private String label;

	private LocalDate baseDate;

	private boolean baseDateEstimated;

	private LocalDate firstSeenOn;

	private boolean planned;

	private boolean synthetic;

	protected AppUpdate() {
	}

	public AppUpdate(String id, String packageId, UpdateKind kind, String label, LocalDate baseDate, boolean baseDateEstimated, LocalDate firstSeenOn, boolean planned, boolean synthetic) {
		this.id = id;
		this.packageId = packageId;
		this.kind = kind;
		this.label = label;
		this.baseDate = baseDate;
		this.baseDateEstimated = baseDateEstimated;
		this.firstSeenOn = firstSeenOn;
		this.planned = planned;
		this.synthetic = synthetic;
	}

	public String getId() {
		return id;
	}

	public String getPackageId() {
		return packageId;
	}

	public UpdateKind getKind() {
		return kind;
	}

	public String getLabel() {
		return label;
	}

	public LocalDate getBaseDate() {
		return baseDate;
	}

	public boolean getBaseDateEstimated() {
		return baseDateEstimated;
	}

	public LocalDate getFirstSeenOn() {
		return firstSeenOn;
	}

	public boolean getPlanned() {
		return planned;
	}

	public boolean getSynthetic() {
		return synthetic;
	}

}
