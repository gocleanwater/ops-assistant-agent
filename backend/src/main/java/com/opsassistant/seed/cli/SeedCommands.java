package com.opsassistant.seed.cli;

import com.opsassistant.app.App;
import com.opsassistant.app.AppRepository;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.seed.SeedCommandException;
import com.opsassistant.seed.guard.BudgetGuard;
import com.opsassistant.seed.guard.UsageSource;
import com.opsassistant.seed.load.LoadReport;
import com.opsassistant.seed.load.SeedLoader;
import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.seed.process.IssueStage;
import com.opsassistant.seed.process.PendingPostStage;
import com.opsassistant.seed.process.PostProcessor;
import com.opsassistant.seed.process.PrepCardStage;
import com.opsassistant.seed.process.SummaryStage;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 시드 명령 check / process / reprocess / reload (기능명세서 1장 시드 처리 ①~⑦, 재개·재처리, 계획 3.2).
 * 포트는 처음 쓸 때 만든다(@Lazy, ObjectProvider): load만 돌릴 때는 키가 필요 없다. 컨트롤러에서 닿지 않는다.
 * 로그에는 글 ID와 건수만 찍고 본문은 찍지 않는다.
 */
@Component
public class SeedCommands {

	/** 처리 결과로 생기는 고정 데이터 표. 적재한 표(app, app_market, app_update, release_note, change_item, post, manual_clause)는 빠진다. */
	static final List<String> FIXED_TABLES = List.of("post_judgment", "issue", "issue_membership", "issue_impact",
			"post_info_check", "issue_action", "draft", "prep_card", "prep_card_item", "run", "run_step");
	/** 방문자 상태 표(ERD 4장 전부). 방문자가 만든 이슈는 issue 표에 있어 고정 데이터와 함께 지워진다. */
	static final List<String> VISITOR_TABLES = List.of("visitor", "visitor_replay", "visitor_post_move",
			"visitor_release_note", "approval_record", "visitor_resolution");
	/**
	 * 글 요약 표(시드 처리 ⑦). 글 본문에만 달려 있어 reprocess로는 지우지 않고, reload에서 글과 함께 지운다
	 * (post를 참조하므로 TRUNCATE 목록에 같이 넣어야 한다).
	 */
	static final List<String> SUMMARY_TABLES = List.of("post_summary");
	/** 적재한 표. */
	static final List<String> LOADED_TABLES = List.of("app", "app_market", "app_update", "release_note",
			"change_item", "post", "manual_clause");

	private static final Logger log = LoggerFactory.getLogger(SeedCommands.class);

	private final OpsProperties ops;
	private final JdbcTemplate jdbc;
	private final SeedLoader loader;
	private final PostProcessor processor;
	private final IssueStage issueStage;
	private final PendingPostStage pendingStage;
	private final PrepCardStage prepStage;
	private final SummaryStage summaryStage;
	private final AppRepository apps;
	private final RagSearchPort rag;
	private final ObjectProvider<LlmPort> llm;
	private final FixedSnapshotProvider snapshots;

	public SeedCommands(OpsProperties ops, JdbcTemplate jdbc, SeedLoader loader, PostProcessor processor,
			IssueStage issueStage, PendingPostStage pendingStage, PrepCardStage prepStage, SummaryStage summaryStage,
			AppRepository apps, @Lazy RagSearchPort rag, ObjectProvider<LlmPort> llm,
			FixedSnapshotProvider snapshots) {
		this.ops = ops;
		this.jdbc = jdbc;
		this.loader = loader;
		this.processor = processor;
		this.issueStage = issueStage;
		this.pendingStage = pendingStage;
		this.prepStage = prepStage;
		this.summaryStage = summaryStage;
		this.apps = apps;
		this.rag = rag;
		this.llm = llm;
		this.snapshots = snapshots;
	}

	/**
	 * RAG /health의 글 수·조항 수를 DB와 비교한다. 글 수는 RAG 색인 대상(post-ids.csv로 내보낸 글 = PENDING이 아닌 글 전부),
	 * 조항 수는 manual_clause 행 수. 다르거나 RAG에 닿지 못하면 {@link SeedCommandException}.
	 */
	public void check() {
		RagHealth health;
		try {
			health = rag.health();
		} catch (RuntimeException e) {
			throw new SeedCommandException("RAG 서버에 닿지 못했습니다(" + e.getClass().getSimpleName() + "). RAG를 띄운 뒤 다시 실행하세요.");
		}
		int dbPosts = count("select count(*) from post where seed_role <> 'PENDING'");
		int dbClauses = count("select count(*) from manual_clause");
		if (health == null || health.postCount() != dbPosts || health.clauseCount() != dbClauses) {
			String ragPosts = health == null ? "?" : String.valueOf(health.postCount());
			String ragClauses = health == null ? "?" : String.valueOf(health.clauseCount());
			throw new SeedCommandException("RAG 색인 건수가 DB와 다릅니다: 글 RAG " + ragPosts + " / DB " + dbPosts
					+ ", 조항 RAG " + ragClauses + " / DB " + dbClauses + ". RAG를 다시 색인하세요.");
		}
		log.info("RAG 색인 건수 확인: 글 {}건, 조항 {}건 (DB와 같음)", dbPosts, dbClauses);
	}

