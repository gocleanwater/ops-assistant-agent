package com.opsassistant.seed.cli;

import static com.opsassistant.seed.process.ProcessFixture.PKG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.seed.SeedCommandException;
import com.opsassistant.seed.guard.BudgetGuard;
import com.opsassistant.seed.load.SeedLoader;
import com.opsassistant.seed.measure.SeedMeasurer;
import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.process.ProcessFixture;
import com.opsassistant.seed.verify.SeedVerifier;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.ScriptedLlm;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** 시드 실행 흐름 — check / process / reprocess (기능명세서 1장 시드 처리 ①~④, 재개·재처리). */
@SpringBootTest
@Import({EmbeddedPostgresConfig.class, SeedCliPortsConfig.class, ProcessFixture.class})
@ExtendWith(OutputCaptureExtension.class)
class SeedCommandsTests {

	static final List<String> FIXED_AND_VISITOR_TABLES = List.of("post_judgment", "issue", "issue_membership",
			"issue_impact", "post_info_check", "issue_action", "draft", "prep_card", "prep_card_item", "run",
			"run_step", "visitor", "visitor_replay", "visitor_post_move", "visitor_release_note", "approval_record",
			"visitor_resolution");

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired ProcessFixture data;
	@Autowired SeedCliPortsConfig.Ports ports;
	@Autowired SeedCommands commands;
	@Autowired SeedLoader loader;
	@Autowired SeedVerifier verifier;
	@Autowired SeedMeasurer measurer;
	@Autowired PostRepository posts;
	@Autowired PostJudgmentRepository judgments;
	@Autowired ManualClauseRepository clauses;
	@Autowired FixedSnapshotProvider snapshots;
	@Autowired JdbcTemplate jdbc;

	@BeforeEach
	void setUp() {
		ports.reset(null);
		data.reset();
	}

	private ScriptedLlm llm() {
		return ports.llm();
	}

	private SeedRunner runner() {
		return new SeedRunner(loader, commands, verifier, measurer);
	}

	static DefaultApplicationArguments args(String command) {
		return new DefaultApplicationArguments("--seed.command=" + command);
	}

	int count(String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	/** RAG /health가 DB와 같은 건수를 돌려주게 한다(색인 대상 = PENDING이 아닌 글 전부). */
	void healthMatchesDb() {
		int indexed = jdbc.queryForObject("select count(*) from post where seed_role <> 'PENDING'", Integer.class);
		ports.rag().healthResult(new RagHealth("ok", indexed, count("manual_clause"), "scripted", Instant.EPOCH));
	}

	static String notBug() {
		return ProcessFixture.type("OTHER", "NONE", "", "LOW", "버그가 아님");
	}

	static String actions() {
		ObjectNode n = JSON.createObjectNode();
		n.putArray("items");
		return JSON.writeValueAsString(n);
	}

	static String ticket() {
		ObjectNode n = JSON.createObjectNode();
		n.put("title", "유료 구역 진입 시 타이틀 복귀");
		n.put("symptom", "유료 구역에 들어가면 타이틀로 돌아간다.");
		n.put("reproHints", "구역 입장 직후 발생");
		n.put("severity", "HIGH");
		n.put("severityReason", "유료 구역을 쓸 수 없다.");
		return JSON.writeValueAsString(n);
	}

	Post pending(String id, String body) {
		Post p = posts.save(new Post(id, Channel.INQUIRY, PKG, null, "ko", LocalDate.parse("2026-11-20"), null, null,
				body, null, SeedRole.PENDING, null, true, true, null));
		snapshots.invalidateAll();
		return p;
	}

	Post background(String id, String body) {
		Post p = posts.save(new Post(id, Channel.REVIEW, PKG, Market.JP, "ja", LocalDate.parse("2026-11-20"), 3,
				"3.1.0", body, null, SeedRole.NONE, null, false, false, null));
		snapshots.invalidateAll();
		return p;
	}

	void clause(String id) {
		clauses.save(new ManualClause(id, id, ClauseKind.HANDOFF, "개발팀 전달", "재현되면 전달한다.", null,
				List.of("REVIEW", "INQUIRY"), true));
	}

	static int indexOfBody(List<LlmCall> calls, String body) {
		for (int i = 0; i < calls.size(); i++) {
			if (calls.get(i).user().contains(body)) {
				return i;
			}
		}
		return -1;
	}

	// ---------------------------------------------------------------- check

	@Test
	void seedStopsWhenRagHealthCountDiffers() {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "본문 하나");
		data.review("R-2", PKG, Market.JP, "2026-11-21", 2, "본문 둘");
		pending("Q-P1", "재생 대기 글");
		clause("bug-report#M-05");
		// 색인 대상은 2건(PENDING 제외)인데 RAG는 3건이라고 한다.
		ports.rag().healthResult(new RagHealth("ok", 3, 1, "scripted", Instant.EPOCH));

		assertThatThrownBy(() -> commands.check()).isInstanceOf(SeedCommandException.class)
				.hasMessageContaining("RAG");
		assertThat(runner().execute(args("check"))).isEqualTo(1);
		assertThat(runner().execute(args("process"))).isEqualTo(1);
		assertThat(count("post_judgment")).isZero();
		assertThat(llm().callCount()).isZero();

		// 조항 수만 달라도 멈춘다.
		ports.rag().healthResult(new RagHealth("ok", 2, 2, "scripted", Instant.EPOCH));
		assertThat(runner().execute(args("process"))).isEqualTo(1);
		assertThat(llm().callCount()).isZero();

		// 같으면 통과한다.
		ports.rag().healthResult(new RagHealth("ok", 2, 1, "scripted", Instant.EPOCH));
		assertThat(runner().execute(args("check"))).isZero();
	}

