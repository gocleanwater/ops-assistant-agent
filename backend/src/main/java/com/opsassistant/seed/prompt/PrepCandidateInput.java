package com.opsassistant.seed.prompt;

import com.opsassistant.counting.CountLine;
import java.util.List;

/**
 * 준비 카드 항목의 후보 이슈 한 건(기능명세서 3.6 Claude 입력). counts는 고정 데이터 기준 마켓별 전후 건수와 판정,
 * relatedChangeItem은 그 이슈의 관련 가능성 항목(없으면 null).
 */
public record PrepCandidateInput(String issueId, String title, String summary, List<CountLine> counts,
		ChangeItemInput relatedChangeItem) {
}
