package com.opsassistant.common.type;

public enum StepName {
	TYPE("유형 판단"),
	CANDIDATES("후보 검색"),
	GROUPING("묶기 판단"),
	ISSUE_UPDATE("이슈 갱신"),
	IMPACT("영향 판단"),
	READ_NOTE("릴리스 노트 읽기"),
	FIND_ISSUES("지난 이슈 찾기"),
	PICK_BASIS("근거 고르기"),
	BUILD_CARD("카드 만들기");

	private final String label;

	StepName(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}
}
