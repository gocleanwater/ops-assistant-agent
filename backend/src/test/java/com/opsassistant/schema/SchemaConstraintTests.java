package com.opsassistant.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.support.EmbeddedPostgresConfig;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** ERD(docs/planning/03-erd.md)의 검사·유일·표 구성을 DB에 직접 넣어 확인한다. */
@SpringBootTest
@Import(EmbeddedPostgresConfig.class)
class SchemaConstraintTests {

	static final List<String> ALL_TABLES = List.of("live_play_daily_usage", "app", "app_market", "app_update", "change_item",
			"release_note", "post", "post_judgment", "post_summary", "issue", "issue_membership", "issue_impact",
			"manual_clause", "post_info_check", "issue_action", "draft", "prep_card", "prep_card_item",
			"run", "run_step", "visitor", "visitor_replay", "visitor_post_move", "visitor_release_note",
			"approval_record", "visitor_resolution");

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void clean() {
		jdbc.execute("TRUNCATE " + String.join(", ", ALL_TABLES) + " RESTART IDENTITY CASCADE");
		jdbc.update("INSERT INTO app (package_id, name_ko, name_ja, processed) VALUES ('pkg', '앱', 'アプリ', true)");
		jdbc.update("INSERT INTO visitor (id, first_seen_at, last_seen_at) VALUES ('v1', now(), now())");
	}

	// ---------- helpers ----------

	void post(String id, String channel, String market, boolean synthetic) {
		jdbc.update("""
				INSERT INTO post (id, channel, package_id, market, lang, posted_on, body, seed_role, answerable, synthetic)
				VALUES (?, ?, 'pkg', ?, 'ko', DATE '2026-11-10', '본문', 'INITIAL', true, ?)
				""", id, channel, market, synthetic);
	}

	void reviewPost(String id) {
		post(id, "REVIEW", "KR", false);
	}

	void inquiryPost(String id) {
		post(id, "INQUIRY", null, true);
	}

	void issue(String id, String origin, String visitorId) {
		jdbc.update("""
				INSERT INTO issue (id, package_id, title, origin, visitor_id, created_at)
				VALUES (?, 'pkg', '제목', ?, ?, now())
				""", id, origin, visitorId);
	}

	void draft(String id, String kind, String issueId, String postId) {
		jdbc.update("""
				INSERT INTO draft (id, kind, issue_id, post_id, lang, narrative)
				VALUES (?, ?, ?, ?, NULL, '{}'::jsonb)
				""", id, kind, issueId, postId);
	}

	void judgment(String postId, String typeLabel, String bugSymptom, String urgency) {
		jdbc.update("""
				INSERT INTO post_judgment (post_id, type_label, bug_symptom, urgency, result)
				VALUES (?, ?, ?, ?, 'NOT_GROUPED')
				""", postId, typeLabel, bugSymptom, urgency);
	}

	void approval(Object draftId, Object prepItemId, String targetType, String countsVersion, String countsSnapshot,
			boolean superseded) {
		jdbc.update("""
				INSERT INTO approval_record (visitor_id, target_type, draft_id, prep_card_item_id, action, edited,
				    body_snapshot, basis_snapshot, counts_snapshot, counts_version, decided_at, superseded)
				VALUES ('v1', ?, ?, ?, 'APPROVE', false, '{}'::jsonb, '{}'::jsonb, ?::jsonb, ?, now(), ?)
				""", targetType, draftId, prepItemId, countsSnapshot, countsVersion, superseded);
	}

	void run(String id, String kind, String postId, String prepCardId) {
		jdbc.update("""
				INSERT INTO run (id, kind, post_id, prep_card_id, model, executed_at, input_tokens, output_tokens)
				VALUES (?, ?, ?, ?, 'claude-opus-5-5', now(), 1, 1)
				""", id, kind, postId, prepCardId);
	}

