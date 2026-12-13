package com.opsassistant.draft;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ApprovalRecordRepository extends JpaRepository<ApprovalRecord, Long> {

	List<ApprovalRecord> findByVisitorId(String visitorId);

	void deleteByVisitorId(String visitorId);

	/** 그 방문자의 유효한(superseded = false) 초안 기록. 초안마다 많아야 한 행이다(부분 유일 색인). */
	List<ApprovalRecord> findByVisitorIdAndDraftIdInAndSupersededFalse(String visitorId, Collection<String> draftIds);

	/** 그 방문자가 유효하게(superseded = false) 승인한 TICKET 초안이 있는 이슈 ID. */
	@Query("""
			select distinct d.issueId from ApprovalRecord a, Draft d
			where d.id = a.draftId and a.visitorId = :visitorId and a.superseded = false
			  and a.action = com.opsassistant.common.type.DecisionAction.APPROVE
			  and d.kind = com.opsassistant.common.type.DraftKind.TICKET and d.issueId in :issueIds""")
	List<String> findTicketApprovedIssueIds(String visitorId, Collection<String> issueIds);
}
