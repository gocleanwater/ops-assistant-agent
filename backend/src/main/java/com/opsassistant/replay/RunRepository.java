package com.opsassistant.replay;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RunRepository extends JpaRepository<Run, String> {

	Optional<Run> findByPostId(String postId);

	Optional<Run> findByPrepCardId(String prepCardId);
}
