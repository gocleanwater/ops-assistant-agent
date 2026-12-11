package com.opsassistant.visitor;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 방문자 상태를 바꾸는 요청의 첫 단계(05-backend-plan 3.5). visitor 행이 없으면 만들고 그 행을 잠근 뒤 last_seen_at을 고친다.
 * 같은 방문자의 쓰기 요청은 이 잠금으로 줄을 선다. 반드시 쓰기 트랜잭션 안에서 부른다.
 */
@Service
public class VisitorService {

	private final VisitorRepository visitors;
	private final Clock clock;

	public VisitorService(VisitorRepository visitors, Clock clock) {
		this.visitors = visitors;
		this.clock = clock;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public Visitor lock(String visitorId) {
		Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
		visitors.insertIfAbsent(visitorId, now);
		Visitor visitor = visitors.lockById(visitorId)
				.orElseThrow(() -> new IllegalStateException("visitor row missing after insert"));
		visitor.setLastSeenAt(now);
		return visitor;
	}
}
