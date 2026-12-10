package com.opsassistant.visitor;

import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
public record VisitorResolutionId(String visitorId, String issueId) implements Serializable {
}