	/**
	 * ① check ② 판정이 없는 초기 글을 seed_order 순서대로 한 건씩(글마다 트랜잭션) 처리 ③ 이슈별 처리 ④ 앱마다 재생 대기 글(⑤)과
	 * 준비 카드(⑥) ⑤ 글 요약(시드 처리 ⑦: 판정이 있고 요약이 없는 글) ⑥ 끝 줄. ops.seed-process-limit에 닿았는데 남은 글이 있으면 이슈 단계·⑤·⑥·⑦을
	 * 돌지 않고 멈춘다. 예산 초과·이슈 단계의 포트 실패는 그대로 던진다. ⑤·⑥의 실패는 어느 단계인지 한국어 한 줄로 알리는
	 * {@link SeedCommandException}으로 던진다(저장한 것은 남고, 다시 돌리면 이어서 한다). ⑦에서 글 하나의 요약 실패는 경고만 남기고
	 * 넘어간다(요약이 없어도 처리는 성공이다).
	 */
	public ProcessReport process() {
		check();
		BudgetGuard.Usage start = usageNow();
		int processed = 0;
		boolean stoppedAtLimit = false;
		List<String> issuesDone = new ArrayList<>();
		List<String> pendingDone = new ArrayList<>();
		List<String> cardsDone = new ArrayList<>();
		List<String> summariesDone = new ArrayList<>();
		try {
			Integer limit = ops.seedProcessLimit();
			List<String> todo = unprocessedInitialPosts();
			log.info("처리할 초기 글: {}건", todo.size());
			for (String postId : todo) {
				if (limit != null && processed >= limit) {
					stoppedAtLimit = true;
					break;
				}
				var outcome = processor.process(postId);
				processed++;
				log.info("글 {} 처리: {}{}", postId, outcome.result(),
						outcome.holdReason() == null ? "" : "(" + outcome.holdReason() + ")");
			}
			if (stoppedAtLimit) {
				log.warn("처리 한도 {}건에 닿아 멈춥니다(남은 글 {}건). 이슈 단계·재생 대기 글·준비 카드·글 요약은 돌지 않았습니다. 다시 process를 돌리면 이어서 합니다.",
						limit, todo.size() - processed);
			} else {
				List<String> packageIds = apps.findAll().stream().map(App::getPackageId).sorted().toList();
				for (String packageId : packageIds) {
					for (String issueId : issueStage.processAll(packageId)) {
						issuesDone.add(issueId);
						log.info("이슈 {} 처리", issueId);
					}
				}
				for (String packageId : packageIds) {
					for (String postId : stage("⑤ 재생 대기 글 처리", () -> pendingStage.processAll(packageId))) {
						pendingDone.add(postId);
						log.info("재생 대기 글 {} 처리", postId);
					}
				}
				for (String packageId : packageIds) {
					for (String cardId : stage("⑥ 준비 카드 생성", () -> prepStage.processAll(packageId))) {
						cardsDone.add(cardId);
						log.info("준비 카드 {} 생성", cardId);
					}
				}
				summariesDone.addAll(stage("⑦ 글 요약", summaryStage::processAll));
				log.info("글 요약 {}건 저장", summariesDone.size());
			}
		} finally {
			logSummary(processed, issuesDone.size(), pendingDone.size(), cardsDone.size(), summariesDone.size(), start);
		}
		return new ProcessReport(processed, stoppedAtLimit, List.copyOf(issuesDone), List.copyOf(pendingDone),
				List.copyOf(cardsDone), summariesDone.size(), usageSince(start));
	}

	/** 고정 데이터와 방문자 상태를 모두 지우고 process를 처음부터 돌린다. 적재한 표와 글 요약(post_summary)은 그대로. */
	public ProcessReport reprocess() {
		List<String> tables = new ArrayList<>(FIXED_TABLES);
		tables.addAll(VISITOR_TABLES);
		// CASCADE 없이 지운다: 목록 밖 표(적재한 표)가 따라 지워지지 않게 한다.
		jdbc.execute("TRUNCATE " + String.join(", ", tables));
		snapshots.invalidateAll();
		log.info("고정 데이터와 방문자 상태를 지웠습니다. 처음부터 다시 처리합니다.");
		return process();
	}

