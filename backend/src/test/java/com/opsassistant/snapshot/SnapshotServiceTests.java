package com.opsassistant.snapshot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.UpdateKind;
import com.opsassistant.common.type.Urgency;
import com.opsassistant.counting.CountRules;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueFact;
import com.opsassistant.counting.InfoCheckFact;
import com.opsassistant.counting.JudgmentFact;
import com.opsassistant.counting.MarketRange;
import com.opsassistant.counting.PostFact;
import com.opsassistant.counting.PostState;
import com.opsassistant.counting.RequiredInfoRule;
import com.opsassistant.counting.UpdateFact;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.common.type.RunKind;
import com.opsassistant.common.type.StepName;
import com.opsassistant.common.type.StepStatus;
import com.opsassistant.issue.IssueQueryService;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.replay.PostRunCompletion;
import com.opsassistant.replay.Run;
import com.opsassistant.seed.process.ProcessedPost;
import com.opsassistant.seed.process.StepLine;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
		+ "com.opsassistant.snapshot.SqlRecorder")
@Import(EmbeddedPostgresConfig.class)
class SnapshotServiceTests {

	static final List<String> ALL_TABLES = List.of("app", "app_market", "app_update", "change_item",
			"release_note", "post", "post_judgment", "post_summary", "issue", "issue_membership", "issue_impact",
			"manual_clause", "post_info_check", "issue_action", "draft", "prep_card", "prep_card_item",
			"run", "run_step", "visitor", "visitor_replay", "visitor_post_move", "visitor_release_note",
			"approval_record", "visitor_resolution");

	/** post 표에서 body 열을 고르는 SQL. */
	private static final Pattern POST_BODY = Pattern.compile("(?is)select\\b.*\\.body\\b.*\\bfrom\\s+post\\s");

	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	FixedSnapshotProvider provider;
	@Autowired
	VisibleStateService visibleStates;

	@Autowired
	PostRunCompletion completion;
	@Autowired
	TransactionTemplate tx;
	@Autowired
	IssueQueryService issues;

	@Test
	void liveResultSurvivesReconnectAndOnlyOverridesTheVisitorsOwnJudgment() {
		Run run = new Run("run-P1", RunKind.POST, "P1", null, "test", Instant.EPOCH, 0, 0);
		var judgment = new PostJudgment("P1", TypeLabel.BUG, null, "실제 증상", Urgency.HIGH, "긴급 사유",
				"진입", PostResult.ATTACHED, null, "ISS-A", "연결 근거", "갱신된 요약");
		var steps = List.of(new StepLine(StepName.TYPE, StepStatus.DONE, "분류 결과", 7));
		var processed = new ProcessedPost("P1", Instant.EPOCH, "test", 0, 0, judgment, null, null, null, steps);

		var event = tx.execute(status -> completion.completeLive(run, "vB", processed));
		assertThat(event.applied()).isTrue();
		assertThat(event.affectedIssueIds()).containsExactly("ISS-A");
		assertThat(event.post().urgency()).isEqualTo(Urgency.HIGH);
		assertThat(event.post().symptomKo()).isEqualTo("실제 증상");
		assertThat(completion.existingLive("vB", "P1")).isEqualTo(steps);
		assertThat(completion.existingLive("vA", "P1")).isEmpty();
		var repeated = tx.execute(status -> completion.complete(run, "vB"));
		assertThat(repeated.applied()).isFalse();
		assertThat(repeated.post()).isEqualTo(event.post());

		var visitor = visibleStates.forVisitor("pkg", "vB");
		assertThat(visitor.isIssueVisible("ISS-P")).isFalse();
		assertThat(visitor.postsOf("ISS-A")).extracting(PostFact::id).contains("P1");
		assertThat(issues.detail("ISS-A", "vB").summary()).isEqualTo("갱신된 요약");
		assertThat(issues.detail("ISS-A", "vA").summary()).isNull();
		assertThat(visibleStates.forVisitor("pkg", "vA").postsOf("ISS-P")).extracting(PostFact::id)
				.containsExactly("P1");
		assertThat(provider.get("pkg").judgments().get("P1").result()).isEqualTo(PostResult.NEW_ISSUE);
	}

