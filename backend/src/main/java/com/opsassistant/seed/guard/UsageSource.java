package com.opsassistant.seed.guard;

/** 지금까지의 Claude 사용량(호출 수·토큰·예상 비용)을 읽을 수 있는 포트. seed 모드의 {@link GuardedLlm}(안쪽 {@link BudgetGuard})이 이것이다. */
public interface UsageSource {

	BudgetGuard.Usage usage();
}
