package com.opsassistant.update;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChangeItemRepository extends JpaRepository<ChangeItem, String> {

	List<ChangeItem> findByUpdateId(String updateId);
}
