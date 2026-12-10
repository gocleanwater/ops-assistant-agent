package com.opsassistant.seed.guard;

import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Claude 포트를 감싸 호출마다 토큰과 비용을 더한다(NFR-08). 상한(ops.budget-limit-usd)이 있고 누적 비용이 상한 이상이면 다음 호출 전에
 * {@link BudgetExceededException}을 던지고 "예산 상한 도달"을 기록한다. 상한이 없으면 멈추지 않는다.
 * 비용은 성공한 호출의 usage만 센다. 실패한 시도(시간 초과, JSON 아님)가 쓴 토큰은 알 수 없어 빠진다.
 */
public class BudgetGuard implements LlmPort, UsageSource {

	private static final Logger log = LoggerFactory.getLogger(BudgetGuard.class);
	private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

	/** 지금까지의 사용량. callsByType에는 한 번 이상 부른 종류만 있다. */
	public record Usage(Map<CallType, Integer> callsByType, long inputTokens, long outputTokens, BigDecimal costUsd,
			boolean limitReached) {

		public int totalCalls() {
			return callsByType.values().stream().mapToInt(Integer::intValue).sum();
		}

		/** earlier 이후에 더해진 몫(한 명령·한 글의 사용량). limitReached는 지금 값을 그대로 둔다. */
		public Usage minus(Usage earlier) {
			Map<CallType, Integer> diff = new EnumMap<>(CallType.class);
			callsByType.forEach((type, n) -> {
				int d = n - earlier.callsByType().getOrDefault(type, 0);
				if (d > 0) {
					diff.put(type, d);
				}
			});
			return new Usage(Collections.unmodifiableMap(diff), inputTokens - earlier.inputTokens(),
					outputTokens - earlier.outputTokens(), costUsd.subtract(earlier.costUsd()), limitReached);
		}
	}

	private final LlmPort delegate;
	private final BigDecimal priceInputPerMtok;
	private final BigDecimal priceOutputPerMtok;
	private final BigDecimal limitUsd;

	private final Map<CallType, Integer> calls = new EnumMap<>(CallType.class);
	private long inputTokens;
	private long outputTokens;
	private boolean limitReached;

	public BudgetGuard(LlmPort delegate, BigDecimal priceInputPerMtok, BigDecimal priceOutputPerMtok, BigDecimal limitUsd) {
		if (priceInputPerMtok == null) {
			throw new IllegalStateException("ops.price-input-per-mtok-usd가 비어 있어 비용을 계산할 수 없습니다");
		}
		if (priceOutputPerMtok == null) {
			throw new IllegalStateException("ops.price-output-per-mtok-usd가 비어 있어 비용을 계산할 수 없습니다");
		}
		this.delegate = delegate;
		this.priceInputPerMtok = priceInputPerMtok;
		this.priceOutputPerMtok = priceOutputPerMtok;
		this.limitUsd = limitUsd;
	}

	@Override
	public LlmReply call(LlmCall call) {
		synchronized (this) {
			BigDecimal cost = cost();
			if (limitUsd != null && cost.compareTo(limitUsd) >= 0) {
				if (!limitReached) {
					log.warn("예산 상한 도달: 누적 비용 ${} / 상한 ${}. 남은 Claude 호출을 하지 않습니다.", cost.toPlainString(),
							limitUsd.toPlainString());
				}
				limitReached = true;
				throw new BudgetExceededException(
						"예산 상한 도달: 누적 비용 $" + cost.toPlainString() + " / 상한 $" + limitUsd.toPlainString());
			}
		}
		LlmReply reply = delegate.call(call);
		synchronized (this) {
			calls.merge(call.type(), 1, Integer::sum);
			inputTokens += reply.inputTokens();
			outputTokens += reply.outputTokens();
		}
		return reply;
	}

	@Override
	public synchronized Usage usage() {
		return new Usage(Collections.unmodifiableMap(new EnumMap<>(calls)), inputTokens, outputTokens, cost(),
				limitReached);
	}

	private BigDecimal cost() {
		BigDecimal in = BigDecimal.valueOf(inputTokens).multiply(priceInputPerMtok);
		BigDecimal out = BigDecimal.valueOf(outputTokens).multiply(priceOutputPerMtok);
		return in.add(out).divide(MILLION, 6, RoundingMode.HALF_UP);
	}
}
