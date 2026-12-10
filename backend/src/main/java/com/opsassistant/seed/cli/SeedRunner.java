package com.opsassistant.seed.cli;

import com.opsassistant.seed.load.LoadReport;
import com.opsassistant.seed.load.SeedLoadException;
import com.opsassistant.seed.load.SeedLoader;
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
 * 시드 명령 실행기. `--seed.command=load`처럼 명령을 받는다. 종료 코드: 성공 0, 적재 중단 1, 모르는 명령 2.
 * 명령은 {@link #execute}의 switch 하나에 더한다.
 */
@Component
@Profile("seed")
public class SeedRunner implements ApplicationRunner, ApplicationContextAware {

	static final String COMMAND_OPTION = "seed.command";
	static final List<String> COMMANDS = List.of("load");

	private static final Logger log = LoggerFactory.getLogger(SeedRunner.class);

	private final SeedLoader loader;
	private ApplicationContext context;

	public SeedRunner(SeedLoader loader) {
		this.loader = loader;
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
				default -> {
					log.error("모르는 시드 명령입니다: {}. 쓸 수 있는 명령: {}", command, COMMANDS);
					return 2;
				}
			}
			return 0;
		} catch (SeedLoadException e) {
			log.error("시드 적재를 멈췄습니다: {}", e.getMessage());
			return 1;
		}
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
