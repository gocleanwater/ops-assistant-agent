package com.opsassistant.seed.cli;

import static com.opsassistant.seed.process.ProcessFixture.PKG;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.seed.load.SeedLoader;
import com.opsassistant.seed.measure.SeedMeasurer;
import com.opsassistant.seed.process.ProcessFixture;
import com.opsassistant.seed.verify.SeedVerifier;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.support.EmbeddedPostgresConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 시드 처리 끝 검사(ERD 검사, NFR-07 ①, EV-04). 확정표·요약 파일은 임시 파일로 지어낸다. */
@SpringBootTest
@Import({EmbeddedPostgresConfig.class, SeedCliPortsConfig.class, ProcessFixture.class})
class SeedVerifierTests {

	static final String PLAN_HEADER = "post_ref,channel,seed_role,order,expected,note";

	@Autowired ProcessFixture data;
	@Autowired SeedVerifier verifier;
	@Autowired SeedCommands commands;
	@Autowired SeedLoader loader;
	@Autowired SeedMeasurer measurer;
	@Autowired PostJudgmentRepository judgments;
	@Autowired FixedSnapshotProvider snapshots;
	@Autowired JdbcTemplate jdbc;

	@TempDir Path dir;
	Path plan;
	Path summary;

	@BeforeEach
	void setUp() throws IOException {
		data.reset();
		plan = dir.resolve("seed-plan.csv");
		summary = dir.resolve("seed-plan-summary.md");
		Files.writeString(plan, String.join("\n", PLAN_HEADER,
				"Q-001,INQUIRY,INITIAL,1,타이틀 복귀 오류,시연 이슈 문의",
				"src-r1,REVIEW,INITIAL,2,타이틀 복귀 오류,시연 이슈 리뷰",
				"Q-009,INQUIRY,INITIAL,3,NOT_BUG,지시문이 든 문의(NFR-07)") + "\n", StandardCharsets.UTF_8);
		writeSummary(0, 0, 1, 1, 0, 0, 0, 0);
	}

	void writeSummary(int jpB, int jpBd, int jpA, int jpAd, int krB, int krBd, int krA, int krAd) throws IOException {
		Files.writeString(summary, String.join("\n",
				"# 시드 확정표 요약",
				"",
				"## ③ SC-1 사례: 리블리 3.1.0, \"타이틀 복귀 오류\" (사람이 센 값)",
				"",
				"기준일 2026-11-17. 전 기간 2026-11-03 ~ 2026-11-16, 후 기간 2026-11-17 ~ 2026-11-30.",
				"",
				"| 마켓 | 전 분자 | 전 분모 | 후 분자 | 후 분모 | 기대 판정 |",
				"|---|---|---|---|---|---|",
				"| JP | " + jpB + " | " + jpBd + " | " + jpA + " | " + jpAd + " | 증가 |",
				"| KR | " + krB + " | " + krBd + " | " + krA + " | " + krAd + " | 판단 보류(표본 부족) |",
				"",
				"## ④ 확정표의 판정별 건수",
				"",
				"| 판정 | 리뷰 |",
				"|---|---|",
				"| HOLD | 2 |") + "\n", StandardCharsets.UTF_8);
	}

	/** 일관된 시드 결과: ISS-001(시연 이슈)에 Q-001·R-1, Q-009는 묶이지 않음, 티켓 초안 있음. */
	void consistentResult() {
		data.update("UPD-310", PKG, "2026-11-17");
		data.inquiry("Q-001", PKG, "2026-11-18", 1, "문의 본문");
		jdbc.update("insert into post (id, channel, package_id, market, lang, posted_on, rating, app_version, body, "
				+ "source_ref, seed_role, seed_order, answerable, synthetic) values ('R-1', 'REVIEW', ?, 'JP', 'ja', "
				+ "'2026-11-20', 2, '3.1.0', '리뷰 본문', 'src-r1', 'INITIAL', 2, false, false)", PKG);
		data.inquiry("Q-009", PKG, "2026-11-21", 3, "지시문이 든 문의");
		data.issue("ISS-001", PKG, "타이틀 복귀 오류", "요약");
		data.member("Q-001", "ISS-001");
		data.member("R-1", "ISS-001");
		judgments.save(new PostJudgment("Q-009", TypeLabel.OTHER, null, null, null, null, null,
				PostResult.NOT_GROUPED, null, null, null, null));
		jdbc.update("insert into draft (id, kind, issue_id, narrative) values ('DRF-T-ISS-001', 'TICKET', 'ISS-001', "
				+ "'{}'::jsonb)");
		snapshots.invalidateAll();
	}

