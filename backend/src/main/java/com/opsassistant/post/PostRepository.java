package com.opsassistant.post;

import com.opsassistant.counting.PostFact;
import java.util.Collection;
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

	/** 초기 글(INITIAL)로 적재한 리뷰의 원본 리뷰 ID 전부(시드 추가 적재의 확정표 검사용). 밖으로 내보내지 않는다. */
	@Query("select p.sourceRef from Post p where p.sourceRef is not null"
			+ " and p.seedRole = com.opsassistant.common.type.SeedRole.INITIAL")
	List<String> findInitialSourceRefs();

	/** 글 ID와 본문 길이(문자 수). 본문 자체는 읽지 않는다. 행은 [String id, Integer length]. */
	@Query("select p.id, length(p.body) from Post p where p.id in :ids")
	List<Object[]> findBodyLengths(Collection<String> ids);
}
