package com.opsassistant.post;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostInfoCheckRepository extends JpaRepository<PostInfoCheck, PostInfoCheckId> {

	List<PostInfoCheck> findByIdPostId(String postId);
}
