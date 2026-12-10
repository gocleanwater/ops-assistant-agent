package com.opsassistant.post;

import com.opsassistant.counting.JudgmentFact;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PostJudgmentRepository extends JpaRepository<PostJudgment, String> {

	List<PostJudgment> findByIssueId(String issueId);

	@Query("""
			select new com.opsassistant.counting.JudgmentFact(j.postId, j.result, j.holdReason, j.issueId, j.typeLabel,
			  j.urgency)
			from PostJudgment j, Post p where p.id = j.postId and p.packageId = :packageId""")
	List<JudgmentFact> findFactsByPackageId(String packageId);
}
