package com.opsassistant.seed.measure;

import com.opsassistant.config.OpsProperties;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostRepository;
import com.opsassistant.seed.SeedCommandException;
import com.opsassistant.seed.guard.BudgetGuard;
import com.opsassistant.seed.guard.UsageSource;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.process.PostProcessor;
import com.opsassistant.seed.process.ProcessedPost;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 대표 글 측정(measure 명령, NFR-08). ops.measure-post-ids의 글을 목록 순서대로 다섯 단계만 계산하고 저장하지 않는다
 * (롤백 전용 트랜잭션). 글별 호출 수, 입력·출력 토큰, 걸린 시간, 결과, 긴급도와 이유, 예상 비용을 마크다운 표로 표준 출력에 찍고
 * 돌려준다. 본문은 찍지 않는다. 각 글은 앞서 저장된 고정 데이터만 보고, 앞서 잰 글의 결과는 보지 않는다.
 */
@Component
public class SeedMeasurer {

	private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

	private final OpsProperties ops;
	private final PostRepository posts;
	private final PostProcessor processor;
	private final ObjectProvider<LlmPort> llm;
	private final TransactionTemplate tx;

	public SeedMeasurer(OpsProperties ops, PostRepository posts, PostProcessor processor, ObjectProvider<LlmPort> llm,
			TransactionTemplate tx) {
		this.ops = ops;
		this.posts = posts;
		this.processor = processor;
		this.llm = llm;
		this.tx = tx;
	}

	public String measure() {
		List<String> ids = ops.measurePostIds();
		if (ids == null || ids.isEmpty()) {
			throw new SeedCommandException("ops.measure-post-ids가 비어 있습니다. 잴 글 ID를 정해 넣은 뒤 다시 실행하세요.");
		}
		List<Post> targets = new ArrayList<>();
		for (String id : ids) {
			targets.add(posts.findById(id)
					.orElseThrow(() -> new SeedCommandException("ops.measure-post-ids에 없는 글이 있습니다: " + id)));
		}
		List<Row> rows = new ArrayList<>();
		for (Post post : targets) {
			rows.add(measureOne(post));
		}
		String table = table(rows);
		System.out.println(table);
		return table;
	}

	private Row measureOne(Post post) {
		UsageSource source = llm.getObject() instanceof UsageSource s ? s : null;
		BudgetGuard.Usage before = source == null ? null : source.usage();
		long start = System.nanoTime();
		ProcessedPost done = tx.execute(status -> {
			status.setRollbackOnly();
			return processor.compute(post);
		});
		long elapsedMs = (System.nanoTime() - start) / 1_000_000;
		PostJudgment j = done.judgment();
		String result = j.getResult() + (j.getHoldReason() == null ? "" : "(" + j.getHoldReason() + ")");
		String urgency = j.getUrgency() == null ? null : j.getUrgency().name();
		if (source != null) {
			// 예산 집계(BudgetGuard)와 같은 숫자: 재시도·실패한 시도의 호출과 토큰까지 들어간다.
			BudgetGuard.Usage used = source.usage().minus(before);
			return new Row(post.getId(), used.totalCalls(), Math.toIntExact(used.inputTokens()),
					Math.toIntExact(used.outputTokens()), elapsedMs, result, urgency, j.getUrgencyReason(),
					used.costUsd());
		}
		BigDecimal cost = BigDecimal.valueOf(done.inputTokens()).multiply(price(ops.priceInputPerMtokUsd()))
				.add(BigDecimal.valueOf(done.outputTokens()).multiply(price(ops.priceOutputPerMtokUsd())))
				.divide(MILLION, 6, RoundingMode.HALF_UP);
		return new Row(post.getId(), null, done.inputTokens(), done.outputTokens(), elapsedMs, result, urgency,
				j.getUrgencyReason(), cost);
	}

	private static BigDecimal price(BigDecimal p) {
		if (p == null) {
			throw new SeedCommandException("ops.price-input-per-mtok-usd·price-output-per-mtok-usd가 비어 있어 비용을 계산할 수 없습니다.");
		}
		return p;
	}

	record Row(String postId, Integer calls, int inputTokens, int outputTokens, long elapsedMs, String result,
			String urgency, String urgencyReason, BigDecimal cost) {
	}

	static String table(List<Row> rows) {
		StringBuilder sb = new StringBuilder();
		sb.append("| 글 ID | 호출 수 | 입력 토큰 | 출력 토큰 | 걸린 시간(ms) | 결과 | 긴급도 | 긴급도 이유 | 예상 비용(USD) |\n");
		sb.append("|---|---|---|---|---|---|---|---|---|\n");
		int calls = 0;
		boolean callsKnown = true;
		long in = 0;
		long out = 0;
		long ms = 0;
		BigDecimal cost = BigDecimal.ZERO;
		for (Row r : rows) {
			sb.append("| ").append(cell(r.postId()))
					.append(" | ").append(r.calls() == null ? "-" : r.calls())
					.append(" | ").append(r.inputTokens())
					.append(" | ").append(r.outputTokens())
					.append(" | ").append(r.elapsedMs())
					.append(" | ").append(cell(r.result()))
					.append(" | ").append(cell(r.urgency()))
					.append(" | ").append(cell(r.urgencyReason()))
					.append(" | $").append(usd(r.cost()))
					.append(" |\n");
			if (r.calls() == null) {
				callsKnown = false;
			} else {
				calls += r.calls();
			}
			in += r.inputTokens();
			out += r.outputTokens();
			ms += r.elapsedMs();
			cost = cost.add(r.cost());
		}
		sb.append("| 합계 ").append(rows.size()).append("건")
				.append(" | ").append(callsKnown ? String.valueOf(calls) : "-")
				.append(" | ").append(in)
				.append(" | ").append(out)
				.append(" | ").append(ms)
				.append(" |  |  |  | $").append(usd(cost))
				.append(" |");
		return sb.toString();
	}

	/** 표 칸: 비면 "-", 줄바꿈과 세로줄은 표가 깨지지 않게 바꾼다. */
	private static String cell(String v) {
		if (v == null || v.isBlank()) {
			return "-";
		}
		return v.replace("\r", " ").replace("\n", " ").replace("|", "\\|");
	}

	private static String usd(BigDecimal cost) {
		return cost.signum() == 0 ? "0" : cost.stripTrailingZeros().toPlainString();
	}
}
