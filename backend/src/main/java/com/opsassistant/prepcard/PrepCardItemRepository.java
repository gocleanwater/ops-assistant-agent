package com.opsassistant.prepcard;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PrepCardItemRepository extends JpaRepository<PrepCardItem, String> {

	List<PrepCardItem> findByCardIdOrderBySeq(String cardId);
}
