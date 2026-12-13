package com.opsassistant.visitor;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface VisitorRepository extends JpaRepository<Visitor, String> {

	/** 행이 없을 때만 만든다. 동시에 두 요청이 와도 한 행이다. */
	@Modifying
	@Query(value = """
			insert into visitor (id, first_seen_at, last_seen_at) values (:id, :now, :now)
			on conflict (id) do nothing""", nativeQuery = true)
	int insertIfAbsent(String id, Instant now);

	/** 있는 행의 last_seen_at이 staleBefore보다 오래됐을 때만 now로 고친다. 행을 만들지 않고, 고친 행 수(0 또는 1)를 돌려준다. */
	@Modifying
	@Query(value = "update visitor set last_seen_at = :now where id = :id and last_seen_at < :staleBefore",
			nativeQuery = true)
	int touchIfStale(String id, Instant now, Instant staleBefore);

	@Query("select v.id from Visitor v where v.lastSeenAt < :cutoff")
	java.util.List<String> findIdsLastSeenBefore(Instant cutoff);

	/** 되돌리기 횟수. 행이 없으면 빈 값(잠그지 않는다). */
	@Query("select v.resetCount from Visitor v where v.id = :id")
	Optional<Integer> findResetCountById(String id);

	/** SELECT … FOR UPDATE. 트랜잭션이 끝날 때까지 같은 방문자의 다른 쓰기 요청이 기다린다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select v from Visitor v where v.id = :id")
	Optional<Visitor> lockById(String id);
}
