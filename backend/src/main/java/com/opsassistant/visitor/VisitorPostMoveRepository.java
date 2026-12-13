package com.opsassistant.visitor;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface VisitorPostMoveRepository extends JpaRepository<VisitorPostMove, Long> {

	List<VisitorPostMove> findByVisitorId(String visitorId);

	void deleteByVisitorId(String visitorId);

	@Query("""
			select m from VisitorPostMove m, Post p
			where p.id = m.postId and m.visitorId = :visitorId and p.packageId = :packageId""")
	List<VisitorPostMove> findByVisitorIdAndPackageId(String visitorId, String packageId);
}
