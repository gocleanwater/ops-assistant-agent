package com.opsassistant.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.config.OpsProperties.AdapterMode;
import com.opsassistant.seed.cli.SeedRunner;
import com.opsassistant.seed.guard.GuardedLlm;
import com.opsassistant.seed.guard.UsageSource;
import com.opsassistant.seed.guard.RetryingRag;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.support.EmbeddedPostgresConfig;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** ops.adapters=real 연결. 진짜 어댑터는 만들기만 하고 부르지 않는다(네트워크 없음). */
class RealAdapterConfigTests {

	/** @Import로만 쓴다(@TestConfiguration이면 다른 중첩 테스트에도 잡힌다). */
	static class NoSecrets {
		@Bean
		@Primary
		SecretEnv emptySecretEnv() {
			return Map.<String, String>of()::get;
		}
	}

	static class FakeSecrets {
		@Bean
		@Primary
		SecretEnv fakeSecretEnv() {
			return Map.of("ANTHROPIC_API_KEY", "test-key-not-real", "RAG_INTERNAL_TOKEN", "test-token-not-real")::get;
		}
	}

	@Nested
	@SpringBootTest
	@Import({EmbeddedPostgresConfig.class, FakeSecrets.class})
	class LiveModePorts {
		@Autowired ApplicationContext context;

		@Test
		void namedLivePortsUseGuardsWhileOrdinaryOperationsRemainForbidden() {
			assertThat(context.getBean("liveLlmPort")).isInstanceOf(GuardedLlm.class);
			assertThat(context.getBean("liveRagSearchPort")).isInstanceOf(RetryingRag.class);
			assertThat(context.getBean(LlmPort.class)).isInstanceOf(ForbiddenLlmAdapter.class);
			assertThat(context.getBean(RagSearchPort.class)).isInstanceOf(ForbiddenRagAdapter.class);
		}
	}

	@Nested
	@SpringBootTest
	@ActiveProfiles("seed")
	@Import({EmbeddedPostgresConfig.class, NoSecrets.class})
	class SeedProfileWithoutKeys {
		// 시드 명령 실행기가 컨텍스트 시작 때 명령을 돌리지 않게 바꿔 둔다.
		@MockitoBean SeedRunner seedRunner;
		@Autowired OpsProperties ops;
		@Autowired ApplicationContext context;

		@Test
		void seedProfileLoadsContextWithoutApiKey() {
			assertThat(ops.adapters()).isEqualTo(AdapterMode.REAL);
			assertThatThrownBy(() -> context.getBean(LlmPort.class))
					.rootCause().isInstanceOf(IllegalStateException.class).hasMessageContaining("ANTHROPIC_API_KEY");
			assertThatThrownBy(() -> context.getBean(RagSearchPort.class))
					.rootCause().isInstanceOf(IllegalStateException.class).hasMessageContaining("RAG_INTERNAL_TOKEN");
		}
	}

	@Nested
	@SpringBootTest(properties = "ops.adapters=real")
	@Import({EmbeddedPostgresConfig.class, FakeSecrets.class})
	class RealModeWithKeys {
		@Autowired ApplicationContext context;

		@Test
		void realModeWrapsAdaptersWithGuards() {
			// 재시도가 바깥, 예산이 안쪽: 시도마다 상한을 확인하고 시도마다 사용량을 센다(NFR-08).
			assertThat(context.getBean(LlmPort.class)).isInstanceOf(GuardedLlm.class);
			assertThat(context.getBean(RagSearchPort.class)).isInstanceOf(RetryingRag.class);
			UsageSource guard = (UsageSource) context.getBean(LlmPort.class);
			assertThat(guard.usage().totalCalls()).isZero();
			assertThat(guard.usage().limitReached()).isFalse();
		}
	}

	@Nested
	@SpringBootTest(properties = {"ops.adapters=real", "ops.llm-provider=cli"})
	@Import({EmbeddedPostgresConfig.class, NoSecrets.class})
	class RealModeWithCliProvider {
		@Autowired OpsProperties ops;
		@Autowired ApplicationContext context;

		@Test
		void cliProviderNeedsNoApiKeyAndKeepsGuards() {
			// CLI 어댑터는 만들 때 CLI를 부르지 않고 키도 읽지 않는다. 재시도·예산 가드는 API와 같다.
			assertThat(ops.llmProvider()).isEqualTo(OpsProperties.LlmProvider.CLI);
			assertThat(context.getBean(LlmPort.class)).isInstanceOf(GuardedLlm.class);
			assertThat(((UsageSource) context.getBean(LlmPort.class)).usage().totalCalls()).isZero();
		}
	}
}
