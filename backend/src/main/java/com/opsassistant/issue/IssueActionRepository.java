package com.opsassistant.issue;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IssueActionRepository extends JpaRepository<IssueAction, Long> {

	List<IssueAction> findByIssueIdOrderBySeq(String issueId);

	/** 시드 처리 ④가 이슈를 다시 처리할 때 그 이슈의 다음 할 일을 바꾼다. */
	void deleteByIssueId(String issueId);
}
