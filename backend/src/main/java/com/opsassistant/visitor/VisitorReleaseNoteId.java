package com.opsassistant.visitor;

import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
public record VisitorReleaseNoteId(String visitorId, String updateId) implements Serializable {
}