	@BeforeEach
	void seed() {
		jdbc.execute("TRUNCATE " + String.join(", ", ALL_TABLES) + " RESTART IDENTITY CASCADE");
		provider.invalidateAll();

		jdbc.update("INSERT INTO app VALUES ('pkg', '앱', 'アプリ', true), ('other', '다른 앱', '他', false)");
		jdbc.update("INSERT INTO visitor VALUES ('vA', now(), now()), ('vB', now(), now())");
		jdbc.update("""
				INSERT INTO app_market VALUES
				  ('pkg', 'JP', 100, false, '2026-03-30', '2026-03-30', '2026-12-03'),
				  ('pkg', 'KR', 100, false, '2025-12-04', '2025-12-04', '2026-12-03'),
				  ('other', 'KR', 5, false, '2026-01-01', '2026-01-01', '2026-12-03')""");
		jdbc.update("""
				INSERT INTO app_update (id, package_id, kind, label, base_date, base_date_estimated, first_seen_on,
				  planned, synthetic) VALUES
				  ('UPD-1', 'pkg', 'VERSION', '3.1.0', '2026-11-17', true, '2026-11-17', false, false),
				  ('UPD-X', 'other', 'VERSION', '1.0.0', '2026-11-01', false, null, false, false)""");
		post("A1", "REVIEW", "pkg", "'JP'", "ja", "2026-11-20", "'3.1.0'", "INITIAL", false);
		post("A2", "REVIEW", "pkg", "'JP'", "ja", "2026-11-21", "NULL", "INITIAL", false);
		post("H1", "REVIEW", "pkg", "'KR'", "ko", "2026-11-22", "'3.1.0'", "INITIAL", false);
		post("N1", "REVIEW", "pkg", "'KR'", "ko", "2026-11-23", "'3.1.0'", "NONE", false);
		post("P1", "INQUIRY", "pkg", "NULL", "ko", "2026-11-25", "NULL", "PENDING", true);
		post("X1", "REVIEW", "other", "'KR'", "ko", "2026-11-20", "NULL", "NONE", false);
		jdbc.update("""
				INSERT INTO issue (id, package_id, title, origin, visitor_id, created_at) VALUES
				  ('ISS-A', 'pkg', '이슈 A', 'FIXED', NULL, now()),
				  ('ISS-P', 'pkg', '재생 이슈', 'PENDING_REPLAY', NULL, now()),
				  ('ISS-V-A', 'pkg', 'A가 만든 이슈', 'VISITOR', 'vA', now()),
				  ('ISS-X', 'other', '다른 앱 이슈', 'FIXED', NULL, now())""");
		jdbc.update("""
				INSERT INTO post_judgment (post_id, type_label, urgency, result, hold_reason, issue_id, reason) VALUES
				  ('A1', 'BUG', 'HIGH', 'ATTACHED', NULL, 'ISS-A', '이유'),
				  ('A2', 'BUG', 'LOW', 'NEW_ISSUE', NULL, 'ISS-A', '이유'),
				  ('H1', 'BUG', 'NORMAL', 'HOLD', 'STAGE_UNKNOWN', NULL, NULL),
				  ('P1', 'BUG', 'LOW', 'NEW_ISSUE', NULL, 'ISS-P', '이유')""");
		jdbc.update("INSERT INTO issue_membership VALUES ('A1', 'ISS-A'), ('A2', 'ISS-A')");
		jdbc.update("""
				INSERT INTO manual_clause VALUES
				  ('bug-report#M-01', 'M-01', 'REQUIRED_INFO', '기기 정보', '본문', 'DEVICE', '{REVIEW,INQUIRY}', true),
				  ('bug-report#M-02', 'M-02', 'ORDER', '순서', '본문', NULL, '{REVIEW}', true)""");
		jdbc.update("""
				INSERT INTO post_info_check VALUES
				  ('A1', 'DEVICE', 'bug-report#M-01', 'CONFIRMED'),
				  ('X1', 'DEVICE', 'bug-report#M-01', 'MISSING')""");
		// 방문자 A만: P1 재생, H1을 이슈 A로, A2를 자기 이슈로.
		jdbc.update("INSERT INTO visitor_replay VALUES ('vA', 'P1', now())");
		jdbc.update("""
				INSERT INTO visitor_post_move (visitor_id, post_id, from_issue_id, to_issue_id, to_state, moved_at)
				VALUES ('vA', 'H1', NULL, 'ISS-A', 'ISSUE', '2026-12-10T00:00:00Z'),
				       ('vA', 'A2', 'ISS-A', 'ISS-V-A', 'ISSUE', '2026-12-10T00:01:00Z'),
				       ('vA', 'X1', NULL, NULL, 'OTHER', '2026-12-10T00:02:00Z')""");
	}

	private void post(String id, String channel, String pkg, String market, String lang, String date, String version,
			String role, boolean synthetic) {
		jdbc.update("INSERT INTO post (id, channel, package_id, market, lang, posted_on, app_version, body, seed_role,"
				+ " answerable, synthetic) VALUES ('" + id + "', '" + channel + "', '" + pkg + "', " + market + ", '"
				+ lang + "', '" + date + "', " + version + ", '본문 " + id + "', '" + role + "', true, " + synthetic
				+ ")");
	}