	@Test
	void checkStopsWhenRagIsUnreachable() {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "본문 하나");
		ports.rag().failWith(new PortCallException("RAG 연결 실패", null));

		assertThatThrownBy(() -> commands.check()).isInstanceOf(SeedCommandException.class)
				.hasMessageContaining("RAG");
		assertThat(runner().execute(args("process"))).isEqualTo(1);
		assertThat(count("post_judgment")).isZero();
		assertThat(llm().callCount()).isZero();
	}

	// ---------------------------------------------------------------- process

	@Test
	void initialPostsProcessedInSeedOrder() {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 2, "둘째로 처리할 글");
		data.review("R-2", PKG, Market.JP, "2026-11-20", 3, "셋째로 처리할 글");
		data.review("R-3", PKG, Market.JP, "2026-11-21", 1, "첫째로 처리할 글");
		pending("Q-P1", "재생 대기 글");
		background("R-9", "처리 대상이 아닌 글");
		healthMatchesDb();
		for (int i = 0; i < 3; i++) {
			llm().enqueue(CallType.TYPE_JUDGE, notBug());
		}

		ProcessReport report = commands.process();

		List<LlmCall> calls = llm().calls(CallType.TYPE_JUDGE);
		assertThat(calls).hasSize(3);
		assertThat(indexOfBody(calls, "첫째로 처리할 글")).isEqualTo(0);
		assertThat(indexOfBody(calls, "둘째로 처리할 글")).isEqualTo(1);
		assertThat(indexOfBody(calls, "셋째로 처리할 글")).isEqualTo(2);
		assertThat(report.postsProcessed()).isEqualTo(3);
		assertThat(judgments.findAll()).extracting(PostJudgment::getPostId)
				.containsExactlyInAnyOrder("R-1", "R-2", "R-3");
		assertThat(judgments.findById("R-1").orElseThrow().getResult()).isEqualTo(PostResult.NOT_GROUPED);
	}

	@Test
	void resumeSkipsPostsWithJudgment() {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "이미 처리한 글");
		data.review("R-2", PKG, Market.JP, "2026-11-21", 2, "아직 처리하지 않은 글");
		judgments.save(new PostJudgment("R-1", TypeLabel.OTHER, null, null, null, null, null, PostResult.HOLD,
				com.opsassistant.common.type.HoldReason.PROCESS_FAILED, null, null, null));
		healthMatchesDb();
		llm().enqueue(CallType.TYPE_JUDGE, notBug());

		ProcessReport report = commands.process();

		assertThat(llm().calls()).hasSize(1);
		assertThat(llm().calls().get(0).user()).contains("아직 처리하지 않은 글");
		assertThat(report.postsProcessed()).isEqualTo(1);
		assertThat(judgments.findById("R-1").orElseThrow().getResult()).isEqualTo(PostResult.HOLD);
		assertThat(judgments.findById("R-2").orElseThrow().getResult()).isEqualTo(PostResult.NOT_GROUPED);

		// 다시 돌리면 할 글이 없다.
		ProcessReport again = commands.process();
		assertThat(again.postsProcessed()).isZero();
		assertThat(llm().calls()).hasSize(1);
	}

	@Test
	void laterPostSeesIssueCreatedByEarlierPost(CapturedOutput output) {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "유료 구역에 들어가면 타이틀로 돌아가요");
		data.review("R-2", PKG, Market.JP, "2026-11-21", 2, "구역 입장 때 타이틀 화면으로 튕겨요");
		healthMatchesDb();
		llm().enqueue(CallType.TYPE_JUDGE, ProcessFixture.bug("유료 구역 진입 시 타이틀 복귀"));
		llm().enqueue(CallType.GROUPING, ProcessFixture.newIssue("타이틀 복귀 오류"));
		llm().enqueue(CallType.SUMMARY, ProcessFixture.summary("유료 구역에 들어가면 타이틀로 돌아간다."));
		llm().enqueue(CallType.TYPE_JUDGE, ProcessFixture.bug("구역 입장 때 타이틀 복귀"));
		llm().enqueue(CallType.GROUPING, ProcessFixture.attach("ISS-001"));
		llm().enqueue(CallType.SUMMARY, ProcessFixture.summary("유료 구역에 들어가면 타이틀로 돌아간다(2건)."));
		// 이슈 단계: 업데이트·매뉴얼이 없어 할 일과 티켓만 부른다.
		llm().enqueue(CallType.ACTIONS, actions());
		llm().enqueue(CallType.TICKET, ticket());

		ProcessReport report = commands.process();

		List<LlmCall> grouping = llm().calls(CallType.GROUPING);
		assertThat(grouping).hasSize(2);
		assertThat(grouping.get(0).user()).doesNotContain("ISS-001");
		assertThat(grouping.get(1).user()).contains("ISS-001");
		assertThat(judgments.findById("R-1").orElseThrow().getResult()).isEqualTo(PostResult.NEW_ISSUE);
		assertThat(judgments.findById("R-2").orElseThrow().getResult()).isEqualTo(PostResult.ATTACHED);
		assertThat(jdbc.queryForList("select issue_id from issue_membership order by post_id", String.class))
				.containsExactly("ISS-001", "ISS-001");
		assertThat(jdbc.queryForObject("select count(*) from draft where issue_id = 'ISS-001' and kind = 'TICKET'",
				Integer.class)).isEqualTo(1);
		assertThat(report.issuesProcessed()).containsExactly("ISS-001");

		// 끝 줄: 처리 건수, 호출 수, 토큰, 예상 비용(호출 8회 × 입력 100·출력 20).
		BudgetGuard.Usage usage = report.usage();
		assertThat(usage.totalCalls()).isEqualTo(8);
		assertThat(usage.inputTokens()).isEqualTo(800);
		assertThat(usage.outputTokens()).isEqualTo(160);
		assertThat(output.getAll()).contains("글 2건").contains("이슈 1건").contains("Claude 호출 8회")
				.contains("입력 토큰 800").contains("출력 토큰 160").contains("$0.0064");
		assertThat(output.getAll()).doesNotContain("유료 구역에 들어가면 타이틀로 돌아가요");
	}

	@Test
	void budgetStopKeepsFinishedPostsAndResumes() {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "첫째 글");
		data.review("R-2", PKG, Market.JP, "2026-11-21", 2, "둘째 글");
		data.review("R-3", PKG, Market.JP, "2026-11-22", 3, "셋째 글");
		healthMatchesDb();
		// 호출 한 번 = 입력 100 × $4 + 출력 20 × $20 (/100만) = $0.0008. 상한 $0.0016이면 두 번째 호출 뒤 멈춘다.
		ports.newGuard(new BigDecimal("0.0016"));
		for (int i = 0; i < 3; i++) {
			llm().enqueue(CallType.TYPE_JUDGE, notBug());
		}

		assertThatThrownBy(() -> commands.process()).isInstanceOf(BudgetExceededException.class);
		assertThat(judgments.findAll()).extracting(PostJudgment::getPostId).containsExactlyInAnyOrder("R-1", "R-2");
		assertThat(count("run")).isEqualTo(2);

		// 실행기도 종료 코드 1로 멈춘다.
		assertThat(runner().execute(args("process"))).isEqualTo(1);

		// 상한을 풀고 다시 돌리면 R-3부터 이어서 한다.
		ports.newGuard(null);
		ProcessReport report = commands.process();
		assertThat(report.postsProcessed()).isEqualTo(1);
		assertThat(judgments.findAll()).extracting(PostJudgment::getPostId)
				.containsExactlyInAnyOrder("R-1", "R-2", "R-3");
		assertThat(llm().calls(CallType.TYPE_JUDGE)).hasSize(3);
		assertThat(llm().calls(CallType.TYPE_JUDGE).get(2).user()).contains("셋째 글");
	}

	// ---------------------------------------------------------------- reprocess

	@Test
	void reprocessClearsFixedAndVisitorState() {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "첫째 글");
		data.review("R-2", PKG, Market.JP, "2026-11-21", 2, "둘째 글");
		pending("Q-P1", "재생 대기 글");
		clause("bug-report#M-05");
		data.issue("ISS-001", PKG, "옛 이슈", "옛 요약");
		data.member("R-1", "ISS-001");
		jdbc.update("insert into run (id, kind, post_id, model, executed_at, input_tokens, output_tokens) "
				+ "values ('RUN-post-R-1', 'POST', 'R-1', 'm', now(), 1, 1)");
		jdbc.update("insert into run_step (run_id, seq, step, status, summary, gap_ms) "
				+ "values ('RUN-post-R-1', 1, 'TYPE', 'DONE', '옛 줄', 0)");
		jdbc.update("insert into draft (id, kind, issue_id, narrative) values ('DRF-T', 'TICKET', 'ISS-001', '{}'::jsonb)");
		String visitor = "cccccccc-cccc-cccc-cccc-cccccccccccc";
		jdbc.update("insert into visitor (id, first_seen_at, last_seen_at) values (?, now(), now())", visitor);
		jdbc.update("insert into issue (id, package_id, title, origin, visitor_id, created_at) "
				+ "values ('ISS-V-1', ?, '방문자 이슈', 'VISITOR', ?, now())", PKG, visitor);
		jdbc.update("insert into visitor_replay (visitor_id, post_id, applied_at) values (?, 'Q-P1', now())", visitor);
		jdbc.update("insert into visitor_post_move (visitor_id, post_id, from_issue_id, to_issue_id, to_state, moved_at) "
				+ "values (?, 'R-1', 'ISS-001', 'ISS-V-1', 'ISSUE', now())", visitor);
		jdbc.update("insert into approval_record (visitor_id, target_type, draft_id, action, edited, body_snapshot, "
				+ "basis_snapshot, counts_snapshot, counts_version, decided_at, superseded) "
				+ "values (?, 'DRAFT', 'DRF-T', 'APPROVE', false, '{}'::jsonb, '{}'::jsonb, '{}'::jsonb, 'v', now(), false)",
				visitor);
		jdbc.update("insert into visitor_resolution (visitor_id, issue_id, resolved_at) values (?, 'ISS-001', now())",
				visitor);
		snapshots.invalidateAll();
		healthMatchesDb();
		llm().enqueue(CallType.TYPE_JUDGE, notBug());
		llm().enqueue(CallType.TYPE_JUDGE, notBug());

		ProcessReport report = commands.reprocess();

		// 적재한 표는 그대로.
		assertThat(count("post")).isEqualTo(3);
		assertThat(count("manual_clause")).isEqualTo(1);
		assertThat(count("app")).isEqualTo(2);
		// 고정 데이터와 방문자 상태는 지워지고 처음부터 다시 처리했다.
		for (String table : FIXED_AND_VISITOR_TABLES) {
			int expected = switch (table) {
				case "post_judgment", "run" -> 2;
				case "run_step" -> 10;
				default -> 0;
			};
			assertThat(count(table)).as(table).isEqualTo(expected);
		}
		assertThat(report.postsProcessed()).isEqualTo(2);
		assertThat(judgments.findById("R-1").orElseThrow().getResult()).isEqualTo(PostResult.NOT_GROUPED);
		assertThat(llm().calls(CallType.TYPE_JUDGE)).hasSize(2);
	}

	// ---------------------------------------------------------------- measure

	@Test
	void measureStopsWhenListEmpty() {
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "첫째 글");
		assertThatThrownBy(() -> measurer.measure()).isInstanceOf(SeedCommandException.class)
				.hasMessageContaining("measure-post-ids");
		assertThat(runner().execute(args("measure"))).isEqualTo(1);
		assertThat(llm().callCount()).isZero();
	}

	@Test
	void unknownCommandStillExitsTwo() {
		assertThat(runner().execute(args("nope"))).isEqualTo(2);
	}
}
