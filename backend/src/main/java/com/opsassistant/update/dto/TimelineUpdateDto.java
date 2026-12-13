package com.opsassistant.update.dto;

import com.opsassistant.common.type.PrepCardStatus;
import com.opsassistant.common.type.UpdateKind;
import com.opsassistant.common.type.UpdateStatus;
import java.time.LocalDate;
import java.util.List;

public record TimelineUpdateDto(String id, UpdateKind kind, String label, LocalDate baseDate,
		boolean baseDateEstimated, UpdateStatus status, boolean synthetic, Boolean releaseNoteRegistered,
		PrepCardStatus prepCardStatus, List<TimelineIssueDto> issues) {
}
