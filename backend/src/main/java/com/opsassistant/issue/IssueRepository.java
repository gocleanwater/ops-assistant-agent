package com.opsassistant.issue;

import com.opsassistant.common.type.IssueOrigin;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IssueRepository extends JpaRepository<Issue, String> {

	List<Issue> findByPackageId(String packageId);

	List<Issue> findByVisitorId(String visitorId);

	void deleteByVisitorId(String visitorId);

	List<Issue> findByPackageIdAndOriginInOrderById(String packageId, Collection<IssueOrigin> origins);

	List<Issue> findByPackageIdAndVisitorIdAndOriginOrderById(String packageId, String visitorId, IssueOrigin origin);
}
