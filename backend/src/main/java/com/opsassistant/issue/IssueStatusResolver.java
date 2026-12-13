package com.opsassistant.issue;

import com.opsassistant.common.type.IssueStatus;
import com.opsassistant.draft.ApprovalRecordRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 이슈 상태. 지금은 OPEN과 TICKET_APPROVED만 만든다(RESOLVED, ANSWERED는 2순위). */
@Component
public class IssueStatusResolver {

	private final ApprovalRecordRepository approvals;

	public IssueStatusResolver(ApprovalRecordRepository approvals) {
		this.approvals = approvals;
	}

	public IssueStatus resolve(String issueId, String visitorId) {
		return resolveAll(List.of(issueId), visitorId).get(issueId);
	}

	/** 한 번의 쿼리로 여러 이슈의 상태를 구한다. */
	@Transactional(readOnly = true)
	public Map<String, IssueStatus> resolveAll(Collection<String> issueIds, String visitorId) {
		Map<String, IssueStatus> result = new HashMap<>();
		issueIds.forEach(id -> result.put(id, IssueStatus.OPEN));
		if (issueIds.isEmpty()) {
			return result;
		}
		approvals.findTicketApprovedIssueIds(visitorId, issueIds)
				.forEach(id -> result.put(id, IssueStatus.TICKET_APPROVED));
		return result;
	}
}
