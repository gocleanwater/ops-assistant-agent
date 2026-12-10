package com.opsassistant.app;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppMarketRepository extends JpaRepository<AppMarket, AppMarketId> {

	List<AppMarket> findByIdPackageId(String packageId);
}
