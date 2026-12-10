package com.opsassistant.post;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostRepository extends JpaRepository<Post, String> {

	List<Post> findByPackageId(String packageId);
}
