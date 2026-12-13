package com.opsassistant.seed.prompt;

import com.opsassistant.common.type.ChangeKind;

public record ChangeItemInput(String id, ChangeKind kind, String title, String description) {
}