	@Test
	void snapshotLoadsPostsJudgmentsMembershipWithoutBodies() {
		SqlRecorder.SQL.clear();
		FixedSnapshot s = provider.get("pkg");

		assertThat(s.packageId()).isEqualTo("pkg");
		assertThat(s.appProcessed()).isTrue();
		assertThat(s.posts()).containsExactlyInAnyOrder(
				new PostFact("A1", Channel.REVIEW, Market.JP, "ja", LocalDate.of(2026, 11, 20), "3.1.0", SeedRole.INITIAL),
				new PostFact("A2", Channel.REVIEW, Market.JP, "ja", LocalDate.of(2026, 11, 21), null, SeedRole.INITIAL),
				new PostFact("H1", Channel.REVIEW, Market.KR, "ko", LocalDate.of(2026, 11, 22), "3.1.0", SeedRole.INITIAL),
				new PostFact("N1", Channel.REVIEW, Market.KR, "ko", LocalDate.of(2026, 11, 23), "3.1.0", SeedRole.NONE),
				new PostFact("P1", Channel.INQUIRY, null, "ko", LocalDate.of(2026, 11, 25), null, SeedRole.PENDING));
		assertThat(s.judgments()).hasSize(4).containsEntry("H1",
				new JudgmentFact("H1", PostResult.HOLD, HoldReason.STAGE_UNKNOWN, null, TypeLabel.BUG, Urgency.NORMAL));
		assertThat(s.judgments().get("P1").issueId()).isEqualTo("ISS-P");
		assertThat(s.initialMembership()).containsExactlyInAnyOrderEntriesOf(
				java.util.Map.of("A1", "ISS-A", "A2", "ISS-A"));
		assertThat(s.issues()).containsExactlyInAnyOrder(
				new IssueFact("ISS-A", IssueOrigin.FIXED, null, "이슈 A"),
				new IssueFact("ISS-P", IssueOrigin.PENDING_REPLAY, null, "재생 이슈"));
		assertThat(s.updates()).containsExactly(
				new UpdateFact("UPD-1", "3.1.0", UpdateKind.VERSION, LocalDate.of(2026, 11, 17), true, false));
		assertThat(s.ranges()).containsExactlyInAnyOrder(
				new MarketRange(Market.JP, LocalDate.of(2026, 3, 30), LocalDate.of(2026, 12, 3)),
				new MarketRange(Market.KR, LocalDate.of(2025, 12, 4), LocalDate.of(2026, 12, 3)));
		assertThat(s.infoChecks()).containsExactly(new InfoCheckFact("A1", InfoKey.DEVICE, InfoStatus.CONFIRMED));
		assertThat(s.requiredInfoRules()).containsExactly(new RequiredInfoRule(InfoKey.DEVICE, "bug-report#M-01",
				"기기 정보", Set.of(Channel.REVIEW, Channel.INQUIRY)));

		// 패턴 자체 확인: 엔티티로 글을 읽는 SQL이면 걸린다.
		assertThat(POST_BODY.matcher("select p1_0.id,p1_0.answerable,p1_0.body from post p1_0 where p1_0.package_id=?").find()).isTrue();
		assertThat(SqlRecorder.SQL).isNotEmpty();
		assertThat(SqlRecorder.SQL).noneMatch(sql -> POST_BODY.matcher(sql).find());
	}

	@Test
	void snapshotIsCachedUntilInvalidated() {
		FixedSnapshot first = provider.get("pkg");
		post("A3", "REVIEW", "pkg", "'JP'", "ja", "2026-11-24", "NULL", "NONE", false);

		assertThat(provider.get("pkg")).isSameAs(first);
		provider.invalidateAll();
		FixedSnapshot reloaded = provider.get("pkg");
		assertThat(reloaded).isNotSameAs(first);
		assertThat(reloaded.posts()).extracting(PostFact::id).contains("A3");
	}

	@Test
	void snapshotUnknownAppIs404() {
		assertThatThrownBy(() -> provider.get("no-such-app"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
	}

	@Test
	void visibleStateService_appliesOnlyThatVisitorsRowsAndIssues() {
		VisibleState a = visibleStates.forVisitor("pkg", "vA");
		VisibleState b = visibleStates.forVisitor("pkg", "vB");
		VisibleState basis = visibleStates.basis("pkg");

		assertThat(a.stateOf("P1").orElseThrow().issueId()).isEqualTo("ISS-P");
		assertThat(a.isIssueVisible("ISS-P")).isTrue();
		assertThat(a.isIssueVisible("ISS-V-A")).isTrue();
		assertThat(a.stateOf("H1").orElseThrow()).isEqualTo(new PostState("H1", PostResult.ATTACHED, "ISS-A", null, true));
		assertThat(a.postsOf("ISS-V-A")).extracting(PostFact::id).containsExactly("A2");
		assertThat(a.postsOf("ISS-A")).extracting(PostFact::id).containsExactlyInAnyOrder("A1", "H1");

		for (VisibleState other : List.of(b, basis)) {
			assertThat(other.stateOf("P1")).isEmpty();
			assertThat(other.isIssueVisible("ISS-P")).isFalse();
			assertThat(other.isIssueVisible("ISS-V-A")).isFalse();
			assertThat(other.stateOf("H1").orElseThrow().result()).isEqualTo(PostResult.HOLD);
			assertThat(other.postsOf("ISS-A")).extracting(PostFact::id).containsExactlyInAnyOrder("A1", "A2");
		}
	}

	@Test
	void visibleStateService_rulesComeFromSettings() {
		assertThat(visibleStates.rules()).isEqualTo(new CountRules(14, 10, 3, 10, LocalDate.of(2026, 11, 3),
				LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 4)));
	}
}
