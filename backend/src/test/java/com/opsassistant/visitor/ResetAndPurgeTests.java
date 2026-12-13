package com.opsassistant.visitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.config.OpsProperties;
import com.opsassistant.devdata.DevFixture;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 작업 4-6: 되돌리기(POST /visitor/reset, FR-37)와 보존 기간 정리(NFR-06). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
class ResetAndPurgeTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	static final String[] VISITOR_TABLES = { "visitor_replay", "visitor_post_move", "visitor_release_note",
			"approval_record", "visitor_resolution" };
	static final List<String> FIXED_TABLES = List.of("app", "app_market", "app_update", "change_item",
			"release_note", "post", "post_judgment", "issue_membership", "issue_impact", "manual_clause",
			"post_info_check", "issue_action", "draft", "prep_card", "prep_card_item", "run", "run_step");

	/** 지금 있는 쓰기 엔드포인트 목록. 엔드포인트가 더해지면 여기에 한 줄을 더한다. */
	static final List<Function<String, MockHttpServletRequestBuilder>> WRITE_ENDPOINTS = List.of(
			v -> post("/api/v1/visitor/reset").header("X-Visitor-Id", v),
			v -> post("/api/v1/drafts/" + DevFixture.DRAFT_ISS_001_TICKET + "/decision").header("X-Visitor-Id", v)
					.contentType(MediaType.APPLICATION_JSON).content("{}"),
			v -> post("/api/v1/updates/" + DevFixture.UPD_3_3_0 + "/release-note/register").header("X-Visitor-Id", v),
			v -> post("/api/v1/prep-card-items/PCI-livly-3.3.0-r1-01/decision").header("X-Visitor-Id", v)
					.contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"APPROVE\"}"),
			v -> post("/api/v1/prep-cards/PRC-livly-3.3.0-r1/approve-all").header("X-Visitor-Id", v));

	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	PurgeService purge;
	@Autowired
	OpsProperties ops;
	@Autowired
	Clock clock;

	@BeforeEach
	void reset() {
		testData.reset();
	}

	void seedState(String visitor, Instant lastSeen) {
		jdbc.update("insert into visitor values (?, ?, ?) on conflict do nothing", visitor, java.sql.Timestamp.from(lastSeen),
				java.sql.Timestamp.from(lastSeen));
		String issue = "VIS-" + visitor.substring(0, 4);
		jdbc.update("""
				insert into issue (id, package_id, title, origin, visitor_id, created_at)
				values (?, ?, '방문자 이슈', 'VISITOR', ?, now())""", issue, DevFixture.LIVLY, visitor);
		jdbc.update("insert into visitor_replay values (?, 'Q-021', now())", visitor);
		jdbc.update("""
				insert into visitor_post_move (visitor_id, post_id, from_issue_id, to_issue_id, to_state, moved_at)
				values (?, ?, ?, ?, 'ISSUE', now())""", visitor, DevFixture.MOVABLE_REVIEW, DevFixture.ISS_001, issue);
		jdbc.update("insert into visitor_release_note values (?, ?, ?, now())", visitor, DevFixture.UPD_3_3_0,
				DevFixture.RELEASE_NOTE_3_3_0);
		jdbc.update("""
				insert into approval_record (visitor_id, target_type, draft_id, action, edited, body_snapshot,
				  basis_snapshot, counts_snapshot, counts_version, decided_at, superseded)
				values (?, 'DRAFT', ?, 'APPROVE', false, '{}', '{}', '{}', 'v', now(), false)""", visitor,
				DevFixture.DRAFT_ISS_001_TICKET);
		jdbc.update("insert into visitor_resolution values (?, ?, null, now(), null)", visitor, DevFixture.ISS_001);
	}

	int count(String table, String visitor) {
		return jdbc.queryForObject("select count(*) from " + table + " where visitor_id = ?", Integer.class, visitor);
	}

	int stateRows(String visitor) {
		int n = count("issue", visitor);
		for (String t : VISITOR_TABLES) {
			n += count(t, visitor);
		}
		return n;
	}

	String hashOf(String from) {
		return jdbc.queryForObject("select count(*) || ':' || coalesce(md5(string_agg(x::text, '|' order by x::text)), '') from "
				+ from + " x", String.class);
	}

	Map<String, String> fixedHashes() {
		Map<String, String> m = new LinkedHashMap<>();
		for (String t : FIXED_TABLES) {
			m.put(t, hashOf(t));
		}
		m.put("issue_fixed", hashOf("(select * from issue where origin <> 'VISITOR')"));
		return m;
	}

	@Test
	void fr37_resetClearsOnlyThatVisitor() throws Exception {
		Instant now = Instant.now(clock);
		seedState(A, now);
		seedState(B, now);
		assertThat(stateRows(A)).isEqualTo(6);

		mvc.perform(post("/api/v1/visitor/reset").header("X-Visitor-Id", A))
				.andExpect(status().isNoContent()).andExpect(content().string(""));

		assertThat(stateRows(A)).isZero();
		assertThat(stateRows(B)).isEqualTo(6);
		// 지운 뒤 화면은 처음 방문과 같다: 되돌린 방문자의 타임라인 읽기가 정상이다.
		mvc.perform(get("/api/v1/apps/" + DevFixture.LIVLY + "/timeline").header("X-Visitor-Id", A))
				.andExpect(status().isOk());
	}

	@Test
	void resetRemovesVisitorIssues() throws Exception {
		seedState(A, Instant.now(clock));
		// 방문자 이슈에 딸린 행이 있어도 지워진다.
		String issue = "VIS-aaaa";
		jdbc.update("insert into issue_membership values ('Q-004', ?)", issue);
		jdbc.update("insert into issue_impact (issue_id, clause_ids) values (?, '{}')", issue);
		assertThat(count("issue", A)).isEqualTo(1);

		mvc.perform(post("/api/v1/visitor/reset").header("X-Visitor-Id", A)).andExpect(status().isNoContent());

		assertThat(count("issue", A)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from issue where id = ?", Integer.class, issue)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from issue_membership where issue_id = ?", Integer.class, issue))
				.isZero();
		assertThat(jdbc.queryForObject("select count(*) from issue where origin <> 'VISITOR'", Integer.class))
				.isEqualTo(4);
	}

	@Test
	void fr37_noEndpointWritesFixedData() throws Exception {
		seedState(B, Instant.now(clock));
		Map<String, String> before = fixedHashes();
		for (var endpoint : WRITE_ENDPOINTS) {
			mvc.perform(endpoint.apply(A)).andReturn();
			mvc.perform(endpoint.apply(B)).andReturn();
		}
		assertThat(fixedHashes()).isEqualTo(before);
	}

	@Test
	void visitorStateOlderThan30DaysIsPurged_recentKept() {
		assertThat(ops.visitorRetentionDays()).isEqualTo(30);
		Instant now = Instant.now(clock);
		seedState(A, now.minus(31, ChronoUnit.DAYS));
		seedState(B, now.minus(29, ChronoUnit.DAYS));

		int purged = purge.purgeExpired();

		assertThat(purged).isEqualTo(1);
		assertThat(stateRows(A)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from visitor where id = ?", Integer.class, A)).isZero();
		assertThat(stateRows(B)).isEqualTo(6);
		assertThat(jdbc.queryForObject("select count(*) from visitor where id = ?", Integer.class, B)).isEqualTo(1);
	}

	Instant lastSeen(String visitor) {
		return jdbc.queryForObject("select last_seen_at from visitor where id = ?", java.sql.Timestamp.class, visitor)
				.toInstant();
	}

	void read(String visitor) throws Exception {
		mvc.perform(get("/api/v1/apps/" + DevFixture.LIVLY + "/timeline").header("X-Visitor-Id", visitor))
				.andExpect(status().isOk());
	}

	@Test
	void nfr06_readRequestRefreshesLastSeenSoReaderIsNotPurged() throws Exception {
		Instant now = Instant.now(clock);
		seedState(A, now.minus(31, ChronoUnit.DAYS));

		read(A);

		assertThat(lastSeen(A)).isAfter(now.minus(1, ChronoUnit.MINUTES));
		assertThat(purge.purgeExpired()).isZero();
		assertThat(stateRows(A)).isEqualTo(6);
	}

	@Test
	void readRequestRefreshesLastSeenAtMostOncePerHour() throws Exception {
		Instant recent = Instant.now(clock).minus(30, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS);
		seedState(A, recent);

		read(A);

		assertThat(lastSeen(A)).isEqualTo(recent);
	}

	@Test
	void readRequestDoesNotCreateVisitorRow() throws Exception {
		read(A);

		assertThat(jdbc.queryForObject("select count(*) from visitor where id = ?", Integer.class, A)).isZero();
	}
}
