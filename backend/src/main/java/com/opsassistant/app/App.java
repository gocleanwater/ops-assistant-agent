package com.opsassistant.app;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "app")
public class App {

	@Id
	private String packageId;

	private String nameKo;

	private String nameJa;

	private boolean processed;

	protected App() {
	}

	public App(String packageId, String nameKo, String nameJa, boolean processed) {
		this.packageId = packageId;
		this.nameKo = nameKo;
		this.nameJa = nameJa;
		this.processed = processed;
	}

	public String getPackageId() {
		return packageId;
	}

	public String getNameKo() {
		return nameKo;
	}

	public String getNameJa() {
		return nameJa;
	}

	public boolean getProcessed() {
		return processed;
	}

}
