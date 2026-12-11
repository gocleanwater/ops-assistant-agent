package com.opsassistant.issue;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IssueImpactRepository extends JpaRepository<IssueImpact, String> {
}
