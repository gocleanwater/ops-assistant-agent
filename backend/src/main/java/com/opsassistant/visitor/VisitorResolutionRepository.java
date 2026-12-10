package com.opsassistant.visitor;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VisitorResolutionRepository extends JpaRepository<VisitorResolution, VisitorResolutionId> {

	List<VisitorResolution> findByIdVisitorId(String visitorId);

	void deleteByIdVisitorId(String visitorId);
}
