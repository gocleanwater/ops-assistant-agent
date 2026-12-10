package com.opsassistant.issue;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IssueRepository extends JpaRepository<Issue, String> {

	List<Issue> findByPackageId(String packageId);

	List<Issue> findByVisitorId(String visitorId);

	void deleteByVisitorId(String visitorId);
}
