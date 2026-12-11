package com.opsassistant.support;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import javax.sql.DataSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 테스트용 내장 PostgreSQL. JVM당 한 번만 띄우고 모든 @SpringBootTest가 공유한다.
 * 사용: 테스트 클래스에 @Import(EmbeddedPostgresConfig.class).
 */
@TestConfiguration(proxyBeanMethods = false)
public class EmbeddedPostgresConfig {

	private static final EmbeddedPostgres POSTGRES = start();

	private static EmbeddedPostgres start() {
		try {
			EmbeddedPostgres pg = EmbeddedPostgres.builder().start();
			Runtime.getRuntime().addShutdownHook(new Thread(() -> {
				try {
					pg.close();
				} catch (IOException ignored) {
					// 종료 중 정리 실패는 무시한다.
				}
			}));
			return pg;
		} catch (IOException e) {
			throw new IllegalStateException("내장 PostgreSQL을 시작하지 못했다", e);
		}
	}

	@Bean
	@Primary
	public DataSource dataSource() {
		return POSTGRES.getPostgresDatabase();
	}
}
