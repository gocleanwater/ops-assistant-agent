package com.opsassistant.visitor;

import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
public record VisitorReplayId(String visitorId, String postId) implements Serializable {
}
