package com.opsassistant.visitor;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VisitorReleaseNoteRepository extends JpaRepository<VisitorReleaseNote, VisitorReleaseNoteId> {

	List<VisitorReleaseNote> findByIdVisitorId(String visitorId);

	void deleteByIdVisitorId(String visitorId);
}
