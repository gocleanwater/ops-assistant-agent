package com.opsassistant.seed.load;

/** 시드 적재를 멈추는 이유. 메시지에는 글 본문과 구글 플레이 리뷰 ID를 넣지 않는다(행 번호와 내부 ID만). */
public class SeedLoadException extends RuntimeException {

	public SeedLoadException(String reason) {
		super(reason);
	}
}
