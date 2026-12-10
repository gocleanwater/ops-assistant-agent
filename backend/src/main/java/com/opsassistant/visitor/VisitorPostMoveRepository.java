package com.opsassistant.visitor;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VisitorPostMoveRepository extends JpaRepository<VisitorPostMove, Long> {

	List<VisitorPostMove> findByVisitorId(String visitorId);

	void deleteByVisitorId(String visitorId);
}
