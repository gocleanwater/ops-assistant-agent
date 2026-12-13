package com.opsassistant.prepcard;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PrepCardRepository extends JpaRepository<PrepCard, String> {

	Optional<PrepCard> findByReleaseNoteId(String releaseNoteId);
}
