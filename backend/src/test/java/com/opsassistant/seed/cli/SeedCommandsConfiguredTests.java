package com.opsassistant.seed.cli;

import static com.opsassistant.seed.process.ProcessFixture.PKG;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Market;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.seed.measure.SeedMeasurer;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.process.ProcessFixture;
import com.opsassistant.support.EmbeddedPostgresConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 설정 값(ops.seed-process-limit, ops.measure-post-ids)이 있을 때의 process·measure. */
@SpringBootTest(properties = {"ops.seed-process-limit=2", "ops.measure-post-ids=R-2,R-1"})
@Import({EmbeddedPostgresConfig.class, SeedCliPortsConfig.class, ProcessFixture.class})
@ExtendWith(OutputCaptureExtension.class)
class SeedCommandsConfiguredTests {

	static final List<String> WRITTEN_BY_PROCESSING = List.of("post_judgment", "issue", "issue_membership",
			"issue_impact", "post_info_check", "issue_action", "draft", "run", "run_step");

	@Autowired ProcessFixture data;
	@Autowired SeedCliPortsConfig.Ports ports;
	@Autowired SeedCommands commands;
	@Autowired SeedMeasurer measurer;
	@Autowired PostJudgmentRepository judgments;
	@Autowired JdbcTemplate jdbc;

	@BeforeEach
	void setUp() {
		ports.reset(null);
		data.reset();
	}

	int count(String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	void healthMatchesDb() {
		int indexed = jdbc.queryForObject("select count(*) from post where seed_role <> 'PENDING'", Integer.class);
		ports.rag().healthResult(new RagHealth("ok", indexed, count("manual_clause"), "scripted", Instant.EPOCH));
	}

	@Test
	void processStopsAtSeedProcessLimit(CapturedOutput output) {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "첫째 글");
		data.review("R-2", PKG, Market.JP, "2026-11-21", 2, "둘째 글");
		data.review("R-3", PKG, Market.JP, "2026-11-22", 3, "셋째 글");
		healthMatchesDb();
		// R-1은 새 이슈를 만든다. 한도 2건에서 멈추면 이슈 단계(할 일·티켓)는 돌지 않는다.
		ports.llm().enqueue(CallType.TYPE_JUDGE, ProcessFixture.bug("유료 구역 진입 시 타이틀 복귀"));
		ports.llm().enqueue(CallType.GROUPING, ProcessFixture.newIssue("타이틀 복귀 오류"));
		ports.llm().enqueue(CallType.SUMMARY, ProcessFixture.summary("유료 구역에 들어가면 타이틀로 돌아간다."));
		ports.llm().enqueue(CallType.TYPE_JUDGE, SeedCommandsTests.notBug());

		ProcessReport report = commands.process();

		assertThat(report.postsProcessed()).isEqualTo(2);
		assertThat(report.stoppedAtLimit()).isTrue();
		assertThat(report.issuesProcessed()).isEmpty();
		assertThat(judgments.findAll()).extracting(PostJudgment::getPostId).containsExactlyInAnyOrder("R-1", "R-2");
		assertThat(count("draft")).isZero();
		assertThat(ports.llm().calls(CallType.TICKET)).isEmpty();
		assertThat(output.getAll()).contains("처리 한도 2건").contains("이슈 단계·재생 대기 글·준비 카드·글 요약은 돌지 않았습니다");

		// 다시 돌리면 남은 R-3을 처리하고, 남은 글이 없으므로 이슈 단계까지 간다.
		ports.llm().enqueue(CallType.TYPE_JUDGE, SeedCommandsTests.notBug());
		ports.llm().enqueue(CallType.ACTIONS, SeedCommandsTests.actions());
		ports.llm().enqueue(CallType.TICKET, SeedCommandsTests.ticket());
		ProcessReport next = commands.process();
		assertThat(next.postsProcessed()).isEqualTo(1);
		assertThat(next.stoppedAtLimit()).isFalse();
		assertThat(next.issuesProcessed()).containsExactly("ISS-001");
	}