	void prepFixtures() {
		jdbc.update("""
				INSERT INTO app_update (id, package_id, kind, label, base_date_estimated, planned, synthetic)
				VALUES ('UPD-1', 'pkg', 'VERSION', '3.1.0', false, true, true)
				""");
		jdbc.update("""
				INSERT INTO release_note (id, update_id, revision, content_hash, superseded, synthetic)
				VALUES ('RN-1', 'UPD-1', 1, 'h1', false, true)
				""");
		jdbc.update("""
				INSERT INTO change_item (id, update_id, release_note_id, kind, title, description, synthetic)
				VALUES ('CHG-1', 'UPD-1', 'RN-1', 'GACHA', 't', 'd', true)
				""");
		jdbc.update("INSERT INTO prep_card (id, release_note_id, basis_at) VALUES ('PC-1', 'RN-1', now())");
		jdbc.update("""
				INSERT INTO prep_card_item (id, card_id, change_item_id, seq, basis_type, basis_clause_ids, narrative)
				VALUES ('PCI-1', 'PC-1', 'CHG-1', 1, 'NONE', ARRAY[]::text[], '{}'::jsonb)
				""");
	}

	// ---------- post ----------

	@Test
	void reviewWithoutMarketIsRejected() {
		assertThatThrownBy(() -> post("R-1", "REVIEW", null, false))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void reviewMarkedSyntheticIsRejected() {
		assertThatThrownBy(() -> post("R-1", "REVIEW", "KR", true))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void inquiryWithMarketIsRejected() {
		assertThatThrownBy(() -> post("Q-1", "INQUIRY", "KR", true))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void inquiryNotSyntheticIsRejected() {
		assertThatThrownBy(() -> post("Q-1", "INQUIRY", null, false))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void validReviewAndInquiryAreAccepted() {
		assertThatCode(() -> {
			reviewPost("R-1");
			inquiryPost("Q-1");
		}).doesNotThrowAnyException();
	}

	// ---------- issue ----------

	@Test
	void fr17_postBelongsToOneIssueOnly() {
		reviewPost("R-1");
		issue("ISS-1", "FIXED", null);
		issue("ISS-2", "FIXED", null);
		jdbc.update("INSERT INTO issue_membership (post_id, issue_id) VALUES ('R-1', 'ISS-1')");
		assertThatThrownBy(() -> jdbc.update("INSERT INTO issue_membership (post_id, issue_id) VALUES ('R-1', 'ISS-2')"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void visitorIssueRequiresVisitorId() {
		assertThatThrownBy(() -> issue("ISS-V-1", "VISITOR", null)).isInstanceOf(DataIntegrityViolationException.class);
		assertThatCode(() -> issue("ISS-V-2", "VISITOR", "v1")).doesNotThrowAnyException();
	}

	@Test
	void fixedIssueMustNotHaveVisitorId() {
		assertThatThrownBy(() -> issue("ISS-1", "FIXED", "v1")).isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> issue("ISS-2", "PENDING_REPLAY", "v1"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	// ---------- draft ----------

	@Test
	void draftAnswerRequiresPost_othersForbidPost() {
		issue("ISS-1", "FIXED", null);
		reviewPost("R-1");
		assertThatThrownBy(() -> draft("D-1", "ANSWER", "ISS-1", null))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> draft("D-2", "TICKET", "ISS-1", "R-1"))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatCode(() -> {
			draft("D-3", "ANSWER", "ISS-1", "R-1");
			draft("D-4", "TICKET", "ISS-1", null);
		}).doesNotThrowAnyException();
	}

	@Test
	void draftUniquePerIssueAndKindWhenPostNull() {
		issue("ISS-1", "FIXED", null);
		draft("D-1", "TICKET", "ISS-1", null);
		assertThatThrownBy(() -> draft("D-2", "TICKET", "ISS-1", null))
				.isInstanceOf(DataIntegrityViolationException.class);
		draft("D-3", "QUESTION", "ISS-1", null);
	}

	@Test
	void draftAnswerUniquePerIssueAndPost() {
		issue("ISS-1", "FIXED", null);
		reviewPost("R-1");
		draft("D-1", "ANSWER", "ISS-1", "R-1");
		assertThatThrownBy(() -> draft("D-2", "ANSWER", "ISS-1", "R-1"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	// ---------- approval_record ----------

	@Test
	void approvalRecordNeedsExactlyOneTarget() {
		issue("ISS-1", "FIXED", null);
		draft("D-1", "TICKET", "ISS-1", null);
		prepFixtures();
		assertThatThrownBy(() -> approval(null, null, "DRAFT", "cv", "{}", false))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> approval("D-1", "PCI-1", "DRAFT", "cv", "{}", false))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatCode(() -> approval("D-1", null, "DRAFT", "cv", "{}", false)).doesNotThrowAnyException();
		assertThatCode(() -> approval(null, "PCI-1", "PREP_ITEM", null, null, false)).doesNotThrowAnyException();
	}

	@Test
	void draftApprovalRequiresCountsVersionAndSnapshot() {
		issue("ISS-1", "FIXED", null);
		draft("D-1", "TICKET", "ISS-1", null);
		assertThatThrownBy(() -> approval("D-1", null, "DRAFT", null, "{}", false))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> approval("D-1", null, "DRAFT", "cv", null, false))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void onlyOneActiveApprovalPerVisitorAndDraft() {
		issue("ISS-1", "FIXED", null);
		draft("D-1", "TICKET", "ISS-1", null);
		approval("D-1", null, "DRAFT", "cv", "{}", false);
		assertThatThrownBy(() -> approval("D-1", null, "DRAFT", "cv", "{}", false))
				.isInstanceOf(DataIntegrityViolationException.class);
		jdbc.update("UPDATE approval_record SET superseded = true WHERE draft_id = 'D-1'");
		assertThatCode(() -> approval("D-1", null, "DRAFT", "cv", "{}", false)).doesNotThrowAnyException();
	}

	@Test
	void onlyOneActiveApprovalPerVisitorAndPrepItem() {
		prepFixtures();
		approval(null, "PCI-1", "PREP_ITEM", null, null, false);
		assertThatThrownBy(() -> approval(null, "PCI-1", "PREP_ITEM", null, null, false))
				.isInstanceOf(DataIntegrityViolationException.class);
		jdbc.update("UPDATE approval_record SET superseded = true WHERE prep_card_item_id = 'PCI-1'");
		assertThatCode(() -> approval(null, "PCI-1", "PREP_ITEM", null, null, false)).doesNotThrowAnyException();
	}

	// ---------- run ----------

	@Test
	void runKindMatchesTarget() {
		reviewPost("R-1");
		prepFixtures();
		assertThatThrownBy(() -> run("RUN-1", "POST", null, "PC-1")).isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> run("RUN-2", "POST", "R-1", "PC-1"))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> run("RUN-3", "PREP_CARD", "R-1", null))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> run("RUN-4", "PREP_CARD", null, null))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatCode(() -> {
			run("RUN-5", "POST", "R-1", null);
			run("RUN-6", "PREP_CARD", null, "PC-1");
		}).doesNotThrowAnyException();
	}

	@Test
	void runPostIdUnique() {
		reviewPost("R-1");
		run("RUN-1", "POST", "R-1", null);
		assertThatThrownBy(() -> run("RUN-2", "POST", "R-1", null))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	// ---------- post_judgment ----------

	@Test
	void judgmentRejectsValueOutsideList() {
		reviewPost("R-1");
		assertThatThrownBy(() -> judgment("R-1", "WEIRD", null, null))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> judgment("R-1", null, "WEIRD", null))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> judgment("R-1", null, null, "WEIRD"))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatCode(() -> judgment("R-1", "BUG", "HAS", "HIGH")).doesNotThrowAnyException();
	}

	@Test
	void judgmentAllowsNullStepOneValues() {
		reviewPost("R-1");
		assertThatCode(() -> judgment("R-1", null, null, null)).doesNotThrowAnyException();
	}

	// ---------- visitor_replay ----------

	@Test
	void visitorReplayAppliedOncePerVisitorAndPost() {
		inquiryPost("Q-1");
		jdbc.update("INSERT INTO visitor_replay (visitor_id, post_id, applied_at) VALUES ('v1', 'Q-1', now())");
		assertThatThrownBy(() -> jdbc
				.update("INSERT INTO visitor_replay (visitor_id, post_id, applied_at) VALUES ('v1', 'Q-1', now())"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	// ---------- 표 구성 ----------

	@Test
	void nfr03_noAccountTables() {
		Set<String> actual = new HashSet<>(jdbc.queryForList(
				"SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'", String.class));
		Set<String> expected = new HashSet<>(ALL_TABLES);
		expected.add("flyway_schema_history");
		assertThat(actual).isEqualTo(expected);
	}

	@Test
	void erdTablesAndColumnsExist() {
		Map<String, Set<String>> expected = new HashMap<>();
		expected.put("app", Set.of("package_id", "name_ko", "name_ja", "processed"));
		expected.put("app_market", Set.of("package_id", "market", "collected_count", "cap_reached",
				"first_review_on", "range_start", "range_end"));
		expected.put("app_update", Set.of("id", "package_id", "kind", "label", "base_date", "base_date_estimated",
				"first_seen_on", "planned", "synthetic"));
		expected.put("change_item", Set.of("id", "update_id", "release_note_id", "kind", "title", "description",
				"synthetic"));
		expected.put("release_note", Set.of("id", "update_id", "revision", "content_hash", "superseded", "synthetic"));
		expected.put("post", Set.of("id", "channel", "package_id", "market", "lang", "posted_on", "rating",
				"app_version", "body", "source_ref", "seed_role", "seed_order", "answerable", "synthetic",
				"excerpt_ko"));
		expected.put("post_judgment", Set.of("post_id", "type_label", "bug_symptom", "symptom_ko", "urgency",
				"urgency_reason", "stage", "result", "hold_reason", "issue_id", "reason", "issue_summary_after"));
		expected.put("post_summary", Set.of("post_id", "ko", "ja", "en", "created_at"));
		expected.put("issue", Set.of("id", "package_id", "title", "summary", "origin", "visitor_id", "created_at"));
		expected.put("issue_membership", Set.of("post_id", "issue_id"));
		expected.put("issue_impact", Set.of("issue_id", "related_change_item_id", "reason", "evidence_insufficient",
				"clause_ids"));
		expected.put("manual_clause", Set.of("id", "number", "kind", "title", "body", "info_key", "target_channels",
				"synthetic"));
		expected.put("post_info_check", Set.of("post_id", "info_key", "clause_id", "status"));
		expected.put("issue_action", Set.of("id", "issue_id", "kind", "text", "clause_id", "seq", "owner", "due",
				"done"));
		expected.put("draft", Set.of("id", "kind", "issue_id", "post_id", "lang", "narrative"));
		expected.put("prep_card", Set.of("id", "release_note_id", "basis_at"));
		expected.put("prep_card_item", Set.of("id", "card_id", "change_item_id", "seq", "basis_type",
				"basis_issue_id", "basis_clause_ids", "basis_reason", "basis_counts", "narrative"));
		expected.put("run", Set.of("id", "kind", "post_id", "prep_card_id", "model", "executed_at", "input_tokens",
				"output_tokens"));
		expected.put("run_step", Set.of("run_id", "seq", "step", "status", "summary", "gap_ms"));
		expected.put("visitor", Set.of("id", "first_seen_at", "last_seen_at", "reset_count"));
		expected.put("visitor_replay", Set.of("visitor_id", "post_id", "applied_at", "live_result"));
		expected.put("live_play_daily_usage", Set.of("usage_day", "scope_id", "attempts"));
		expected.put("visitor_post_move", Set.of("id", "visitor_id", "post_id", "from_issue_id", "to_issue_id",
				"to_state", "moved_at"));
		expected.put("visitor_release_note", Set.of("visitor_id", "update_id", "release_note_id", "registered_at"));
		expected.put("approval_record", Set.of("id", "visitor_id", "target_type", "draft_id", "prep_card_item_id",
				"action", "edited", "body_snapshot", "basis_snapshot", "counts_snapshot", "counts_version",
				"reject_reason_code", "reject_reason_text", "decided_at", "superseded"));
		expected.put("visitor_resolution", Set.of("visitor_id", "issue_id", "memo", "resolved_at", "cancelled_at"));

		assertThat(expected.keySet()).containsExactlyInAnyOrderElementsOf(ALL_TABLES);
		expected.forEach((table, columns) -> {
			Set<String> actual = new HashSet<>(jdbc.queryForList(
					"SELECT column_name FROM information_schema.columns WHERE table_schema = 'public' AND table_name = ?",
					String.class, table));
			assertThat(actual).as("columns of " + table).isEqualTo(columns);
		});
	}
}
