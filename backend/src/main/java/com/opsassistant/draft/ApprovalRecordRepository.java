package com.opsassistant.draft;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalRecordRepository extends JpaRepository<ApprovalRecord, Long> {

	List<ApprovalRecord> findByVisitorId(String visitorId);

	void deleteByVisitorId(String visitorId);
}
