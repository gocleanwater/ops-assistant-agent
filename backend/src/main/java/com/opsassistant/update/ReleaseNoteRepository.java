package com.opsassistant.update;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReleaseNoteRepository extends JpaRepository<ReleaseNote, String> {

	List<ReleaseNote> findByUpdateId(String updateId);
}
