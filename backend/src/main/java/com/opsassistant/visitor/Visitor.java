package com.opsassistant.visitor;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "visitor")
public class Visitor {

	@Id
	private String id;

	private Instant firstSeenAt;

	private Instant lastSeenAt;

	/** 되돌리기 횟수(FR-37). 재생 스트림이 반영 직전에 비교한다. */
	private int resetCount;

	protected Visitor() {
	}

	public Visitor(String id, Instant firstSeenAt, Instant lastSeenAt) {
		this.id = id;
		this.firstSeenAt = firstSeenAt;
		this.lastSeenAt = lastSeenAt;
	}

	public String getId() {
		return id;
	}

	public Instant getFirstSeenAt() {
		return firstSeenAt;
	}

	public Instant getLastSeenAt() {
		return lastSeenAt;
	}

	public void setLastSeenAt(Instant lastSeenAt) {
		this.lastSeenAt = lastSeenAt;
	}

	public int getResetCount() {
		return resetCount;
	}

	public void incrementResetCount() {
		this.resetCount++;
	}

}
