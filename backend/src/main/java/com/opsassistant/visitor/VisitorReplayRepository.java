package com.opsassistant.visitor;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VisitorReplayRepository extends JpaRepository<VisitorReplay, VisitorReplayId> {

	List<VisitorReplay> findByIdVisitorId(String visitorId);

	void deleteByIdVisitorId(String visitorId);
}