	/** 적재한 표까지 모두 지우고 load를 다시 한다(post-ids.csv 다시 내보냄). 처리는 하지 않는다. */
	public LoadReport reload() {
		List<String> tables = new ArrayList<>(LOADED_TABLES);
		tables.addAll(FIXED_TABLES);
		tables.addAll(SUMMARY_TABLES);
		tables.addAll(VISITOR_TABLES);
		jdbc.execute("TRUNCATE " + String.join(", ", tables) + " RESTART IDENTITY");
		snapshots.invalidateAll();
		LoadReport report = loader.load();
		log.info("다시 적재했습니다: 글 {}건 내보냄, 조항 {}건. 다음 순서: RAG 재색인 → check → process", report.exportedPosts(),
				report.clauses());
		return report;
	}

	// ---- 도우미 ----

	/**
	 * ⑤·⑥ 단계를 돌리고, 실패하면 단계 이름을 앞에 붙인 한 줄로 바꿔 던진다. {@link SeedCommandException}은 원래 메시지(사람이 할 일
	 * 안내)를 그대로 잇고, {@link PortCallException}은 "다시 실행하면 이어서 합니다"를 붙이며 원인 메시지는 넣지 않는다. 그 밖의 오류는
	 * 종류만 알린다. 예산 초과는 그대로 던진다(실행기가 사유를 알린다). 원인은 cause로 남긴다.
	 */
	private static List<String> stage(String name, Supplier<List<String>> run) {
		try {
			return run.get();
		} catch (BudgetExceededException e) {
			throw e;
		} catch (SeedCommandException e) {
			// 사람이 고칠 일을 알리는 실패: 원래 안내를 그대로 둔다(다시 돌려도 같은 결과).
			SeedCommandException failure = new SeedCommandException(name + " 실패: " + e.getMessage());
			failure.initCause(e);
			throw failure;
		} catch (PortCallException e) {
			// 외부 호출 실패: 다시 돌리면 된다. 원인 메시지에는 입력이 들어갈 수 있어 넣지 않는다.
			SeedCommandException failure = new SeedCommandException(name + " 실패. 다시 실행하면 이어서 합니다");
			failure.initCause(e);
			throw failure;
		} catch (RuntimeException e) {
			SeedCommandException failure = new SeedCommandException(
					name + " 실패: 예상하지 못한 오류(" + e.getClass().getSimpleName() + ")");
			failure.initCause(e);
			throw failure;
		}
	}

	private List<String> unprocessedInitialPosts() {
		return jdbc.queryForList("select p.id from post p where p.seed_role = 'INITIAL' "
				+ "and not exists (select 1 from post_judgment j where j.post_id = p.id) "
				+ "order by p.seed_order asc nulls last, p.id asc", String.class);
	}

	private int count(String sql) {
		Integer n = jdbc.queryForObject(sql, Integer.class);
		return n == null ? 0 : n;
	}

	/** Claude 포트가 사용량을 알려 주면 지금 값, 아니면 null. */
	private BudgetGuard.Usage usageNow() {
		return llm.getObject() instanceof UsageSource source ? source.usage() : null;
	}

	private BudgetGuard.Usage usageSince(BudgetGuard.Usage start) {
		BudgetGuard.Usage now = usageNow();
		return start == null || now == null ? null : now.minus(start);
	}

	private void logSummary(int posts, int issues, int pending, int cards, int summaries, BudgetGuard.Usage start) {
		BudgetGuard.Usage u = usageSince(start);
		if (u == null) {
			log.info("시드 처리 끝: 글 {}건, 이슈 {}건, 재생 대기 글 {}건, 준비 카드 {}건 처리, 글 요약 {}건 저장. Claude 호출 수·토큰은 알 수 없습니다.",
					posts, issues, pending, cards, summaries);
			return;
		}
		log.info("시드 처리 끝: 글 {}건, 이슈 {}건, 재생 대기 글 {}건, 준비 카드 {}건 처리, 글 요약 {}건 저장, Claude 호출 {}회, 입력 토큰 {}, 출력 토큰 {}, 예상 비용 ${}",
				posts, issues, pending, cards, summaries, u.totalCalls(), u.inputTokens(), u.outputTokens(),
				usd(u.costUsd()));
	}

	static String usd(BigDecimal cost) {
		return cost.signum() == 0 ? "0" : cost.stripTrailingZeros().toPlainString();
	}
}
