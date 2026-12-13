package com.opsassistant.counting;

import java.time.LocalDate;

public record PeriodCount(int related, int total, int versionUnknown, LocalDate from, LocalDate to) {
}
