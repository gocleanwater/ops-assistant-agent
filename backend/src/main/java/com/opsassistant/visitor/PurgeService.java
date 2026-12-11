package com.opsassistant.visitor;

import com.opsassistant.config.OpsProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** 보존 기간(ops.visitor-retention-days)보다 오래 오지 않은 방문자의 상태와 방문자 행을 지운다(NFR-06). */
@Service
public class PurgeService {

	private static final Logger log = LoggerFactory.getLogger(PurgeService.class);

	private final VisitorRepository visitors;
	private final ResetService reset;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate tx;
	private final OpsProperties ops;
	private final Clock clock;

	public PurgeService(VisitorRepository visitors, ResetService reset, JdbcTemplate jdbc, TransactionTemplate tx,
			OpsProperties ops, Clock clock) {
		this.visitors = visitors;
		this.reset = reset;
		this.jdbc = jdbc;
		this.tx = tx;
		this.ops = ops;
		this.clock = clock;
	}

	/** 지운 방문자 수를 돌려준다. 방문자마다 한 트랜잭션이라 중간에 실패해도 이미 지운 것은 남는다. */
	public int purgeExpired() {
		Instant cutoff = Instant.now(clock).minus(ops.visitorRetentionDays(), ChronoUnit.DAYS);
		List<String> ids = visitors.findIdsLastSeenBefore(cutoff);
		int purged = 0;
		for (String id : ids) {
			Boolean done = tx.execute(status -> {
				// 잠근 뒤 다시 본다: 그 사이 방문자가 돌아왔으면 남긴다.
				Visitor v = visitors.lockById(id).orElse(null);
				if (v == null || !v.getLastSeenAt().isBefore(cutoff)) {
					return false;
				}
				reset.eraseState(id);
				jdbc.update("delete from visitor where id = ?", id);
				return true;
			});
			if (Boolean.TRUE.equals(done)) {
				purged++;
			}
		}
		log.info("보존 기간({}일)이 지난 방문자 상태를 {}명 지웠습니다.", ops.visitorRetentionDays(), purged);
		return purged;
	}
}
