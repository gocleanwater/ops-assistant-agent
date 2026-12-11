package com.opsassistant.seed;

/** 시드 명령을 멈춘다. 메시지는 한국어 한 줄 사유이고 글 본문·원본 리뷰 ID를 넣지 않는다. 실행기는 종료 코드 1로 끝낸다. */
public class SeedCommandException extends RuntimeException {

	public SeedCommandException(String message) {
		super(message);
	}
}