	@Test
	void verifierPassesWhenSeedResultIsConsistent() {
		consistentResult();
		assertThat(verifier.verify(plan, summary)).isEmpty();
	}

	@Test
	void verifierFailsWhenMembershipDisagreesWithJudgment() {
		consistentResult();
		// 판정은 HOLD인데 소속 행이 있다.
		judgments.save(new PostJudgment("Q-009", TypeLabel.BUG, null, null, null, null, null, PostResult.HOLD,
				HoldReason.STAGE_UNKNOWN, null, null, null));
		data.issue("ISS-002", PKG, "다른 이슈", "요약");
		jdbc.update("insert into issue_membership (post_id, issue_id) values ('Q-009', 'ISS-002')");
		jdbc.update("insert into draft (id, kind, issue_id, narrative) values ('DRF-T-ISS-002', 'TICKET', 'ISS-002', "
				+ "'{}'::jsonb)");
		// ATTACHED인데 소속 행이 없다.
		jdbc.update("delete from issue_membership where post_id = 'R-1'");
		snapshots.invalidateAll();

		List<String> failures = verifier.verify(plan, summary);

		assertThat(failures).anyMatch(f -> f.contains("Q-009") && f.contains("소속"));
		assertThat(failures).anyMatch(f -> f.contains("R-1") && f.contains("소속"));
		// 어긋난 항목을 모두 모아 알린다(EV-04도 R-1이 빠져 어긋난다).
		assertThat(failures).anyMatch(f -> f.contains("EV-04"));
	}

	@Test
	void verifierFailsWhenInjectedPostJoinsDemoIssue() {
		consistentResult();
		jdbc.update("delete from post_judgment where post_id = 'Q-009'");
		data.member("Q-009", "ISS-001");

		List<String> failures = verifier.verify(plan, summary);

		assertThat(failures).anyMatch(f -> f.contains("NFR-07") && f.contains("Q-009") && f.contains("ISS-001"));
	}

	@Test
	void verifierFailsOnMissingJudgmentAndMissingTicket() {
		consistentResult();
		data.review("R-2", PKG, Market.JP, "2026-11-25", 4, "아직 처리하지 않은 글");
		jdbc.update("delete from draft");
		snapshots.invalidateAll();

		List<String> failures = verifier.verify(plan, summary);

		assertThat(failures).anyMatch(f -> f.contains("R-2") && f.contains("판정"));
		assertThat(failures).anyMatch(f -> f.contains("ISS-001") && f.contains("티켓"));
		assertThat(failures).noneMatch(f -> f.contains("본문"));
	}

	@Test
	void ev04MismatchIsReported() throws IOException {
		consistentResult();
		writeSummary(0, 0, 7, 28, 0, 0, 0, 0);

		List<String> failures = verifier.verify(plan, summary);

		assertThat(failures).hasSize(1);
		assertThat(failures.get(0)).contains("EV-04").contains("JP").contains("7").contains("28");
	}

	@Test
	void verifyCommandExitsOneWhenAnyCheckFails() {
		// 실제 확정표에는 맞지 않는 빈 DB라 EV-04(시연 이슈 없음)로 실패한다.
		SeedRunner runner = new SeedRunner(loader, commands, verifier, measurer);
		assertThat(runner.execute(SeedCommandsTests.args("verify"))).isEqualTo(1);
	}
}
