package com.opsassistant.seed.guard;

import com.opsassistant.seed.port.PortCallException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PortCallException이면 retryCount번 더 부른다. 그래도 실패하면 마지막 예외를 던진다. 다른 예외는 다시 부르지 않는다.
 * 다시 부르기 전에 backoffMs만큼 기다린다(시도마다 두 배, 최대 30초). 기다리는 중에 인터럽트되면 더 부르지 않고 마지막 예외를 던진다.
 */
final class RetryingCalls {

	private static final Logger log = LoggerFactory.getLogger(RetryingCalls.class);

	private RetryingCalls() {
	}

	static final long MAX_BACKOFF_MS = 30_000;

	/** attempt번째(0부터) 실패 뒤에 기다릴 시간: backoffMs × 2^attempt, 최대 30초. */
	static long delayMs(long backoffMs, int attempt) {
		if (backoffMs <= 0) {
			return 0;
		}
		long delay = backoffMs;
		for (int i = 0; i < attempt && delay < MAX_BACKOFF_MS; i++) {
			delay *= 2;
		}
		return Math.min(delay, MAX_BACKOFF_MS);
	}

	static <T> T run(int retryCount, long backoffMs, String what, Supplier<T> call) {
		if (retryCount < 0) {
			throw new IllegalArgumentException("retryCount는 0 이상이어야 합니다: " + retryCount);
		}
		if (backoffMs < 0) {
			throw new IllegalArgumentException("backoffMs는 0 이상이어야 합니다: " + backoffMs);
		}
		for (int attempt = 0;; attempt++) {
			try {
				return call.get();
			} catch (PortCallException e) {
				if (attempt >= retryCount) {
					throw e;
				}
				long delay = delayMs(backoffMs, attempt);
				log.warn("{} 호출 실패, {}ms 뒤 다시 부릅니다 ({}/{}): {}", what, delay, attempt + 1, retryCount,
						e.getMessage());
				try {
					// 인터럽트 표시가 이미 서 있으면 0ms여도 바로 InterruptedException이 난다.
					Thread.sleep(delay);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					log.warn("{} 재시도를 멈춥니다(인터럽트).", what);
					throw e;
				}
			}
		}
	}
}
