package com.opsassistant.replay;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RunStepRepository extends JpaRepository<RunStep, RunStepId> {

	List<RunStep> findByIdRunIdOrderByIdSeq(String runId);
}
