package com.opsassistant.post;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PostSummaryRepository extends JpaRepository<PostSummary, String> {

	/** 판정은 있는데 요약이 없는 글(시드 처리 ⑦의 할 일). 글 ID 순. */
	@Query("""
			select p from Post p
			where exists (select 1 from PostJudgment j where j.postId = p.id)
			  and not exists (select 1 from PostSummary s where s.postId = p.id)
			order by p.id""")
	List<Post> findJudgedPostsWithoutSummary();
}
