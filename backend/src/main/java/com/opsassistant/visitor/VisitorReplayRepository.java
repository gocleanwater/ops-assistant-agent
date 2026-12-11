package com.opsassistant.visitor;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface VisitorReplayRepository extends JpaRepository<VisitorReplay, VisitorReplayId> {

	List<VisitorReplay> findByIdVisitorId(String visitorId);

	void deleteByIdVisitorId(String visitorId);

	@Query("""
			select r from VisitorReplay r, Post p
			where p.id = r.id.postId and r.id.visitorId = :visitorId and p.packageId = :packageId""")
	List<VisitorReplay> findByVisitorIdAndPackageId(String visitorId, String packageId);
}
