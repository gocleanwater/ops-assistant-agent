package com.opsassistant.seed.port;

/** 서버 설정 누락. 변수 이름만 예외에 남기고 공개 문구는 정해진 두 값만 사용한다. */
public final class MissingCredential extends IllegalStateException {
	public enum Kind {
		RAG("RAG_INTERNAL_TOKEN", "백엔드에 RAG 인증 토큰 미설정"),
		CLAUDE("ANTHROPIC_API_KEY", "Claude API 모드에서 백엔드 API 키 미설정");

		private final String variable;
		private final String label;

		Kind(String variable, String label) {
			this.variable = variable;
			this.label = label;
		}
	}

	private final Kind kind;

	public MissingCredential(Kind kind) {
		super("환경 변수 " + kind.variable + "가 없습니다.");
		this.kind = kind;
	}

	public String publicLabel() {
		return kind.label;
	}
}
