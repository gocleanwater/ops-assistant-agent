package com.opsassistant.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.RejectReason;
import com.opsassistant.common.type.StepName;
import org.junit.jupiter.api.Test;

class TypeLabelTests {

	@Test
	void rejectReasonLabelsMatchSpec() {
		assertThat(RejectReason.WRONG_ISSUE.label()).isEqualTo("이슈가 다름");
		assertThat(RejectReason.INSUFFICIENT_EVIDENCE.label()).isEqualTo("근거 부족");
		assertThat(RejectReason.WRONG_CONTENT.label()).isEqualTo("내용이 틀림");
		assertThat(RejectReason.NOT_NEEDED.label()).isEqualTo("필요 없음");
		assertThat(RejectReason.OTHER.label()).isEqualTo("기타");
		assertThat(RejectReason.values()).hasSize(5);
	}

	@Test
	void stepLabelsMatchSpec() {
		assertThat(StepName.TYPE.label()).isEqualTo("유형 판단");
		assertThat(StepName.CANDIDATES.label()).isEqualTo("후보 검색");
		assertThat(StepName.GROUPING.label()).isEqualTo("묶기 판단");
		assertThat(StepName.ISSUE_UPDATE.label()).isEqualTo("이슈 갱신");
		assertThat(StepName.IMPACT.label()).isEqualTo("영향 판단");
		assertThat(StepName.READ_NOTE.label()).isEqualTo("릴리스 노트 읽기");
		assertThat(StepName.FIND_ISSUES.label()).isEqualTo("지난 이슈 찾기");
		assertThat(StepName.PICK_BASIS.label()).isEqualTo("근거 고르기");
		assertThat(StepName.BUILD_CARD.label()).isEqualTo("카드 만들기");
		assertThat(StepName.values()).hasSize(9);
	}

	@Test
	void marketOrderJpFirst() {
		assertThat(Market.values()).containsExactly(Market.JP, Market.KR);
	}
}