	@Test
	void processSkipsLaterStagesWhenPostsRemain() {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "첫째 글");
		data.review("R-2", PKG, Market.JP, "2026-11-21", 2, "둘째 글");
		data.review("R-3", PKG, Market.JP, "2026-11-22", 3, "셋째 글");
		jdbc.update("insert into post (id, channel, package_id, market, lang, posted_on, body, seed_role, answerable, "
				+ "synthetic) values ('Q-P1', 'INQUIRY', ?, null, 'ko', '2026-11-25', '재생 대기 글', 'PENDING', true, true)",
				PKG);
		jdbc.update("insert into app_update (id, package_id, kind, label, base_date_estimated, planned, synthetic) "
				+ "values ('UPD-pkg-3.3.0', ?, 'VERSION', '3.3.0', false, true, true)", PKG);
		healthMatchesDb();
		ports.llm().enqueue(CallType.TYPE_JUDGE, SeedCommandsTests.notBug());
		ports.llm().enqueue(CallType.TYPE_JUDGE, SeedCommandsTests.notBug());

		ProcessReport report = commands.process();

		assertThat(report.stoppedAtLimit()).isTrue();
		assertThat(report.pendingProcessed()).isEmpty();
		assertThat(report.prepCardsCreated()).isEmpty();
		assertThat(judgments.findById("Q-P1")).isEmpty();
		assertThat(count("prep_card")).isZero();
		// 글 요약(⑦)도 돌지 않는다.
		assertThat(report.summariesCreated()).isZero();
		assertThat(count("post_summary")).isZero();
		assertThat(ports.llm().calls()).hasSize(2);
	}

	@Test
	void measureDoesNotPersistAnything(CapturedOutput output) {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "측정할 첫째 글 본문");
		data.review("R-2", PKG, Market.JP, "2026-11-21", 2, "측정할 둘째 글 본문");
		// R-2: 버그 → 새 이슈(호출 3회), R-1: 버그 아님(호출 1회). 목록 순서대로 잰다.
		ports.llm().enqueue(CallType.TYPE_JUDGE, ProcessFixture.bug("유료 구역 진입 시 타이틀 복귀"));
		ports.llm().enqueue(CallType.GROUPING, ProcessFixture.newIssue("타이틀 복귀 오류"));
		ports.llm().enqueue(CallType.SUMMARY, ProcessFixture.summary("유료 구역에 들어가면 타이틀로 돌아간다."));
		ports.llm().enqueue(CallType.TYPE_JUDGE, SeedCommandsTests.notBug());

		String table = measurer.measure();

		for (String t : WRITTEN_BY_PROCESSING) {
			assertThat(count(t)).as(t).isZero();
		}
		assertThat(ports.llm().calls()).hasSize(4);
		assertThat(ports.llm().calls().get(0).user()).contains("측정할 둘째 글 본문");
		String[] lines = table.split("\n");
		assertThat(lines[0]).startsWith("|").contains("글 ID").contains("호출 수").contains("입력 토큰")
				.contains("출력 토큰").contains("걸린 시간").contains("긴급도").contains("예상 비용");
		assertThat(lines[2]).startsWith("| R-2 | 3 | 300 | 60 |").contains("HIGH").contains("유료 구역을 쓸 수 없음")
				.contains("$0.0024");
		assertThat(lines[3]).startsWith("| R-1 | 1 | 100 | 20 |").contains("LOW").contains("$0.0008");
		assertThat(table).doesNotContain("측정할");
		assertThat(output.getOut()).contains(table);
		assertThat(output.getAll()).doesNotContain("측정할");
	}
	@Test
	void measureCountsTokensOfFailedAttemptsLikeTheBudget() {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "첫째 글");
		data.review("R-2", PKG, Market.JP, "2026-11-21", 2, "둘째 글");
		// R-2의 유형 판단은 응답을 받았지만 쓸 수 없어 실패한다(토큰 500/100). R-1은 정상(100/20).
		ports.llm().enqueueFailure(CallType.TYPE_JUDGE, new PortCallException("JSON 아님", 500, 100));
		ports.llm().enqueue(CallType.TYPE_JUDGE, SeedCommandsTests.notBug());

		String table = measurer.measure();

		String[] lines = table.split("\n");
		// 0.0005M × $4 + 0.0001M × $20 = 0.002 + 0.002
		assertThat(lines[2]).startsWith("| R-2 | 1 | 500 | 100 |").contains("$0.004");
		assertThat(lines[3]).startsWith("| R-1 | 1 | 100 | 20 |");
	}
}
