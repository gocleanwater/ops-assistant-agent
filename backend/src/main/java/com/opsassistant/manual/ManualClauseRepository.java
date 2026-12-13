package com.opsassistant.manual;

import com.opsassistant.common.type.ClauseKind;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ManualClauseRepository extends JpaRepository<ManualClause, String> {

	List<ManualClause> findByKindOrderById(ClauseKind kind);
}
