package com.opsassistant.issue;

import com.opsassistant.common.type.IssueOrigin;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface IssueRepository extends JpaRepository<Issue, String> {

	List<Issue> findByPackageId(String packageId);

	List<Issue> findByVisitorId(String visitorId);

	void deleteByVisitorId(String visitorId);

	List<Issue> findByPackageIdAndOriginInOrderById(String packageId, Collection<IssueOrigin> origins);

	/** 방문자 이슈를 같은 ID가 없을 때만 넣는다. 넣었으면 1, ID가 이미 있으면 0(기존 행은 그대로). */
	@Modifying(flushAutomatically = true)
	@Query(value = """
			insert into issue (id, package_id, title, summary, origin, visitor_id, created_at)
			values (:id, :packageId, :title, null, 'VISITOR', :visitorId, :createdAt)
			on conflict (id) do nothing""", nativeQuery = true)
	int insertVisitorIssueIfAbsent(String id, String packageId, String title, String visitorId, Instant createdAt);

	List<Issue> findByPackageIdAndVisitorIdAndOriginOrderById(String packageId, String visitorId, IssueOrigin origin);
}
