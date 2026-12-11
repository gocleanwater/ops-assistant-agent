package com.opsassistant.replay;

import com.opsassistant.common.type.StepName;
import com.opsassistant.common.type.StepStatus;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

@Entity
@Table(name = "run_step")
public class RunStep {

	@EmbeddedId
	private RunStepId id;

	@Enumerated(EnumType.STRING)
	private StepName step;

	@Enumerated(EnumType.STRING)
	private StepStatus status;

	private String summary;

	private int gapMs;

	protected RunStep() {
	}

	public RunStep(String runId, int seq, StepName step, StepStatus status, String summary, int gapMs) {
		this.id = new RunStepId(runId, seq);
		this.step = step;
		this.status = status;
		this.summary = summary;
		this.gapMs = gapMs;
	}

	public String getRunId() {
		return id.runId();
	}

	public int getSeq() {
		return id.seq();
	}

	public StepName getStep() {
		return step;
	}

	public StepStatus getStatus() {
		return status;
	}

	public String getSummary() {
		return summary;
	}

	public int getGapMs() {
		return gapMs;
	}

	public RunStepId getId() {
		return id;
	}

}
