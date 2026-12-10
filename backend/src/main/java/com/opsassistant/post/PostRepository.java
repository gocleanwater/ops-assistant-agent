package com.opsassistant.post;

import com.opsassistant.counting.PostFact;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PostRepository extends JpaRepository<Post, String> {

	List<Post> findByPackageId(String packageId);

	List<Post> findByPackageIdAndSeedRoleOrderById(String packageId, com.opsassistant.common.type.SeedRole seedRole);

	/** 계산에 쓰는 글 목록. 본문(body)은 읽지 않는다. */
	@Query("""
			select new com.opsassistant.counting.PostFact(p.id, p.channel, p.market, p.lang, p.postedOn, p.appVersion,
			  p.seedRole)
			from Post p where p.packageId = :packageId order by p.id""")
	List<PostFact> findFactsByPackageId(String packageId);
}
