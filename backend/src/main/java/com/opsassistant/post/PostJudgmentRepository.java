package com.opsassistant.post;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostJudgmentRepository extends JpaRepository<PostJudgment, String> {

	List<PostJudgment> findByIssueId(String issueId);
}
