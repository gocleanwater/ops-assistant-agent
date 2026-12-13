package com.opsassistant.counting;

import com.opsassistant.common.type.Urgency;

public record IssueSortKey(String issueId, Urgency urgency, int postCount) {
}
