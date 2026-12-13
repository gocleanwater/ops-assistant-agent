package com.opsassistant.seed.prompt;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.Market;
import java.time.LocalDate;

/** 프롬프트에 넘기는 글. 계정·제재·거래 기록과 긴급도는 두지 않는다(NFR-03, FR-48). */
public record PostInput(String postId, Channel channel, String lang, Market market, LocalDate postedOn,
		String appVersion, String body) {
}
