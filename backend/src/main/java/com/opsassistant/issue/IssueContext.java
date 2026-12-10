package com.opsassistant.issue;

import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.VisibleState;

/**
 * 조회 한 번에 쓰는 이슈 문맥. state는 방문자의 현재 상태이거나(basis = false) 고정 데이터만의 상태다(basis = true).
 * aggregate는 그 state로 IssueAggregator가 센 값이다.
 */
public record IssueContext(Issue issue, FixedSnapshot snapshot, VisibleState state, IssueAggregate aggregate,
		boolean basis) {

	public String issueId() {
		return issue.getId();
	}
}
