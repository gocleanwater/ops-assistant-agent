package com.opsassistant.draft;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DraftRepository extends JpaRepository<Draft, String> {

	List<Draft> findByIssueId(String issueId);
}
