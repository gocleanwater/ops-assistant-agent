package com.opsassistant.counting;

import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;

/** 글과 필수 정보의 확인 결과(post_info_check). */
public record InfoCheckFact(String postId, InfoKey infoKey, InfoStatus status) {
}
