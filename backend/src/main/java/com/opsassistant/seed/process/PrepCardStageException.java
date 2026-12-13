package com.opsassistant.seed.process;

import com.opsassistant.seed.SeedCommandException;

/**
 * 준비 카드 생성 실패(시드 처리 ⑥ 실패, 기능명세서 3.6). 다시 요청한 응답의 서술 칸에도 "예측"이 있을 때 던진다. 그 카드와 재생본은
 * 저장하지 않는다. 메시지에는 카드 ID만 넣고 응답 내용은 넣지 않는다.
 */
public class PrepCardStageException extends SeedCommandException {

	public PrepCardStageException(String message) {
		super(message);
	}
}
