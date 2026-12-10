package com.opsassistant.common.type;

public enum RejectReason {
	WRONG_ISSUE("이슈가 다름"),
	INSUFFICIENT_EVIDENCE("근거 부족"),
	WRONG_CONTENT("내용이 틀림"),
	NOT_NEEDED("필요 없음"),
	OTHER("기타");

	private final String label;

	RejectReason(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}
}
