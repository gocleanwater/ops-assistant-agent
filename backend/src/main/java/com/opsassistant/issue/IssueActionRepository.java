package com.opsassistant.issue;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IssueActionRepository extends JpaRepository<IssueAction, Long> {

	List<IssueAction> findByIssueIdOrderBySeq(String issueId);
}
