package com.opsassistant.seed.load;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.app.AppMarketRepository;
import com.opsassistant.app.AppRepository;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.manual.ManualParser;
import com.opsassistant.seed.cli.SeedRunner;
import com.opsassistant.post.PostRepository;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.update.AppUpdateRepository;
import com.opsassistant.update.ChangeItemRepository;
import com.opsassistant.update.ReleaseNoteRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(EmbeddedPostgresConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class SeedLoaderTests {

	static final String ALL_TABLES = "app, app_market, app_update, change_item, release_note, post, post_judgment, "
			+ "post_summary, issue, issue_membership, issue_impact, manual_clause, post_info_check, issue_action, draft, prep_card, "
			+ "prep_card_item, run, run_step, visitor, visitor_replay, visitor_post_move, visitor_release_note, "
			+ "approval_record, visitor_resolution";

	@Autowired OpsProperties ops;
	@Autowired JdbcTemplate jdbc;
	@Autowired AppRepository apps;
	@Autowired AppMarketRepository markets;
	@Autowired AppUpdateRepository updates;
	@Autowired ChangeItemRepository changeItems;
	@Autowired ReleaseNoteRepository releaseNotes;
	@Autowired PostRepository posts;
	@Autowired ManualClauseRepository clauses;
	@Autowired TransactionTemplate tx;
	@Autowired FixedSnapshotProvider snapshots;

	@TempDir Path dir;
	SeedFixture fx;

	@BeforeEach
	void setUp() {
		jdbc.execute("TRUNCATE " + ALL_TABLES + " RESTART IDENTITY CASCADE");
		snapshots.invalidateAll();
		fx = new SeedFixture(dir);
	}

	SeedLoader loader(int cap) {
		fx.write();
		OpsProperties o = ops;
		OpsProperties p = new OpsProperties(o.adapters(), o.model(), o.demoDate(), o.windowDays(), o.minDenominator(),
				o.increaseMinCount(), o.increaseMinRatePoint(), cap, o.demoPeriodFrom(), o.demoPeriodTo(),
				o.processedFrom(), o.processedTo(), o.similarPostTopK(), o.manualTopK(), o.candidateIssueMax(),
				o.prepCandidateMax(), o.claudeTimeoutSec(), o.ragTimeoutSec(), o.retryCount(), o.maxOutputTokens(),
				o.budgetLimitUsd(), o.priceInputPerMtokUsd(), o.priceOutputPerMtokUsd(),
				o.seedProcessLimit(), o.replayGapMaxMs(), o.reviewExcerptChars(), o.postPageSize(),
				o.pendingPreviewChars(), o.visitorRetentionDays(), o.banner(), o.corsAllowedOrigins(), o.ragBaseUrl(),
				fx.seedDir.toString(), fx.privateDir.toString(), fx.planFile.toString(), o.measurePostIds(),
				o.llmProvider(), o.claudeCliCommand(), o.retryBackoffMs(), o.ragTextMaxChars(),
				o.replayStreamTimeoutMs());
		return new SeedLoader(p, apps, markets, posts, updates, changeItems, releaseNotes, clauses, tx, snapshots);
	}

	LoadReport load() {
		return loader(500).load();
	}

	LocalDate baseDate(String id) {
		return jdbc.queryForObject("select base_date from app_update where id = ?", LocalDate.class, id);
	}

	int count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Integer.class, args);
	}

	// ---------- FR-02 추정 출시일 ----------

	@Test
	void fr02_310FirstSeenIs20261117() {
		load();
		assertThat(baseDate("UPD-livly-3.1.0")).isEqualTo(LocalDate.of(2026, 11, 17));
		assertThat(jdbc.queryForMap("select base_date_estimated, planned, synthetic, kind, label, first_seen_on from app_update where id = 'UPD-livly-3.1.0'"))
				.containsEntry("base_date_estimated", true).containsEntry("planned", false)
				.containsEntry("synthetic", false).containsEntry("kind", "VERSION").containsEntry("label", "3.1.0");
	}

	@Test
	void fr02_lowerVersionAppearingLaterIsExcluded() {
		fx.review(SeedFixture.POCKET, "ja", "p-1", "2026-02-01", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-2", "2026-03-01", "2.0")
				.review(SeedFixture.POCKET, "ja", "p-3", "2026-04-01", "1.5");
		LoadReport report = load();
		assertThat(count("select count(*) from app_update where id in ('UPD-pocket-1.0', 'UPD-pocket-2.0')")).isEqualTo(2);
		assertThat(count("select count(*) from app_update where id = 'UPD-pocket-1.5'")).isZero();
		assertThat(report.lowerVersionsExcluded()).isEqualTo(1);
	}

	@Test
	void fr02_firstSeenOnOrBeforeRangeStartIsDateUnknown() {
		fx.review(SeedFixture.POCKET, "ja", "p-1", "2026-05-01", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-2", "2026-05-02", "1.1")
				.review(SeedFixture.POCKET, "ja", "p-3", "2026-05-10", "2.0");
		loader(3).load(); // 3건 = 상한 → 범위 시작은 5월 2일
		assertThat(baseDate("UPD-pocket-1.0")).isNull(); // 시작일보다 앞
		assertThat(baseDate("UPD-pocket-1.1")).isNull(); // 시작일과 같음
		assertThat(baseDate("UPD-pocket-2.0")).isEqualTo(LocalDate.of(2026, 5, 10));
		assertThat(jdbc.queryForObject("select first_seen_on from app_update where id = 'UPD-pocket-1.0'", LocalDate.class))
				.isEqualTo(LocalDate.of(2026, 5, 1));
	}

	@Test
	void fr02_firstSeenUsesEarliestAcrossMarkets() {
		// JP는 3건이라 상한(3)에 닿아 시작일 6월 2일, KR은 2건이라 데모 시작일.
		fx.review(SeedFixture.SWEET_JP, "ja", "s-1", "2026-06-01", "9.0")
				.review(SeedFixture.SWEET_JP, "ja", "s-2", "2026-06-03", "9.1")
				.review(SeedFixture.SWEET_JP, "ja", "s-3", "2026-06-07", "9.2")
				.review(SeedFixture.SWEET_KR, "ko", "s-4", "2026-06-01", "9.0")
				.review(SeedFixture.SWEET_KR, "ko", "s-5", "2026-06-05", "9.1");
		loader(3).load();
		assertThat(baseDate("UPD-sweet-9.0")).isEqualTo(LocalDate.of(2026, 6, 1)); // JP는 범위 밖이지만 KR이 범위 안
		assertThat(baseDate("UPD-sweet-9.1")).isEqualTo(LocalDate.of(2026, 6, 3)); // 마켓 통틀어 가장 이른 날
		assertThat(baseDate("UPD-sweet-9.2")).isEqualTo(LocalDate.of(2026, 6, 7));
	}

	// ---------- 수집 범위 ----------

	@Test
	void rangeStart_capReachedUsesDayAfterEarliest() {
		fx.review(SeedFixture.POCKET, "ja", "p-1", "2026-02-01", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-2", "2026-02-05", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-3", "2026-02-09", "1.0");
		loader(3).load();
		Map<String, Object> m = jdbc.queryForMap("select * from app_market where package_id = 'test.pocket'");
		assertThat(m.get("cap_reached")).isEqualTo(true);
		assertThat(m.get("collected_count")).isEqualTo(3);
		assertThat(m.get("first_review_on").toString()).isEqualTo("2026-02-01");
		assertThat(m.get("range_start").toString()).isEqualTo("2026-02-02");
		assertThat(m.get("range_end").toString()).isEqualTo(ops.demoPeriodTo().toString());
	}

	@Test
	void rangeStart_capNotReachedUsesDemoStart() {
		load();
		Map<String, Object> jp = jdbc.queryForMap("select * from app_market where package_id = 'test.livly' and market = 'JP'");
		assertThat(jp.get("cap_reached")).isEqualTo(false);
		assertThat(jp.get("collected_count")).isEqualTo(2);
		assertThat(jp.get("first_review_on").toString()).isEqualTo("2026-01-10");
		assertThat(jp.get("range_start").toString()).isEqualTo(ops.demoPeriodFrom().toString());
	}

	@Test
	void rangeStart_neverBeforeDemoStart() {
		fx.review(SeedFixture.POCKET, "ja", "p-1", "2025-06-01", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-2", "2025-06-02", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-3", "2025-06-03", "1.0");
		loader(3).load();
		assertThat(jdbc.queryForObject("select range_start from app_market where package_id = 'test.pocket'", LocalDate.class))
				.isEqualTo(ops.demoPeriodFrom());
	}

	@Test
	void rowsOutsideDemoPeriodAreDropped() {
		fx.review(SeedFixture.POCKET, "ja", "p-1", "2025-12-03", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-2", "2025-12-04", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-3", "2026-12-03", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-4", "2026-12-04", "1.0");
		LoadReport report = load();
		assertThat(report.droppedOutsideDemoPeriod()).isEqualTo(2);
		assertThat(count("select count(*) from post where package_id = 'test.pocket'")).isEqualTo(2);
		assertThat(count("select count(*) from post where source_ref in ('p-1', 'p-4')")).isZero();
	}

	@Test
	void collectedCountUsesRawCsvBeforeDemoPeriodFilter() {
		fx.review(SeedFixture.POCKET, "ja", "p-1", "2025-01-01", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-2", "2025-01-02", "1.0")
				.review(SeedFixture.POCKET, "ja", "p-3", "2026-02-01", "1.0");
		LoadReport report = loader(3).load();
		assertThat(jdbc.queryForObject("select collected_count from app_market where package_id = 'test.pocket'", Integer.class))
				.isEqualTo(3);
		assertThat(count("select count(*) from post where package_id = 'test.pocket'")).isEqualTo(1);
		assertThat(report.combinations()).anySatisfy(c -> {
			assertThat(c.packageId()).isEqualTo("test.pocket");
			assertThat(c.collected()).isEqualTo(3);
			assertThat(c.capReached()).isTrue();
		});
	}

	@Test
	void unknownAppLangCombinationIsSkipped() {
		fx.review(SeedFixture.POCKET, "ko", "u-1", "2026-02-01", "1.0")
				.review("UNKNOWN-APP", "ja", "u-2", "2026-02-01", "1.0");
		LoadReport report = load();
		assertThat(report.skippedUnmappedRows()).isEqualTo(2);
		assertThat(count("select count(*) from post where source_ref in ('u-1', 'u-2')")).isZero();
		assertThat(count("select count(*) from app_market where package_id = 'test.pocket'")).isZero();
	}

	// ---------- 글 적재 ----------

	@Test
	void reviewIdsAreRenumberedAndSourceRefHidden() {
		// 기본 리뷰 g-001(1월 10일), g-002(11월 17일), g-003(11월 18일)에 날짜가 겹치는 포켓 리뷰를 섞는다.
		fx.review(SeedFixture.POCKET, "ja", "zzz", "2026-03-02", "1.0")
				.review(SeedFixture.POCKET, "ja", "bbb", "2026-03-01", "1.0")
				.review(SeedFixture.POCKET, "ja", "aaa", "2026-03-01", "1.0");
		load();
		List<Map<String, Object>> rows = jdbc.queryForList("select id, source_ref, channel, market, answerable, synthetic, rating from post order by id");
		assertThat(rows).extracting(r -> r.get("id")).containsExactly("R-00001", "R-00002", "R-00003", "R-00004", "R-00005", "R-00006");
		assertThat(rows).extracting(r -> r.get("source_ref")).containsExactly("g-001", "aaa", "bbb", "zzz", "g-002", "g-003");
		assertThat(rows).allSatisfy(r -> {
			assertThat(r.get("channel")).isEqualTo("REVIEW");
			assertThat(r.get("answerable")).isEqualTo(true);
			assertThat(r.get("synthetic")).isEqualTo(false);
			assertThat(r.get("rating")).isEqualTo(3);
		});
		assertThat(rows.get(1).get("market")).isEqualTo("JP");
		assertThat(rows.get(5).get("market")).isEqualTo("KR");
		assertThat(count("select count(*) from post where id in ('aaa', 'bbb', 'zzz', 'g-001')")).isZero();
	}

	@Test
	void reviewBodyWithNewlinesAndQuotesIsLoadedIntact() {
		String body = "첫 줄, 쉼표\n둘째 줄 \"따옴표\" 와 ''작은''\r\n셋째 줄";
		fx.review(SeedFixture.POCKET, "ja", "q-1", "2026-03-01", "1.0", body);
		load();
		assertThat(jdbc.queryForObject("select body from post where source_ref = 'q-1'", String.class)).isEqualTo(body);
	}

	@Test
	void emptyVersionIsStoredAsNull() {
		fx.review(SeedFixture.POCKET, "ja", "v-1", "2026-03-01", "");
		load();
		assertThat(jdbc.queryForObject("select app_version from post where source_ref = 'v-1'", String.class)).isNull();
	}

	@Test
	void seedRoleAndOrderComeFromPlan() {
		fx.review(SeedFixture.POCKET, "ja", "n-1", "2026-03-01", "1.0");
		fx.inquiry("Q-001", "INITIAL", true).inquiry("Q-002", "PENDING", true);
		fx.plan("Q-001", "INQUIRY", "INITIAL", "3").plan("Q-002", "INQUIRY", "PENDING", "");
		load();
		assertThat(jdbc.queryForMap("select seed_role, seed_order from post where source_ref = 'g-002'"))
				.containsEntry("seed_role", "INITIAL").containsEntry("seed_order", 1);
		assertThat(jdbc.queryForMap("select seed_role, seed_order from post where source_ref = 'n-1'"))
				.containsEntry("seed_role", "NONE").containsEntry("seed_order", null);
		assertThat(jdbc.queryForMap("select seed_role, seed_order, channel, market, rating, app_version, source_ref, synthetic from post where id = 'Q-001'"))
				.containsEntry("seed_role", "INITIAL").containsEntry("seed_order", 3).containsEntry("channel", "INQUIRY")
				.containsEntry("market", null).containsEntry("rating", null).containsEntry("app_version", null)
				.containsEntry("source_ref", null).containsEntry("synthetic", true);
		assertThat(jdbc.queryForMap("select seed_role, seed_order from post where id = 'Q-002'"))
				.containsEntry("seed_role", "PENDING").containsEntry("seed_order", null);
	}

	// ---------- 가상 데이터 표시 ----------

	@Test
	void fr03_changeItemsAllSynthetic() {
		LoadReport report = load();
		assertThat(report.changeItems()).isEqualTo(4);
		assertThat(count("select count(*) from change_item")).isEqualTo(4);
		assertThat(count("select count(*) from change_item where synthetic = false")).isZero();
		assertThat(count("select count(*) from change_item where update_id = 'UPD-livly-3.1.0' and release_note_id is null")).isEqualTo(2);
	}

	@Test
	void nfr02_inquiriesChangeItemsPlannedUpdateAreSynthetic() {
		fx.inquiry("Q-001", "INITIAL", true).plan("Q-001", "INQUIRY", "INITIAL", "3");
		load();
		assertThat(count("select count(*) from post where channel = 'INQUIRY' and synthetic = false")).isZero();
		assertThat(count("select count(*) from post where channel = 'REVIEW' and synthetic = true")).isZero();
		assertThat(count("select count(*) from release_note where synthetic = false")).isZero();
		assertThat(count("select count(*) from manual_clause where synthetic = false")).isZero();
		assertThat(count("select count(*) from app_update where planned = true and synthetic = false")).isZero();
	}

	@Test
	void plannedUpdateGetsReleaseNoteAndItems() throws Exception {
		load();
		assertThat(jdbc.queryForMap("select package_id, kind, label, base_date, base_date_estimated, first_seen_on, planned, synthetic from app_update where id = 'UPD-livly-3.3.0'"))
				.containsEntry("package_id", "test.livly").containsEntry("kind", "VERSION")
				.containsEntry("label", "3.3.0 (예정)").containsEntry("base_date_estimated", false)
				.containsEntry("first_seen_on", null).containsEntry("planned", true).containsEntry("synthetic", true);
		assertThat(baseDate("UPD-livly-3.3.0")).isEqualTo(LocalDate.of(2026, 12, 10));
		Map<String, Object> note = jdbc.queryForMap("select * from release_note where id = 'RN-livly-3.3.0-1'");
		assertThat(note).containsEntry("update_id", "UPD-livly-3.3.0").containsEntry("revision", 1)
				.containsEntry("superseded", false).containsEntry("synthetic", true);
		String expected = "EVENT\n새 이벤트\n이벤트 설명\nFEATURE\n상점 변경\n상점 설명\n";
		assertThat(note.get("content_hash"))
				.isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(expected.getBytes(StandardCharsets.UTF_8))));
		assertThat(count("select count(*) from change_item where release_note_id = 'RN-livly-3.3.0-1'")).isEqualTo(2);
		assertThat(count("select count(*) from change_item where update_id = 'UPD-livly-3.3.0'")).isEqualTo(2);
	}

	@Test
	void manualClausesAreLoadedFromAllFiles() {
		LoadReport report = load();
		assertThat(report.clauses()).isEqualTo(2);
		assertThat(jdbc.queryForMap("select number, kind, title, info_key, synthetic from manual_clause where id = 'test-manual#M-01'"))
				.containsEntry("number", "M-01").containsEntry("kind", "REQUIRED_INFO")
				.containsEntry("title", "기기 정보").containsEntry("info_key", "DEVICE").containsEntry("synthetic", true);
	}

	// ---------- 멈춤 조건 ----------

	@Test
	void loadStopsOnPendingReview() {
		fx.plan("g-001", "REVIEW", "PENDING", "");
		assertStops(null, "PENDING");
	}

	@Test
	void loadStopsOnDuplicateId() {
		fx.review(SeedFixture.POCKET, "ja", "g-001", "2026-03-01", "1.0"); // 같은 원본 ID
		assertStops(null, "겹");
	}

	@Test
	void loadStopsOnDuplicateInquiryId() {
		fx.inquiry("Q-001", "INITIAL", true).inquiry("Q-001", "INITIAL", true).plan("Q-001", "INQUIRY", "INITIAL", "3");
		assertStops(null, "겹");
	}

	@Test
	void loadStopsOnDuplicatePlanOrder() {
		fx.plan("g-001", "REVIEW", "INITIAL", "1");
		assertStops(null, "order");
	}

	@Test
	void loadStopsWhenInquiryNotSyntheticOrRoleMismatchOrMissingFromPlan() {
		fx.inquiry("Q-001", "INITIAL", false).plan("Q-001", "INQUIRY", "INITIAL", "3");
		assertStops(null, "synthetic");
		setUp();
		fx.inquiry("Q-001", "INITIAL", true).plan("Q-001", "INQUIRY", "PENDING", "");
		assertStops(null, "seed_role");
		setUp();
		fx.inquiry("Q-001", "INITIAL", true);
		assertStops(null, "Q-001");
	}

	@Test
	void loadStopsWhenProcessedRangeReviewMissingFromPlan() {
		fx.review(SeedFixture.LIVLY_JP, "ja", "g-100", "2026-11-03", "3.1.0"); // 처리 범위 첫날, 확정표에 없음
		assertStops(null, "확정표");
		setUp();
		// 처리 범위 밖 날짜이거나 처리하지 않는 앱이면 확정표에 없어도 된다.
		fx.review(SeedFixture.LIVLY_JP, "ja", "g-101", "2026-11-02", "3.1.0")
				.review(SeedFixture.LIVLY_JP, "ja", "g-102", "2026-12-01", "3.1.0")
				.review(SeedFixture.POCKET, "ja", "p-1", "2026-11-10", "1.0");
		load();
		assertThat(count("select count(*) from post where source_ref in ('g-101', 'g-102', 'p-1')")).isEqualTo(3);
	}

	@Test
	void loadStopsOnMissingReference() {
		fx.plan("no-such-review", "REVIEW", "INITIAL", "9");
		assertStops(null, "확정표");
		setUp();
		fx.updatesJson = fx.updatesJson.replace("\"label\": \"3.1.0\"", "\"label\": \"9.9.9\"");
		assertStops(null, "9.9.9");
		setUp();
		fx.updatesJson = fx.updatesJson.replace("\"id\": \"UPD-livly-3.1.0\"", "\"id\": \"UPD-livly-OTHER\"");
		assertStops(null, "UPD-livly-OTHER");
	}

	@Test
	void loadStopsWhenReleaseNoteNotSynthetic() {
		fx.updatesJson = SeedFixture.defaultUpdates(true, false);
		assertStops(null, "release_note");
		setUp();
		fx.updatesJson = SeedFixture.defaultUpdates(false, true);
		assertStops(null, "CHG-1");
	}

	@Test
	void loadStopsWhenAlreadyLoaded() {
		SeedLoader loader = loader(500);
		loader.load();
		assertThatThrownBy(loader::load).isInstanceOf(SeedLoadException.class).hasMessageContaining("이미 적재");
		assertThat(count("select count(*) from app")).isEqualTo(3);
	}

	@Test
	void failedLoadLeavesNoRows() {
		fx.updatesJson = SeedFixture.defaultUpdates(true, false); // 마지막 단계(릴리스 노트)에서 멈춘다
		assertStops(null, "release_note");
		for (String table : ALL_TABLES.split(", ")) {
			assertThat(count("select count(*) from " + table)).as(table).isZero();
		}
		assertThat(Files.exists(fx.privateDir.resolve("post-ids.csv"))).isFalse();
	}

	void assertStops(Integer cap, String messagePart) {
		SeedLoader loader = loader(cap == null ? 500 : cap);
		assertThatThrownBy(loader::load).isInstanceOf(SeedLoadException.class).hasMessageContaining(messagePart);
		assertThat(count("select count(*) from app")).isZero();
		assertThat(count("select count(*) from post")).isZero();
	}

	// ---------- 내보내기와 로그 ----------

	@Test
	void postIdsExportExcludesPendingPosts() throws Exception {
		fx.inquiry("Q-001", "INITIAL", true).inquiry("Q-002", "PENDING", true);
		fx.plan("Q-001", "INQUIRY", "INITIAL", "3").plan("Q-002", "INQUIRY", "PENDING", "");
		LoadReport report = load();
		try (CSVParser parser = CSVParser.parse(fx.privateDir.resolve("post-ids.csv"), StandardCharsets.UTF_8,
				CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).get())) {
			assertThat(parser.getHeaderNames()).containsExactly("post_id", "channel", "source_ref", "package_id", "lang");
			List<CSVRecord> records = parser.getRecords();
			assertThat(records).extracting(r -> r.get("post_id")).containsExactly("Q-001", "R-00001", "R-00002", "R-00003");
			assertThat(records.get(0).get("source_ref")).isEmpty();
			assertThat(records.get(0).get("channel")).isEqualTo("INQUIRY");
			assertThat(records.get(1).get("source_ref")).isEqualTo("g-001");
			assertThat(records.get(1).get("package_id")).isEqualTo("test.livly");
			assertThat(records.get(1).get("lang")).isEqualTo("ja");
		}
		assertThat(report.exportedPosts()).isEqualTo(4);
		assertThat(report.reviewsLoaded()).isEqualTo(3);
		assertThat(report.inquiriesLoaded()).isEqualTo(2);
	}

	@Test
	void loadNeverLogsBodiesOrSourceRefs(CapturedOutput output) {
		fx.review(SeedFixture.POCKET, "ja", "secret-ref-77", "2026-03-01", "1.0", "비밀 본문 문장입니다");
		fx.plan("secret-ref-77", "REVIEW", "PENDING", ""); // 멈춤을 일으킨다
		SeedRunner runner = new SeedRunner(loader(500), null, null, null);
		assertThat(runner.execute(args("load"))).isEqualTo(1);
		setUp();
		fx.review(SeedFixture.POCKET, "ja", "secret-ref-77", "2026-03-01", "1.0", "비밀 본문 문장입니다");
		runner = new SeedRunner(loader(500), null, null, null);
		assertThat(runner.execute(args("load"))).isZero();
		assertThat(output.getAll()).doesNotContain("비밀 본문").doesNotContain("secret-ref-77").doesNotContain("지어낸 본문")
				.doesNotContain("g-002");
		assertThat(output.getAll()).contains("test.pocket");
	}

	@Test
	void runnerRejectsUnknownOrMissingCommandWithExitCode2() {
		SeedRunner runner = new SeedRunner(loader(500), null, null, null);
		assertThat(runner.execute(args("nope"))).isEqualTo(2);
		assertThat(runner.execute(new org.springframework.boot.DefaultApplicationArguments())).isEqualTo(2);
		assertThat(count("select count(*) from app")).isZero();
	}

	// ---------- reload (작업 3-7) ----------

	@Autowired com.opsassistant.seed.process.PostProcessor processor;
	@Autowired com.opsassistant.seed.process.IssueStage issueStage;
	@Autowired org.springframework.beans.factory.ObjectProvider<com.opsassistant.seed.port.LlmPort> llm;
	@Autowired org.springframework.beans.factory.ObjectProvider<com.opsassistant.seed.port.RagSearchPort> rag;

	@Test
	void reloadClearsLoadedTablesAndLoadsAgain(CapturedOutput output) throws Exception {
		SeedLoader first = loader(500);
		first.load();
		int postsBefore = count("select count(*) from post");
		int clausesBefore = count("select count(*) from manual_clause");
		// 처리 결과와 방문자 상태가 있는 DB
		String postId = jdbc.queryForObject("select id from post where seed_role = 'INITIAL' order by id limit 1", String.class);
		jdbc.update("insert into issue (id, package_id, title, origin, created_at) values ('ISS-001', 'test.livly', '이슈', 'FIXED', now())");
		jdbc.update("insert into post_judgment (post_id, result, issue_id) values (?, 'NEW_ISSUE', 'ISS-001')", postId);
		jdbc.update("insert into issue_membership (post_id, issue_id) values (?, 'ISS-001')", postId);
		jdbc.update("insert into post_summary (post_id, ko, ja, en, created_at) values (?, '요약', '要約', 'Summary', now())", postId);
		jdbc.update("insert into visitor (id, first_seen_at, last_seen_at) values ('cccccccc-cccc-cccc-cccc-cccccccccccc', now(), now())");
		// 시드 파일을 고쳤다: 문의 한 건과 조항 한 건이 늘었다.
		fx.inquiry("Q-001", "INITIAL", true).plan("Q-001", "INQUIRY", "INITIAL", "3");
		fx.manual = SeedFixture.defaultManual() + "\n## M-03 [HANDOFF] 개발팀 전달\n대상: REVIEW, INQUIRY\n전달한다.\n";
		Files.delete(fx.privateDir.resolve("post-ids.csv"));
		com.opsassistant.seed.cli.SeedCommands commands = new com.opsassistant.seed.cli.SeedCommands(ops, jdbc, loader(500),
				processor, issueStage, null, null, null, apps, rag.getObject(), llm, snapshots);

		LoadReport report = commands.reload();

		assertThat(count("select count(*) from post")).isEqualTo(postsBefore + 1);
		assertThat(count("select count(*) from manual_clause")).isEqualTo(clausesBefore + 1);
		assertThat(count("select count(*) from post where id = 'Q-001'")).isEqualTo(1);
		for (String table : List.of("post_judgment", "post_summary", "issue", "issue_membership", "visitor", "run", "draft")) {
			assertThat(count("select count(*) from " + table)).as(table).isZero();
		}
		assertThat(Files.exists(fx.privateDir.resolve("post-ids.csv"))).isTrue();
		assertThat(report.exportedPosts()).isEqualTo(postsBefore + 1);
		assertThat(output.getAll()).contains("RAG 재색인").contains("check").contains("process");
	}

	// ---------- load-pending (재생 대기 글 추가 적재, 기능명세서 3.5·6.1) ----------

	/** 초기 글 Q-001, 재생 대기 글 Q-002를 적재하고 처리 결과·요약·방문자 상태가 있는 DB를 만든다. */
	void loadedAndProcessed() {
		fx.inquiry("Q-001", "INITIAL", true).inquiry("Q-002", "PENDING", true);
		fx.plan("Q-001", "INQUIRY", "INITIAL", "3").plan("Q-002", "INQUIRY", "PENDING", "");
		load();
		jdbc.update("insert into issue (id, package_id, title, origin, created_at) values ('ISS-001', 'test.livly', '이슈', 'FIXED', now())");
		jdbc.update("insert into post_judgment (post_id, result, issue_id) values ('Q-001', 'NEW_ISSUE', 'ISS-001')");
		jdbc.update("insert into issue_membership (post_id, issue_id) values ('Q-001', 'ISS-001')");
		jdbc.update("insert into post_judgment (post_id, result, issue_id) values ('Q-002', 'ATTACHED', 'ISS-001')");
		jdbc.update("insert into post_summary (post_id, ko, ja, en, created_at) values ('Q-001', '요약', '要約', 'Summary', now())");
		jdbc.update("insert into visitor (id, first_seen_at, last_seen_at) values ('cccccccc-cccc-cccc-cccc-cccccccccccc', now(), now())");
	}

	/** 표마다 행 수와 post 표 전체 내용(정렬). 기존 행이 바뀌지 않았는지 비교한다. */
	Map<String, Object> dbState() {
		Map<String, Object> state = new java.util.LinkedHashMap<>();
		for (String table : ALL_TABLES.split(", ")) {
			state.put(table, count("select count(*) from " + table));
		}
		state.put("posts", jdbc.queryForList("select * from post order by id"));
		return state;
	}

	SeedFixture addPending(String id) {
		return fx.inquiry(id, "PENDING", true).plan(id, "INQUIRY", "PENDING", "");
	}

	@Test
	void loadPendingFailsBeforeLoad() {
		addPending("Q-003");
		SeedLoader loader = loader(500);
		assertThatThrownBy(loader::loadPending).isInstanceOf(SeedLoadException.class)
				.hasMessageContaining("적재 전").hasMessageContaining("load");
		assertThat(count("select count(*) from post")).isZero();
		assertThat(count("select count(*) from app")).isZero();
	}

	@Test
	void loadPendingAddsOnlyNewPendingPostsAndKeepsEverythingElse() throws Exception {
		loadedAndProcessed();
		Map<String, Object> before = dbState();
		byte[] postIdsBefore = Files.readAllBytes(fx.privateDir.resolve("post-ids.csv"));
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> postsBefore = (List<Map<String, Object>>) before.get("posts");
		addPending("Q-004");
		addPending("Q-003");

		List<String> added = loader(500).loadPending();

		assertThat(added).containsExactly("Q-003", "Q-004");
		assertThat(count("select count(*) from post")).isEqualTo(postsBefore.size() + 2);
		assertThat(jdbc.queryForMap("select channel, package_id, market, lang, posted_on, seed_role, seed_order, answerable, synthetic, source_ref from post where id = 'Q-003'"))
				.containsEntry("channel", "INQUIRY").containsEntry("package_id", "test.livly").containsEntry("market", null)
				.containsEntry("lang", "ko").containsEntry("seed_role", "PENDING").containsEntry("seed_order", null)
				.containsEntry("answerable", true).containsEntry("synthetic", true).containsEntry("source_ref", null);
		// 기존 글 행은 한 글자도 바뀌지 않고, 다른 표의 행 수도 그대로다(지우는 일 없음).
		assertThat(jdbc.queryForList("select * from post where id not in ('Q-003', 'Q-004') order by id"))
				.isEqualTo(postsBefore);
		Map<String, Object> after = dbState();
		for (String table : ALL_TABLES.split(", ")) {
			if (!table.equals("post")) {
				assertThat(after.get(table)).as(table).isEqualTo(before.get(table));
			}
		}
		// 재생 대기 글은 RAG 색인 대상이 아니므로 post-ids.csv는 다시 쓰지 않는다.
		assertThat(Files.readAllBytes(fx.privateDir.resolve("post-ids.csv"))).isEqualTo(postIdsBefore);
	}

	@Test
	void loadPendingIsIdempotent() {
		loadedAndProcessed();
		addPending("Q-003");
		assertThat(loader(500).loadPending()).containsExactly("Q-003");
		Map<String, Object> once = dbState();

		assertThat(loader(500).loadPending()).isEmpty();
		assertThat(dbState()).isEqualTo(once);
	}

	@Test
	void loadPendingDoesNotTouchExistingPostsEvenIfFileChanged() {
		loadedAndProcessed();
		String bodyBefore = jdbc.queryForObject("select body from post where id = 'Q-002'", String.class);
		fx.inquiries.replaceAll(l -> l.replace("지어낸 문의 Q-002", "고친 본문"));

		assertThat(loader(500).loadPending()).isEmpty();
		assertThat(jdbc.queryForObject("select body from post where id = 'Q-002'", String.class)).isEqualTo(bodyBefore);
	}

	@Test
	void loadPendingRejectsNewInitialPostsAndAddsNothing() {
		loadedAndProcessed();
		Map<String, Object> before = dbState();
		addPending("Q-003");
		fx.inquiry("Q-005", "INITIAL", true).plan("Q-005", "INQUIRY", "INITIAL", "9");

		assertThatThrownBy(() -> loader(500).loadPending()).isInstanceOf(SeedLoadException.class)
				.hasMessageContaining("Q-005").hasMessageContaining("재생 대기 글");
		assertThat(dbState()).isEqualTo(before); // 같은 트랜잭션이라 Q-003도 들어가지 않는다
	}

	@Test
	void loadPendingRejectsNewReviewInPlan() {
		loadedAndProcessed();
		Map<String, Object> before = dbState();
		addPending("Q-003");
		fx.plan("g-new", "REVIEW", "INITIAL", "9");

		assertThatThrownBy(() -> loader(500).loadPending()).isInstanceOf(SeedLoadException.class)
				.hasMessageContaining("확정표").hasMessageContaining("reload").hasMessageNotContaining("g-new");
		assertThat(dbState()).isEqualTo(before);
	}

	/** load와 같이 확정표의 리뷰가 PENDING이면 멈춘다. 이미 적재된 리뷰여도 그냥 넘기지 않는다. */
	@Test
	void loadPendingRejectsLoadedReviewMarkedPending() {
		loadedAndProcessed();
		assertThat(count("select count(*) from post where source_ref = 'g-001'")).isEqualTo(1);
		Map<String, Object> before = dbState();
		addPending("Q-003");
		fx.plan("g-001", "REVIEW", "PENDING", "");

		assertThatThrownBy(() -> loader(500).loadPending()).isInstanceOf(SeedLoadException.class)
				.hasMessageContaining("리뷰는 PENDING");
		assertThat(dbState()).isEqualTo(before);
	}

	/** 확정표 밖(NONE)으로 적재된 리뷰를 확정표에 초기 글로 더하면 고정 데이터가 바뀌므로 reload로 안내하고 멈춘다. */
	@Test
	void loadPendingRejectsLoadedReviewNewlyMarkedInitial() {
		loadedAndProcessed();
		assertThat(jdbc.queryForObject("select seed_role from post where source_ref = 'g-001'", String.class))
				.isEqualTo("NONE");
		Map<String, Object> before = dbState();
		addPending("Q-003");
		fx.plan("g-001", "REVIEW", "INITIAL", "9");

		assertThatThrownBy(() -> loader(500).loadPending()).isInstanceOf(SeedLoadException.class)
				.hasMessageContaining("확정표").hasMessageContaining("reload").hasMessageNotContaining("g-001");
		assertThat(dbState()).isEqualTo(before);
	}

	@Test
	void loadPendingAppliesSameChecksAsLoad() {
		loadedAndProcessed();
		Map<String, Object> before = dbState();
		String line = "{\"id\":\"Q-003\",\"package_id\":\"%s\",\"lang\":\"%s\",\"posted_on\":\"2026-12-01\",\"body\":\"지어낸 문의\",\"answerable\":true,\"seed_role\":\"PENDING\",\"synthetic\":%s}";
		fx.plan("Q-003", "INQUIRY", "PENDING", "");
		List<String[]> cases = List.of(
				new String[] { line.formatted("test.livly", "ko", "false"), "synthetic" },
				new String[] { line.formatted("no.such.app", "ko", "true"), "package_id" },
				new String[] { line.formatted("test.livly", "en", "true"), "lang" },
				new String[] { line.formatted("test.livly", "ko", "true").replace("2026-12-01", "2026/12/01"), "inquiries.jsonl" });
		for (String[] c : cases) {
			fx.inquiries.add(c[0]);
			assertThatThrownBy(() -> loader(500).loadPending()).as(c[1]).isInstanceOf(SeedLoadException.class)
					.hasMessageContaining(c[1]);
			assertThat(dbState()).as(c[1]).isEqualTo(before);
			fx.inquiries.remove(fx.inquiries.size() - 1);
		}
		// 확정표에 없음, 확정표와 seed_role이 다름, ID 겹침
		fx.plan.remove(fx.plan.size() - 1);
		fx.inquiry("Q-003", "PENDING", true);
		assertThatThrownBy(() -> loader(500).loadPending()).isInstanceOf(SeedLoadException.class)
				.hasMessageContaining("Q-003").hasMessageContaining("확정표");
		fx.plan("Q-003", "INQUIRY", "INITIAL", "9");
		assertThatThrownBy(() -> loader(500).loadPending()).isInstanceOf(SeedLoadException.class)
				.hasMessageContaining("seed_role");
		fx.plan.remove(fx.plan.size() - 1);
		fx.plan("Q-003", "INQUIRY", "PENDING", "");
		fx.inquiry("Q-003", "PENDING", true);
		assertThatThrownBy(() -> loader(500).loadPending()).isInstanceOf(SeedLoadException.class)
				.hasMessageContaining("겹침");
		assertThat(dbState()).isEqualTo(before);
	}

	@Test
	void runnerLoadPendingLogsAddedIdsWithoutBodies(CapturedOutput output) {
		addPending("Q-003");
		assertThat(new SeedRunner(loader(500), null, null, null).execute(args("load-pending"))).isEqualTo(1);
		assertThat(output.getAll()).contains("적재 전");
		setUp();
		loadedAndProcessed();
		addPending("Q-003");

		assertThat(new SeedRunner(loader(500), null, null, null).execute(args("load-pending"))).isZero();
		assertThat(output.getAll()).contains("Q-003").contains("process").doesNotContain("지어낸 문의 Q-003");
		assertThat(new SeedRunner(loader(500), null, null, null).execute(args("load-pending"))).isZero();
		assertThat(output.getAll()).contains("새 재생 대기 글이 없습니다");
	}

	static org.springframework.boot.ApplicationArguments args(String command) {
		return new org.springframework.boot.DefaultApplicationArguments("--seed.command=" + command);
	}

	// ---------- 저장소의 진짜 시드 파일(리뷰 CSV 없이 형식만) ----------

	@Test
	void repoSeedFilesParse() {
		Path seed = Path.of(ops.seedDir());
		Path planFile = Path.of(ops.seedPlanFile());
		SeedFiles.Apps appsFile = SeedFiles.readApps(seed.resolve("apps.json"));
		assertThat(appsFile.apps()).isNotEmpty();
		List<SeedFiles.UpdateDef> updateDefs = SeedFiles.readUpdates(seed.resolve("updates.json"));
		assertThat(updateDefs).isNotEmpty().allSatisfy(u -> {
			assertThat(u.changeItems()).isNotEmpty().allMatch(SeedFiles.ChangeItemDef::synthetic);
			if (u.planned()) {
				assertThat(u.synthetic()).isTrue();
				assertThat(u.releaseNote()).isNotNull();
				assertThat(u.releaseNote().synthetic()).isTrue();
			}
		});
		List<SeedFiles.InquiryDef> inquiryDefs = SeedFiles.readInquiries(seed.resolve("inquiries.jsonl"));
		assertThat(inquiryDefs).isNotEmpty().allMatch(SeedFiles.InquiryDef::synthetic);
		List<ManualClause> manual = ManualParser.parse(seed.resolve("manual/bug-report.md"));
		assertThat(manual).hasSize(10);
		assertThat(manual.stream().filter(c -> c.getKind() == com.opsassistant.common.type.ClauseKind.REQUIRED_INFO)).hasSize(4);
		assertThat(manual).allMatch(ManualClause::getSynthetic);
		List<SeedFiles.PlanRow> plan = SeedFiles.readPlan(planFile);
		Map<String, SeedFiles.PlanRow> inquiryPlan = new java.util.HashMap<>();
		plan.stream().filter(r -> r.channel().equals("INQUIRY")).forEach(r -> inquiryPlan.put(r.postRef(), r));
		assertThat(inquiryPlan.keySet()).containsExactlyInAnyOrderElementsOf(inquiryDefs.stream().map(SeedFiles.InquiryDef::id).toList());
		for (SeedFiles.InquiryDef q : inquiryDefs) {
			assertThat(inquiryPlan.get(q.id()).seedRole()).isEqualTo(q.seedRole());
		}
	}

	/** 확정표에서 재생 대기 글이 노리는 이슈는 이슈마다 한 건까지다(기능명세서 3.5의 규칙을 확정표 단계에서 지킨다). */
	@Test
	void repoPendingPostsTargetEachIssueAtMostOnce() throws Exception {
		Path planFile = Path.of(ops.seedPlanFile());
		List<String> expected = new java.util.ArrayList<>();
		try (CSVParser parser = CSVParser.parse(planFile, StandardCharsets.UTF_8,
				CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).setIgnoreEmptyLines(true).get())) {
			for (CSVRecord r : parser) {
				if (r.get("seed_role").equals("PENDING")) {
					assertThat(r.get("channel")).isEqualTo("INQUIRY");
					expected.add(r.get("expected"));
				}
			}
		}
		assertThat(expected).hasSizeGreaterThanOrEqualTo(2);
		List<String> issues = expected.stream().filter(e -> !e.equals("HOLD") && !e.equals("NOT_BUG")).toList();
		assertThat(issues).doesNotHaveDuplicates();
		List<SeedFiles.InquiryDef> pending = SeedFiles.readInquiries(Path.of(ops.seedDir()).resolve("inquiries.jsonl"))
				.stream().filter(q -> q.seedRole().equals("PENDING")).toList();
		assertThat(pending).hasSize(expected.size()).allSatisfy(q -> {
			assertThat(q.synthetic()).isTrue();
			assertThat(q.lang()).isIn("ko", "ja");
		});
	}
}
