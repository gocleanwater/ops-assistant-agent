package com.opsassistant.counting;

import com.opsassistant.common.type.Urgency;
import java.time.LocalDate;

public record PostSortKey(String postId, Urgency urgency, LocalDate postedOn) {
}
