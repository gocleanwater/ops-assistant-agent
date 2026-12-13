package com.opsassistant.seed.cli;

import com.opsassistant.seed.SeedCommandException;
import com.opsassistant.seed.load.LoadReport;
import com.opsassistant.seed.load.SeedLoadException;
import com.opsassistant.seed.load.SeedLoader;
import com.opsassistant.seed.measure.SeedMeasurer;
import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.verify.SeedVerifier;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 시드 명령 실행기. `--seed.command=load`처럼 명령을 받는다(load-pending은 적재가 끝난 DB에 재생 대기 글만 더한다). 종료 코드: 성공 0, 멈춤·검사 실패 1, 모르는 명령 2.
 * 멈출 때는 한국어 한 줄 사유만 찍는다(본문·원본 리뷰 ID 없음). 명령은 {@link #execute}의 switch 하나에 더한다.
 */
@Component
@Profile("seed")
public class SeedRunner implements ApplicationRunner, ApplicationContextAware {

	static final String COMMAND_OPTION = "seed.command";
	static final List<String> COMMANDS = List.of("load", "load-pending", "check", "process", "reprocess", "reload",
			"verify", "measure");

	private static final Logger log = LoggerFactory.getLogger(SeedRunner.class);

	private final SeedLoader loader;
	private final SeedCommands commands;
	private final SeedVerifier verifier;
	private final SeedMeasurer measurer;
	private ApplicationContext context;

	public SeedRunner(SeedLoader loader, SeedCommands commands, SeedVerifier verifier, SeedMeasurer measurer) {
		this.loader = loader;
		this.commands = commands;
		this.verifier = verifier;
		this.measurer = measurer;
	}

	@Override
	public void setApplicationContext(ApplicationContext context) throws BeansException {
		this.context = context;
	}

	@Override
	public void run(ApplicationArguments args) {
		int code = execute(args);
		if (code != 0 && context instanceof ConfigurableApplicationContext ctx) {
			final int exitCode = code;
			System.exit(SpringApplication.exit(ctx, () -> exitCode));
		}
	}

	/** 명령을 실행하고 종료 코드를 돌려준다. */
	public int execute(ApplicationArguments args) {
		List<String> values = args.getOptionValues(COMMAND_OPTION);
		String command = values == null || values.isEmpty() ? null : values.get(0);
		if (command == null) {
			log.error("시드 명령이 없습니다. 쓸 수 있는 명령: {} (예: --seed.command=load)", COMMANDS);
			return 2;
		}
		try {
			switch (command) {
				case "load" -> logReport(loader.load());
				case "load-pending" -> logPending(loader.loadPending());
				case "check" -> commands.check();
				case "process" -> commands.process();
				case "reprocess" -> commands.reprocess();
				case "reload" -> logReport(commands.reload());
				case "verify" -> {
					return verify();
				}
				case "measure" -> measurer.measure();
				default -> {
					log.error("모르는 시드 명령입니다: {}. 쓸 수 있는 명령: {}", command, COMMANDS);
					return 2;
				}
			}
			return 0;
		} catch (SeedLoadException e) {
			log.error("시드 적재를 멈췄습니다: {}", e.getMessage());
			return 1;
		} catch (SeedCommandException e) {
			log.error("시드 명령 {}을 멈췄습니다: {}", command, e.getMessage());
			return 1;
		} catch (BudgetExceededException e) {
			log.error("시드 명령 {}을 멈췄습니다: {}. 저장한 결과는 남아 있고, 다시 실행하면 이어서 합니다.", command, e.getMessage());
			return 1;
		} catch (PortCallException e) {
			log.error("시드 명령 {}을 멈췄습니다: 외부 호출이 재시도 뒤에도 실패했습니다({}). 다시 실행하면 이어서 합니다.", command,
					e.getMessage());
			return 1;
		} catch (RuntimeException e) {
			// 그 밖의 예외 메시지에는 입력 값이 들어갈 수 있으므로 종류만 알린다.
			log.error("시드 명령 {}을 멈췄습니다: 예상하지 못한 오류({})", command, rootCause(e).getClass().getSimpleName());
			return 1;
		}
	}

	private int verify() {
		List<String> failures = verifier.verify();
		if (failures.isEmpty()) {
			log.info("시드 처리 끝 검사를 모두 통과했습니다(EV-04 포함).");
			return 0;
		}
		log.error("시드 처리 끝 검사에서 {}건이 어긋났습니다:", failures.size());
		for (String f : failures) {
			log.error("- {}", f);
		}
		return 1;
	}

	private static Throwable rootCause(Throwable e) {
		Throwable t = e;
		while (t.getCause() != null && t.getCause() != t) {
			t = t.getCause();
		}
		return t;
	}

	private static void logPending(List<String> added) {
		if (added.isEmpty()) {
			log.info("추가 적재: 새 재생 대기 글이 없습니다(이미 모두 적재됨). DB는 그대로입니다.");
			return;
		}
		log.info("추가 적재: 재생 대기 글 {}건을 넣었습니다: {}", added.size(), String.join(", ", added));
		log.info("다음 순서: process(새 재생 대기 글과 글 요약만 처리) → verify. RAG 재색인은 필요 없습니다.");
	}

	private static void logReport(LoadReport r) {
		for (LoadReport.Combination c : r.combinations()) {
			log.info("수집 {} {} ({} {}): 원본 {}건, 상한 도달 {}, 가장 이른 날 {}, 수집 범위 {} ~ {}", c.csvApp(), c.lang(),
					c.packageId(), c.market(), c.collected(), c.capReached() ? "예" : "아니오", c.firstReviewOn(),
					c.rangeStart(), c.rangeEnd());
		}
		log.info("대응표에 없어 건너뛴 행: {}건", r.skippedUnmappedRows());
		log.info("데모 기간 밖이라 버린 행: {}건", r.droppedOutsideDemoPeriod());
		log.info("적재한 글: 리뷰 {}건, 문의 {}건", r.reviewsLoaded(), r.inquiriesLoaded());
		log.info("만든 app_update: 리뷰에서 추정 {}건, 예정 {}건, 제외한 낮은 버전 {}건", r.versionUpdates(), r.plannedUpdates(),
				r.lowerVersionsExcluded());
		log.info("변경 항목: {}건, 매뉴얼 조항: {}건", r.changeItems(), r.clauses());
		log.info("post-ids.csv로 내보낸 글: {}건", r.exportedPosts());
	}
}
