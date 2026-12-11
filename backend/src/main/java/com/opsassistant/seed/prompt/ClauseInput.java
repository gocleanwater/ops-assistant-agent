package com.opsassistant.seed.prompt;

import com.opsassistant.common.type.InfoKey;

/** 매뉴얼 조항. infoKey는 REQUIRED_INFO 조항에만 있고 나머지는 null. */
public record ClauseInput(String clauseId, String number, String title, String body, InfoKey infoKey) {
}
