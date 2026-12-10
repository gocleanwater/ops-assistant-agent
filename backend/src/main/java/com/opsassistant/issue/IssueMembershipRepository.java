package com.opsassistant.issue;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface IssueMembershipRepository extends JpaRepository<IssueMembership, String> {

	List<IssueMembership> findByIssueId(String issueId);

	@Query("select m from IssueMembership m, Post p where p.id = m.postId and p.packageId = :packageId")
	List<IssueMembership> findByPackageId(String packageId);
}
