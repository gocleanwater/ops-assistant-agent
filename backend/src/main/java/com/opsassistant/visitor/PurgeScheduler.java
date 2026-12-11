package com.opsassistant.visitor;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 하루 한 번 보존 기간이 지난 방문자 상태를 지운다. 공개 서버(프로필 public)에서만 돈다. */
@Component
@Profile("!seed")
@EnableScheduling
public class PurgeScheduler {

	private final PurgeService purge;

	public PurgeScheduler(PurgeService purge) {
		this.purge = purge;
	}

	@Scheduled(cron = "0 30 3 * * *")
	public void run() {
		purge.purgeExpired();
	}
}
