package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.InfoKey;
import java.util.Set;

/** manual_clause 중 kind = REQUIRED_INFO 조항 하나. label = 조항 제목. */
public record RequiredInfoRule(InfoKey infoKey, String clauseId, String label, Set<Channel> targetChannels) {
}
