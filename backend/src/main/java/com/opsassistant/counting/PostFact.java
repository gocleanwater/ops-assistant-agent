package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.SeedRole;
import java.time.LocalDate;

/** 계산에 쓰는 글 한 건. market은 REVIEW만 있고 INQUIRY는 null. appVersion이 null이거나 공백이면 "버전 미상". */
public record PostFact(String id, Channel channel, Market market, String lang, LocalDate postedOn,
		String appVersion, SeedRole seedRole) {

	public boolean versionUnknown() {
		return appVersion == null || appVersion.isBlank();
	}
}
