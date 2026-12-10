package com.opsassistant.seed.guard;

import com.opsassistant.seed.port.PortCallException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** PortCallException이면 retryCount번 더 부른다. 그래도 실패하면 마지막 예외를 던진다. 다른 예외는 다시 부르지 않는다. */
final class RetryingCalls {

	private static final Logger log = LoggerFactory.getLogger(RetryingCalls.class);

	private RetryingCalls() {
	}

	static <T> T run(int retryCount, String what, Supplier<T> call) {
		if (retryCount < 0) {
			throw new IllegalArgumentException("retryCount는 0 이상이어야 합니다: " + retryCount);
		}
		for (int attempt = 0;; attempt++) {
			try {
				return call.get();
			} catch (PortCallException e) {
				if (attempt >= retryCount) {
					throw e;
				}
				log.warn("{} 호출 실패, 다시 부릅니다 ({}/{}): {}", what, attempt + 1, retryCount, e.getMessage());
			}
		}
	}
}
