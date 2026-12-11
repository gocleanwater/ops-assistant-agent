package com.opsassistant.replay;

import com.opsassistant.common.type.RunKind;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "run")
public class Run {

	@Id
	private String id;

	@Enumerated(EnumType.STRING)
	private RunKind kind;

	private String postId;

	private String prepCardId;

	private String model;

	private Instant executedAt;

	private int inputTokens;

	private int outputTokens;

	protected Run() {
	}

	public Run(String id, RunKind kind, String postId, String prepCardId, String model, Instant executedAt, int inputTokens, int outputTokens) {
		this.id = id;
		this.kind = kind;
		this.postId = postId;
		this.prepCardId = prepCardId;
		this.model = model;
		this.executedAt = executedAt;
		this.inputTokens = inputTokens;
		this.outputTokens = outputTokens;
	}

	public String getId() {
		return id;
	}

	public RunKind getKind() {
		return kind;
	}

	public String getPostId() {
		return postId;
	}

	public String getPrepCardId() {
		return prepCardId;
	}

	public String getModel() {
		return model;
	}

	public Instant getExecutedAt() {
		return executedAt;
	}

	public int getInputTokens() {
		return inputTokens;
	}

	public int getOutputTokens() {
		return outputTokens;
	}

}
