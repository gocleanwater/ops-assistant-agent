package com.opsassistant.issue;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 이슈를 가리키는 방문자 요청의 첫 단계: 가시성 검사(ERD 3.2) 뒤 집계. 없는 이슈, 재생하지 않은 PENDING_REPLAY 이슈,
 * 남의 VISITOR 이슈는 404 NOT_FOUND.
 */
@Component
public class IssueContextLoader {

	private final IssueRepository issues;
	private final FixedSnapshotProvider snapshots;
	private final VisibleStateService visibleStates;

	public IssueContextLoader(IssueRepository issues, FixedSnapshotProvider snapshots,
			VisibleStateService visibleStates) {
		this.issues = issues;
		this.snapshots = snapshots;
		this.visibleStates = visibleStates;
	}

	/** 방문자의 현재 소속(재생·정정 적용)으로 센 문맥. */
	@Transactional(readOnly = true)
	public IssueContext current(String issueId, String visitorId) {
		Issue issue = issues.findById(issueId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		VisibleState state = requireVisible(issue, visitorId);
		return build(issue, state, false);
	}

	/** 가시성은 방문자 기준으로 보고, 집계는 고정 데이터의 초기 소속으로 센 문맥(at=basis). */
	@Transactional(readOnly = true)
	public IssueContext basis(String issueId, String visitorId) {
		Issue issue = issues.findById(issueId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		requireVisible(issue, visitorId);
		return build(issue, visibleStates.basis(issue.getPackageId()), true);
	}

	private VisibleState requireVisible(Issue issue, String visitorId) {
		VisibleState state = visibleStates.forVisitor(issue.getPackageId(), visitorId);
		if (!state.isIssueVisible(issue.getId())) {
			throw new ApiException(ErrorCode.NOT_FOUND);
		}
		return state;
	}

	private IssueContext build(Issue issue, VisibleState state, boolean basis) {
		FixedSnapshot snapshot = snapshots.get(issue.getPackageId());
		return new IssueContext(issue, snapshot, state,
				IssueAggregator.aggregate(issue.getId(), state, snapshot, visibleStates.rules()), basis);
	}
}
