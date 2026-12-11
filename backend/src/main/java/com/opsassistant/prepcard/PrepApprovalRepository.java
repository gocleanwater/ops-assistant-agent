package com.opsassistant.prepcard;

import com.opsassistant.draft.ApprovalRecord;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** approval_record 중 준비 카드 항목(PREP_ITEM) 기록을 읽는 쪽. 초안 기록은 draft.ApprovalRecordRepository가 맡는다. */
public interface PrepApprovalRepository extends JpaRepository<ApprovalRecord, Long> {

	/** 그 방문자의 유효한(superseded = false) 항목 기록. 항목마다 많아야 한 행이다(부분 유일 색인). */
	List<ApprovalRecord> findByVisitorIdAndPrepCardItemIdInAndSupersededFalse(String visitorId,
			Collection<String> prepCardItemIds);
}
