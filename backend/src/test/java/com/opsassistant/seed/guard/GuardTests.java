package com.opsassistant.seed.guard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class GuardTests {

	static final BigDecimal IN = new BigDecimal("4");
	static final BigDecimal OUT = new BigDecimal("20");

	static LlmCall call(CallType type) {
		return new LlmCall(type, "s", "u", "{}", 100);
	}

	/** 처음 failures번은 PortCallException, 그 뒤는 정상 응답. */
	static class FlakyLlm implements LlmPort {
		final AtomicInteger calls = new AtomicInteger();
		final int failures;

		FlakyLlm(int failures) {
			this.failures = failures;
		}

		@Override
		public LlmReply call(LlmCall call) {
			if (calls.incrementAndGet() <= failures) {
				throw new PortCallException("시간 초과", null);
			}
			return new LlmReply(JsonMapper.builder().build().readTree("{\"ok\":true}"), 10, 5, "m");
		}
	}

	static class FlakyRag implements RagSearchPort {
		final AtomicInteger calls = new AtomicInteger();
		final int failures;

		FlakyRag(int failures) {
			this.failures = failures;
		}

		private void maybeFail() {
			if (calls.incrementAndGet() <= failures) {
				throw new PortCallException("HTTP 503", null);
			}
		}

		@Override
		public List<PostHit> searchPosts(String text, String packageId, int topK, List<String> excludePostIds) {
			maybeFail();
			return List.of(new PostHit("R-1", 0.9));
		}

		@Override
		public List<ClauseHit> searchManual(String query, int topK) {
			maybeFail();
			return List.of(new ClauseHit("c#M-01", 0.7));
		}

		@Override
		public RagHealth health() {
			maybeFail();
			return new RagHealth("ok", 1, 1, "e", Instant.EPOCH);
		}
	}

	/** 호출마다 정해 둔 토큰 수를 돌려주는 가짜 Claude. */
	static class TokenLlm implements LlmPort {
		final Deque<int[]> script = new ArrayDeque<>();
		final List<LlmCall> calls = new ArrayList<>();

		TokenLlm add(int in, int out) {
			script.add(new int[] {in, out});
			return this;
		}

		int callCount() {
			return calls.size();
		}

		@Override
		public LlmReply call(LlmCall call) {
			calls.add(call);
			int[] t = script.poll();
			if (t == null) {
				throw new AssertionError("대본에 없는 호출");
			}
			return new LlmReply(JsonMapper.builder().build().readTree("{\"a\":1}"), t[0], t[1], "m");
		}
	}

	// ---------- 재시도 ----------

	@Test
	void retryOnceThenFail() {
		FlakyLlm alwaysFails = new FlakyLlm(Integer.MAX_VALUE);
		assertThatThrownBy(() -> new RetryingLlm(alwaysFails, 1, 0).call(call(CallType.SUMMARY)))
				.isInstanceOf(PortCallException.class);
		assertThat(alwaysFails.calls.get()).isEqualTo(2);

		FlakyLlm failsOnce = new FlakyLlm(1);
		assertThat(new RetryingLlm(failsOnce, 1, 0).call(call(CallType.SUMMARY)).json().get("ok").asBoolean()).isTrue();
		assertThat(failsOnce.calls.get()).isEqualTo(2);

		FlakyRag ragAlways = new FlakyRag(Integer.MAX_VALUE);
		RetryingRag rag = new RetryingRag(ragAlways, 1, 0);
		assertThatThrownBy(() -> rag.searchPosts("t", "p", 8, List.of())).isInstanceOf(PortCallException.class);
		assertThat(ragAlways.calls.get()).isEqualTo(2);
		assertThatThrownBy(() -> rag.searchManual("q", 6)).isInstanceOf(PortCallException.class);
		assertThatThrownBy(rag::health).isInstanceOf(PortCallException.class);
		assertThat(ragAlways.calls.get()).isEqualTo(6);

		FlakyRag ragOnce = new FlakyRag(1);
		assertThat(new RetryingRag(ragOnce, 1, 0).searchManual("q", 6)).hasSize(1);
		assertThat(ragOnce.calls.get()).isEqualTo(2);
	}

	@Test
	void retryCountZeroMeansNoRetry() {
		FlakyLlm llm = new FlakyLlm(1);
		assertThatThrownBy(() -> new RetryingLlm(llm, 0, 0).call(call(CallType.SUMMARY)))
				.isInstanceOf(PortCallException.class);
		assertThat(llm.calls.get()).isEqualTo(1);

		FlakyRag rag = new FlakyRag(1);
		assertThatThrownBy(() -> new RetryingRag(rag, 0, 0).health()).isInstanceOf(PortCallException.class);
		assertThat(rag.calls.get()).isEqualTo(1);
	}

	@Test
	void retryDoesNotRetryOtherExceptions() {
		AtomicInteger calls = new AtomicInteger();
		LlmPort broken = c -> {
			calls.incrementAndGet();
			throw new BudgetExceededException("예산 상한 도달");
		};
		assertThatThrownBy(() -> new RetryingLlm(broken, 3, 0).call(call(CallType.SUMMARY)))
				.isInstanceOf(BudgetExceededException.class);
		assertThat(calls.get()).isEqualTo(1);
	}

	@Test
	void retryBackoffDoublesPerAttemptUpToThirtySeconds() {
		assertThat(RetryingCalls.delayMs(0, 5)).isZero();
		assertThat(RetryingCalls.delayMs(2000, 0)).isEqualTo(2000);
		assertThat(RetryingCalls.delayMs(2000, 1)).isEqualTo(4000);
		assertThat(RetryingCalls.delayMs(2000, 3)).isEqualTo(16000);
		assertThat(RetryingCalls.delayMs(2000, 4)).isEqualTo(30000);
		assertThat(RetryingCalls.delayMs(2000, 60)).isEqualTo(30000);
		assertThat(RetryingCalls.delayMs(Long.MAX_VALUE / 2, 3)).isEqualTo(30000);
	}

	@Test
	void retryWaitsBeforeCallingAgain() {
		FlakyLlm failsOnce = new FlakyLlm(1);
		long started = System.nanoTime();

		new RetryingLlm(failsOnce, 1, 150).call(call(CallType.SUMMARY));

		assertThat(Duration.ofNanos(System.nanoTime() - started)).isGreaterThanOrEqualTo(Duration.ofMillis(150));
		assertThat(failsOnce.calls.get()).isEqualTo(2);
	}

	@Test
	void interruptStopsRetry() {
		FlakyLlm failsOnce = new FlakyLlm(1);
		Thread.currentThread().interrupt();
		try {
			assertThatThrownBy(() -> new RetryingLlm(failsOnce, 3, 60_000).call(call(CallType.SUMMARY)))
					.isInstanceOf(PortCallException.class);
			assertThat(failsOnce.calls.get()).isEqualTo(1);
			assertThat(Thread.currentThread().isInterrupted()).isTrue();
		} finally {
			Thread.interrupted(); // 다른 테스트로 인터럽트 표시가 넘어가지 않게 지운다.
		}
	}

	// ---------- 예산 ----------

	@Test
	void usageMinusGivesWhatWasAddedSince() {
		TokenLlm llm = new TokenLlm();
		llm.add(1_000_000, 0);
		llm.add(500_000, 100_000);
		llm.add(0, 50_000);
		BudgetGuard guard = new BudgetGuard(llm, IN, OUT, null);
		guard.call(call(CallType.TYPE_JUDGE));
		BudgetGuard.Usage earlier = guard.usage();

		guard.call(call(CallType.SUMMARY));
		guard.call(call(CallType.SUMMARY));
		BudgetGuard.Usage since = guard.usage().minus(earlier);

		assertThat(since.callsByType()).containsEntry(CallType.SUMMARY, 2).doesNotContainKey(CallType.TYPE_JUDGE);
		assertThat(since.totalCalls()).isEqualTo(2);
		assertThat(since.inputTokens()).isEqualTo(500_000L);
		assertThat(since.outputTokens()).isEqualTo(150_000L);
		// 0.5M × $4 + 0.15M × $20 = 2 + 3 = $5
		assertThat(since.costUsd()).isEqualByComparingTo("5");
	}

	@Test
	void budgetGuardAccumulatesTokensAndCost() {
		TokenLlm llm = new TokenLlm();
		llm.add(1_000_000, 0);
		llm.add(500_000, 100_000);
		llm.add(0, 50_000);
		BudgetGuard guard = new BudgetGuard(llm, IN, OUT, null);

		guard.call(call(CallType.TYPE_JUDGE));
		guard.call(call(CallType.SUMMARY));
		guard.call(call(CallType.SUMMARY));

		BudgetGuard.Usage usage = guard.usage();
		assertThat(usage.callsByType()).containsEntry(CallType.TYPE_JUDGE, 1).containsEntry(CallType.SUMMARY, 2)
				.doesNotContainKey(CallType.TICKET);
		assertThat(usage.totalCalls()).isEqualTo(3);
		assertThat(usage.inputTokens()).isEqualTo(1_500_000L);
		assertThat(usage.outputTokens()).isEqualTo(150_000L);
		// 1.5M × $4 + 0.15M × $20 = 6 + 3 = $9
		assertThat(usage.costUsd()).isEqualByComparingTo("9");
		assertThat(usage.limitReached()).isFalse();
	}

	@Test
	void nfr08_stopsAtBudgetLimitAndRecordsIt(CapturedOutput output) {
		TokenLlm llm = new TokenLlm();
		// 호출 한 번에 입력 0.1M($0.4) + 출력 0.01M($0.2) = $0.6
		for (int i = 0; i < 5; i++) {
			llm.add(100_000, 10_000);
		}
		BudgetGuard guard = new BudgetGuard(llm, IN, OUT, new BigDecimal("1.00"));

		guard.call(call(CallType.SUMMARY)); // 누적 0.6
		guard.call(call(CallType.SUMMARY)); // 누적 1.2 (상한 이상)
		assertThatThrownBy(() -> guard.call(call(CallType.SUMMARY)))
				.isInstanceOf(BudgetExceededException.class)
				.hasMessageContaining("예산 상한 도달");
		assertThatThrownBy(() -> guard.call(call(CallType.TICKET)))
				.isInstanceOf(BudgetExceededException.class);

		assertThat(llm.callCount()).isEqualTo(2);
		BudgetGuard.Usage usage = guard.usage();
		assertThat(usage.limitReached()).isTrue();
		assertThat(usage.totalCalls()).isEqualTo(2);
		assertThat(usage.costUsd()).isEqualByComparingTo("1.2");
		assertThat(output.getAll()).contains("예산 상한 도달");
	}

	@Test
	void budgetGuardWithoutLimitNeverStops() {
		TokenLlm llm = new TokenLlm();
		for (int i = 0; i < 20; i++) {
			llm.add(10_000_000, 1_000_000);
		}
		BudgetGuard guard = new BudgetGuard(llm, IN, OUT, null);
		for (int i = 0; i < 20; i++) {
			guard.call(call(CallType.SUMMARY));
		}
		assertThat(guard.usage().totalCalls()).isEqualTo(20);
		assertThat(guard.usage().limitReached()).isFalse();
		assertThat(guard.usage().costUsd()).isEqualByComparingTo("1200");
	}

	/** 대본대로 성공(토큰) 또는 실패(사용량 있음/없음)를 돌려주는 가짜 Claude. */
	static class AttemptLlm implements LlmPort {
		final Deque<Object> script = new ArrayDeque<>();
		int calls;

		AttemptLlm ok(int in, int out) {
			script.add(new int[] {in, out});
			return this;
		}

		AttemptLlm failWithUsage(int in, int out) {
			script.add(new PortCallException("JSON 아님", in, out));
			return this;
		}

		AttemptLlm failWithoutUsage() {
			script.add(new PortCallException("시간 초과", null));
			return this;
		}

		@Override
		public LlmReply call(LlmCall call) {
			calls++;
			Object next = script.poll();
			if (next == null) {
				throw new AssertionError("대본에 없는 호출");
			}
			if (next instanceof PortCallException e) {
				throw e;
			}
			int[] t = (int[]) next;
			return new LlmReply(JsonMapper.builder().build().readTree("{\"a\":1}"), t[0], t[1], "m");
		}
	}

	static GuardedLlm guarded(LlmPort adapter, BigDecimal limit, int retry) {
		return new GuardedLlm(new BudgetGuard(adapter, IN, OUT, limit), retry, 0);
	}

	@Test
	void nfr08_failedAttemptWithUsageThenSuccessCountsBothAttempts() {
		AttemptLlm llm = new AttemptLlm().failWithUsage(100_000, 10_000).ok(200_000, 20_000);
		GuardedLlm port = guarded(llm, null, 1);

		port.call(call(CallType.SUMMARY));

		BudgetGuard.Usage usage = port.usage();
		assertThat(usage.callsByType()).containsEntry(CallType.SUMMARY, 2);
		assertThat(usage.inputTokens()).isEqualTo(300_000L);
		assertThat(usage.outputTokens()).isEqualTo(30_000L);
		// 0.3M × $4 + 0.03M × $20 = 1.2 + 0.6
		assertThat(usage.costUsd()).isEqualByComparingTo("1.8");
	}

	@Test
	void nfr08_bothAttemptsFailingAreStillCounted() {
		AttemptLlm llm = new AttemptLlm().failWithUsage(100_000, 10_000).failWithUsage(50_000, 0);
		GuardedLlm port = guarded(llm, null, 1);

		assertThatThrownBy(() -> port.call(call(CallType.TICKET))).isInstanceOf(PortCallException.class);

		BudgetGuard.Usage usage = port.usage();
		assertThat(usage.callsByType()).containsEntry(CallType.TICKET, 2);
		assertThat(usage.inputTokens()).isEqualTo(150_000L);
		assertThat(usage.outputTokens()).isEqualTo(10_000L);
	}

	@Test
	void nfr08_failureWithUnknownUsageCountsMaxOutputTokensAsEstimate() {
		AttemptLlm llm = new AttemptLlm().failWithoutUsage().ok(10, 5);
		GuardedLlm port = guarded(llm, null, 1);

		port.call(call(CallType.SUMMARY));

		// 응답을 받지 못한 시도는 요청의 최대 출력 토큰(100)을 썼다고 어림한다.
		BudgetGuard.Usage usage = port.usage();
		assertThat(usage.totalCalls()).isEqualTo(2);
		assertThat(usage.inputTokens()).isEqualTo(10L);
		assertThat(usage.outputTokens()).isEqualTo(105L);
	}

	@Test
	void nfr08_failuresWithUnknownUsageStillReachTheLimit() {
		// 실패 한 번의 어림 = 50,000 출력 토큰 × $20 / 1M = $1.0 → 상한 $1.0에 닿는다.
		AttemptLlm llm = new AttemptLlm().failWithoutUsage().ok(1, 1);
		BudgetGuard guard = new BudgetGuard(llm, IN, OUT, new BigDecimal("1.00"));
		LlmCall big = new LlmCall(CallType.SUMMARY, "s", "u", "{}", 50_000);

		assertThatThrownBy(() -> guard.call(big)).isInstanceOf(PortCallException.class);
		assertThatThrownBy(() -> guard.call(big)).isInstanceOf(BudgetExceededException.class);
		assertThat(llm.calls).isEqualTo(1);
	}

	@Test
	void nfr08_failedAttemptTokensReachingLimitStopTheNextCall() {
		// 실패 시도 하나가 0.2M × $4 + 0.01M × $20 = $1.0 → 상한 $1.0에 닿는다.
		AttemptLlm llm = new AttemptLlm().failWithUsage(200_000, 10_000).ok(1, 1);
		BudgetGuard guard = new BudgetGuard(llm, IN, OUT, new BigDecimal("1.00"));

		assertThatThrownBy(() -> guard.call(call(CallType.SUMMARY))).isInstanceOf(PortCallException.class);
		assertThatThrownBy(() -> guard.call(call(CallType.SUMMARY))).isInstanceOf(BudgetExceededException.class);
		assertThat(llm.calls).isEqualTo(1);
		assertThat(guard.usage().limitReached()).isTrue();
	}

	@Test
	void nfr08_limitIsCheckedBeforeEachRetryAttempt() {
		AttemptLlm llm = new AttemptLlm().failWithUsage(200_000, 10_000).ok(1, 1);
		GuardedLlm port = guarded(llm, new BigDecimal("1.00"), 3);

		assertThatThrownBy(() -> port.call(call(CallType.SUMMARY))).isInstanceOf(BudgetExceededException.class);
		assertThat(llm.calls).isEqualTo(1);
		assertThat(port.usage().totalCalls()).isEqualTo(1);
		assertThat(port.usage().limitReached()).isTrue();
	}

	@Test
	void budgetGuardNeedsPrices() {
		assertThatThrownBy(() -> new BudgetGuard(new TokenLlm(), null, OUT, null))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("price-input-per-mtok-usd");
		assertThatThrownBy(() -> new BudgetGuard(new TokenLlm(), IN, null, null))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("price-output-per-mtok-usd");
	}
}
