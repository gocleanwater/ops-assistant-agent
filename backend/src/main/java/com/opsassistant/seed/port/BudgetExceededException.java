package com.opsassistant.seed.port;

/** 비용 예산 상한에 닿았다. */
public class BudgetExceededException extends RuntimeException {

	public BudgetExceededException(String message) {
		super(message);
	}
}
