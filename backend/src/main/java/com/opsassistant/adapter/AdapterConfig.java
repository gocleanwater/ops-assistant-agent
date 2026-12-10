package com.opsassistant.adapter;

import com.opsassistant.adapter.claude.ClaudeLlmAdapter;
import com.opsassistant.adapter.fake.FakeLlmAdapter;
import com.opsassistant.adapter.fake.FakeRagAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.adapter.rag.HttpRagAdapter;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.seed.guard.BudgetGuard;
import com.opsassistant.seed.guard.GuardedLlm;
import com.opsassistant.seed.guard.RetryingRag;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.RagSearchPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/**
 * ops.adapters 값으로 외부 시스템 포트 구현을 고른다.
 * REAL이면 GuardedLlm = RetryingLlm(BudgetGuard(ClaudeLlmAdapter))와(재시도 시도마다 예산 확인·집계, NFR-08) RetryingRag(HttpRagAdapter)를 준다.
 * 포트 빈은 지연 생성이라, 포트를 실제로 주입받는 곳이 생길 때만 키·토큰이 필요하다(seed 프로필의 load 명령은 키 없이 돈다).
 * 포트를 쓰는 시드 명령은 {@code ObjectProvider}나 {@code @Lazy} 주입으로 받아야 load 명령이 계속 키 없이 돈다.
 */
@Configuration(proxyBeanMethods = false)
public class AdapterConfig {

	@Bean
	SecretEnv secretEnv() {
		return System::getenv;
	}

	@Bean
	@Lazy
	LlmPort llmPort(OpsProperties props, SecretEnv env) {
		return switch (props.adapters()) {
			case FORBIDDEN -> new ForbiddenLlmAdapter();
			case FAKE -> new FakeLlmAdapter();
			case REAL -> new GuardedLlm(
					new BudgetGuard(ClaudeLlmAdapter.fromEnvironment(props.model(), props.claudeTimeoutSec(), env),
							props.priceInputPerMtokUsd(), props.priceOutputPerMtokUsd(), props.budgetLimitUsd()),
					props.retryCount());
		};
	}

	@Bean
	@Lazy
	RagSearchPort ragSearchPort(OpsProperties props, SecretEnv env) {
		return switch (props.adapters()) {
			case FORBIDDEN -> new ForbiddenRagAdapter();
			case FAKE -> new FakeRagAdapter();
			case REAL -> new RetryingRag(
					HttpRagAdapter.fromEnvironment(props.ragBaseUrl(), props.ragTimeoutSec(), env), props.retryCount());
		};
	}
}
