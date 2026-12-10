package com.opsassistant.issue;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IssueMembershipRepository extends JpaRepository<IssueMembership, String> {

	List<IssueMembership> findByIssueId(String issueId);
}
