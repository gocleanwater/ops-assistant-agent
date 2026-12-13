package com.opsassistant.seed.guard;

/**
 * seed 모드의 Claude 포트: {@code RetryingLlm(BudgetGuard(adapter))}.
 * 재시도가 바깥이라 예산 상한 확인과 사용량 집계가 시도마다 일어난다(NFR-08). 사용량은 안쪽 {@link BudgetGuard}의 것을 그대로 보여 준다.
 */
public final class GuardedLlm extends RetryingLlm implements UsageSource {

	private final BudgetGuard guard;

	public GuardedLlm(BudgetGuard guard, int retryCount, long backoffMs) {
		super(guard, retryCount, backoffMs);
		this.guard = guard;
	}

	@Override
	public BudgetGuard.Usage usage() {
		return guard.usage();
	}
}
