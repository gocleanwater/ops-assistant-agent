package com.opsassistant.visitor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 방문자 상태를 바꾸는 요청의 첫 단계(05-backend-plan 3.5). visitor 행이 없으면 만들고 그 행을 잠근 뒤 last_seen_at을 고친다.
 * 같은 방문자의 쓰기 요청은 이 잠금으로 줄을 선다. 반드시 쓰기 트랜잭션 안에서 부른다.
 */
@Service
public class VisitorService {

	/** 읽기 요청이 last_seen_at을 고치는 최소 간격. */
	static final Duration TOUCH_INTERVAL = Duration.ofHours(1);

	private final VisitorRepository visitors;
	private final Clock clock;

	public VisitorService(VisitorRepository visitors, Clock clock) {
		this.visitors = visitors;
		this.clock = clock;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public Visitor lock(String visitorId) {
		Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
		Visitor visitor = insertAndLock(visitorId, now)
				// 넣기와 잠금 사이에 정리 작업이 행을 지웠으면 한 번 더 넣는다.
				.or(() -> insertAndLock(visitorId, now))
				.orElseThrow(() -> new IllegalStateException("visitor row missing after insert"));
		visitor.setLastSeenAt(now);
		return visitor;
	}

	/**
	 * 읽기 요청에서 부른다. 이미 있는 방문자 행의 last_seen_at을 많아야 한 시간에 한 번 고쳐, 읽기만 하는 방문자의 상태가 보존 기간 정리
	 * ({@link PurgeService})에 지워지지 않게 한다. 행을 만들지 않고 방문자 잠금도 잡지 않는다(조건부 UPDATE 한 번).
	 */
	@Transactional
	public void touch(String visitorId) {
		Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
		visitors.touchIfStale(visitorId, now, now.minus(TOUCH_INTERVAL));
	}

	private Optional<Visitor> insertAndLock(String visitorId, Instant now) {
		visitors.insertIfAbsent(visitorId, now);
		return visitors.lockById(visitorId);
	}
}
