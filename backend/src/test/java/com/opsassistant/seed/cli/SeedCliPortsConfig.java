package com.opsassistant.seed.cli;

import com.opsassistant.seed.guard.BudgetGuard;
import com.opsassistant.seed.guard.UsageSource;
import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.support.ScriptedLlm;
import com.opsassistant.support.ScriptedRag;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 시드 명령 테스트의 포트. Claude 포트는 진짜 {@link BudgetGuard}가 {@link ScriptedLlm}을 바로 감싼 것이라(seed 모드의 GuardedLlm에서 재시도만 뺀 모양)
 * 호출 수·토큰·예산 상한을 그대로 볼 수 있다. 테스트마다 {@link Ports#reset}으로 새 대본과 새 상한을 쓴다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class SeedCliPortsConfig {

	static final BigDecimal PRICE_IN = BigDecimal.valueOf(4);
	static final BigDecimal PRICE_OUT = BigDecimal.valueOf(20);

	public static class Ports {
		private volatile ScriptedLlm llm;
		private volatile ScriptedRag rag;
		private volatile BudgetGuard guard;

		Ports() {
			reset(null);
		}

		/** 새 대본. limitUsd가 null이면 예산 상한 없음. */
		public void reset(BigDecimal limitUsd) {
			ScriptedLlm fresh = new ScriptedLlm();
			llm = fresh;
			rag = new ScriptedRag();
			guard = new BudgetGuard(fresh, PRICE_IN, PRICE_OUT, limitUsd);
		}

		/** 대본은 그대로 두고 예산 상한만 새로 건다(누적 사용량도 0부터). */
		public void newGuard(BigDecimal limitUsd) {
			guard = new BudgetGuard(llm, PRICE_IN, PRICE_OUT, limitUsd);
		}

		public ScriptedLlm llm() {
			return llm;
		}

		public ScriptedRag rag() {
			return rag;
		}

		BudgetGuard guard() {
			return guard;
		}
	}

	/** 지금의 BudgetGuard로 넘기는 Claude 포트. seed 모드처럼 사용량을 읽을 수 있다. */
	static class GuardedPort implements LlmPort, UsageSource {
		private final Ports ports;

		GuardedPort(Ports ports) {
			this.ports = ports;
		}

		@Override
		public LlmReply call(LlmCall call) {
			return ports.guard().call(call);
		}

		@Override
		public BudgetGuard.Usage usage() {
			return ports.guard().usage();
		}
	}

	@Bean
	Ports seedCliPorts() {
		return new Ports();
	}

	@Bean
	@Primary
	LlmPort seedCliLlmPort(Ports ports) {
		return new GuardedPort(ports);
	}

	@Bean
	@Primary
	RagSearchPort seedCliRagPort(Ports ports) {
		return new RagSearchPort() {
			@Override
			public List<PostHit> searchPosts(String text, String packageId, int topK, List<String> excludePostIds) {
				return ports.rag().searchPosts(text, packageId, topK, excludePostIds);
			}

			@Override
			public List<ClauseHit> searchManual(String query, int topK) {
				return ports.rag().searchManual(query, topK);
			}

			@Override
			public RagHealth health() {
				return ports.rag().health();
			}
		};
	}
}
