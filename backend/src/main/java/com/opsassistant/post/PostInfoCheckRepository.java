package com.opsassistant.post;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PostInfoCheckRepository extends JpaRepository<PostInfoCheck, PostInfoCheckId> {

	List<PostInfoCheck> findByIdPostId(String postId);

	@Query("select c from PostInfoCheck c, Post p where p.id = c.id.postId and p.packageId = :packageId")
	List<PostInfoCheck> findByPackageId(String packageId);
}
