package com.opsassistant.counting;

import com.opsassistant.common.type.OutOfRangeReason;
import com.opsassistant.common.type.Verdict;

public record VerdictResult(Verdict verdict, OutOfRangeReason reason) {
}
