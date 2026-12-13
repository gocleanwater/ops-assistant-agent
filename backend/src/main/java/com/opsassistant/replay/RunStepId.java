package com.opsassistant.replay;

import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
public record RunStepId(String runId, int seq) implements Serializable {
}
