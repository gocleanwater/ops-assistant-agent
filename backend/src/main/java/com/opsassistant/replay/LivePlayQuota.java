package com.opsassistant.replay;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class LivePlayQuota {
	private final JdbcTemplate jdbc;
	private final TransactionTemplate tx;
	private final Clock clock;
	private final LivePlaySettings settings;

	LivePlayQuota(JdbcTemplate jdbc, TransactionTemplate tx, Clock clock, LivePlaySettings settings) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.clock = clock;
		this.settings = settings;
	}

	String reserve(String visitorId) {
		LocalDate day = clock.instant().atZone(ZoneId.of("Asia/Seoul")).toLocalDate();
		return tx.execute(status -> {
			jdbc.update("delete from live_play_daily_usage where usage_day < ?", day);
			if (!increment(day, "global", settings.globalDailyLimit())) {
				status.setRollbackOnly();
				return "서버 일일 실행 한도 도달";
			}
			if (!increment(day, visitorId, settings.visitorDailyLimit())) {
				status.setRollbackOnly();
				return "방문자 일일 실행 한도 도달";
			}
			return null;
		});
	}

	private boolean increment(LocalDate day, String key, int limit) {
		return limit > 0 && jdbc.update("""
				insert into live_play_daily_usage (usage_day, scope_id, attempts) values (?, ?, 1)
				on conflict (usage_day, scope_id) do update set attempts = live_play_daily_usage.attempts + 1
				where live_play_daily_usage.attempts < ?
				""", day, key, limit) == 1;
	}
}
