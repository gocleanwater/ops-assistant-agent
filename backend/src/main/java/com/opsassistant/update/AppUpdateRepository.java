package com.opsassistant.update;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUpdateRepository extends JpaRepository<AppUpdate, String> {

	List<AppUpdate> findByPackageId(String packageId);
}
