package com.opsassistant.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.opsassistant.devdata.DevFixture;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 작업 5-1: 긴급 높음(묶이지 않음) 목록 (GET /apps/{packageId}/ungrouped). API 1.3, FR-48, NFR-04. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
class UngroupedApiTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	static final String LIVLY = DevFixture.LIVLY;
	static final JsonMapper JSON = JsonMapper.builder().build();

	static final Set<String> POST_KEYS = Set.of("id", "channel", "market", "lang", "postedOn", "rating",
			"appVersion", "excerpt", "excerptTruncated", "excerptKo", "synthetic", "result", "holdReason",
			"typeLabel", "symptomKo", "stage", "reason", "urgency", "urgencyReason", "issueId", "moved", "summary");

	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	FixedSnapshotProvider snapshots;

	@BeforeEach
	void reset() {
		testData.reset();
	}

	JsonNode getJson(String url, String visitor) throws Exception {
		MockHttpServletResponse res = mvc.perform(get(url).header("X-Visitor-Id", visitor)).andReturn().getResponse();
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		return JSON.readTree(res.getContentAsString());
	}

	JsonNode ungrouped(String app, String query, String visitor) throws Exception {
		return getJson("/api/v1/apps/" + app + "/ungrouped" + query, visitor);
	}

	JsonNode timeline(String app, String visitor) throws Exception {
		return getJson("/api/v1/apps/" + app + "/timeline", visitor);
	}

	static List<String> ids(JsonNode page) {
		List<String> ids = new ArrayList<>();
		page.get("items").forEach(p -> ids.add(p.get("id").asString()));
		return ids;
	}

	void insertNotGroupedHigh(String id, String date, String body) {
		jdbc.update("""
				insert into post (id, channel, package_id, market, lang, posted_on, rating, app_version, body, source_ref,
				  seed_role, seed_order, answerable, synthetic, excerpt_ko)
				values (?, 'REVIEW', ?, 'JP', 'ja', ?::date, 2, '3.1.0', ?, ?, 'INITIAL', null, false, false, null)""",
				id, LIVLY, date, body, "dev-" + id);
		jdbc.update("""
				insert into post_judgment (post_id, type_label, bug_symptom, urgency, urgency_reason, result)
				values (?, 'OTHER', 'NONE', 'HIGH', '개발용', 'NOT_GROUPED')""", id);
		snapshots.invalidateAll();
	}

	@Test
	void fr48_ungroupedListTotalEqualsTimelineCountAndOnlyHigh() throws Exception {
		JsonNode page = ungrouped(LIVLY, "", A);
		JsonNode counts = timeline(LIVLY, A).get("ungroupedHighCounts");

		assertThat(page.get("total").asInt()).isEqualTo(counts.get("review").asInt() + counts.get("inquiry").asInt());
		// 고정 데이터: R-0401(HIGH 11-24), Q-005(HIGH 11-26). NORMAL/LOW인 R-0402, R-0403은 빠진다. 날짜 늦은 순.
		assertThat(ids(page)).containsExactly("Q-005", "R-0401");
		page.get("items").forEach(p -> {
			assertThat(p.get("result").asString()).isEqualTo("NOT_GROUPED");
			assertThat(p.get("urgency").asString()).isEqualTo("HIGH");
			assertThat(p.get("moved").asBoolean()).isFalse();
		});
	}

	@Test
	void nfr04_ungroupedListKeeps200CharsAnd20Items() throws Exception {
		String longBody = "가".repeat(300);
		for (int i = 0; i < 25; i++) {
			insertNotGroupedHigh(String.format("R-08%02d", i), "2026-11-2" + (i % 10), longBody);
		}

		JsonNode page = ungrouped(LIVLY, "?size=50", A);
		assertThat(page.get("size").asInt()).isEqualTo(20);
		assertThat(page.get("items").size()).isEqualTo(20);
		assertThat(page.get("total").asInt()).isEqualTo(27);
		long truncated = 0;
		for (JsonNode p : page.get("items")) {
			assertThat(p.get("excerpt").asString().codePointCount(0, p.get("excerpt").asString().length()))
					.isLessThanOrEqualTo(200);
			if (p.get("excerptTruncated").asBoolean()) {
				truncated++;
				assertThat(p.get("excerpt").asString()).hasSize(200);
			}
		}
		assertThat(truncated).isGreaterThan(0);
		JsonNode second = ungrouped(LIVLY, "?page=1&size=20", A);
		assertThat(second.get("items").size()).isEqualTo(7);
		assertThat(second.get("total").asInt()).isEqualTo(27);
	}

	@Test
	void ungroupedExcludesUnprocessedAndUnplayedPending() throws Exception {
		List<String> listed = ids(ungrouped(LIVLY, "", A));
		// 판정이 없는 글(처리 전, R-05xx)과 재생하지 않은 재생 대기 글(Q-021~Q-024)은 나오지 않는다.
		assertThat(listed).noneMatch(id -> id.startsWith("R-05"));
		assertThat(listed).doesNotContain(DevFixture.Q_021, DevFixture.Q_023_ATTACHED, DevFixture.Q_024_HOLD);
		assertThat(listed).containsExactlyInAnyOrder("Q-005", "R-0401");
		// 처리 전 글을 NOT_GROUPED HIGH 판정 없이 두었을 때도 총합이 타임라인과 맞는다.
		JsonNode counts = timeline(LIVLY, A).get("ungroupedHighCounts");
		assertThat(counts.get("review").asInt() + counts.get("inquiry").asInt()).isEqualTo(listed.size());
	}

	@Test
	void unprocessedAppReturnsEmptyList() throws Exception {
		jdbc.update("delete from post_judgment where post_id in (select id from post where package_id = ?)",
				DevFixture.POKECOLO);
		snapshots.invalidateAll();

		JsonNode page = ungrouped(DevFixture.POKECOLO, "", A);
		assertThat(page.get("items").size()).isZero();
		assertThat(page.get("total").asInt()).isZero();
		assertThat(page.get("page").asInt()).isZero();
		assertThat(page.get("size").asInt()).isEqualTo(20);

		MockHttpServletResponse res = mvc.perform(get("/api/v1/apps/no.such.app/ungrouped").header("X-Visitor-Id", A))
				.andReturn().getResponse();
		assertThat(res.getStatus()).isEqualTo(404);
		assertThat(JSON.readTree(res.getContentAsString()).get("code").asString()).isEqualTo("NOT_FOUND");
		res = mvc.perform(get("/api/v1/apps/" + LIVLY + "/ungrouped?page=-1").header("X-Visitor-Id", A))
				.andReturn().getResponse();
		assertThat(res.getStatus()).isEqualTo(400);
	}

	@Test
	void fr48_closingHighHoldAddsItToThatVisitorsUngroupedList() throws Exception {
		JsonNode bBefore = ungrouped(LIVLY, "", B);
		MockHttpServletResponse res = mvc.perform(post("/api/v1/posts/R-0301/move")
				.header("X-Visitor-Id", A)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"target\":\"OTHER\"}")).andReturn().getResponse();
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);

		JsonNode a = ungrouped(LIVLY, "", A);
		assertThat(ids(a)).containsExactly("Q-005", "R-0301", "R-0401");
		for (JsonNode p : a.get("items")) {
			if (p.get("id").asString().equals("R-0301")) {
				assertThat(p.get("moved").asBoolean()).isTrue();
				assertThat(p.get("result").asString()).isEqualTo("NOT_GROUPED");
			}
		}
		JsonNode counts = timeline(LIVLY, A).get("ungroupedHighCounts");
		assertThat(a.get("total").asInt()).isEqualTo(counts.get("review").asInt() + counts.get("inquiry").asInt());
		assertThat(ungrouped(LIVLY, "", B)).isEqualTo(bBefore);
		assertThat(ids(bBefore)).doesNotContain("R-0301");
	}

	@Test
	void ungroupedResponseMatchesApiShape() throws Exception {
		JsonNode page = ungrouped(LIVLY, "?page=0&size=20", A);
		assertThat(Set.copyOf(page.propertyNames())).isEqualTo(Set.of("items", "page", "size", "total"));
		assertThat(page.get("items").size()).isEqualTo(2);
		for (JsonNode p : page.get("items")) {
			assertThat(Set.copyOf(p.propertyNames())).isEqualTo(POST_KEYS);
			assertThat(p.get("holdReason").isNull()).isTrue();
			assertThat(p.get("issueId").isNull()).isTrue();
		}
	}

	JsonNode notGrouped(String app, String query, String visitor) throws Exception {
		return getJson("/api/v1/apps/" + app + "/not-grouped" + query, visitor);
	}

	void insertNotGrouped(String id, String date, String urgency, String body) {
		jdbc.update("""
				insert into post (id, channel, package_id, market, lang, posted_on, rating, app_version, body, source_ref,
				  seed_role, seed_order, answerable, synthetic, excerpt_ko)
				values (?, 'REVIEW', ?, 'JP', 'ja', ?::date, 2, '3.1.0', ?, ?, 'INITIAL', null, false, false, null)""",
				id, LIVLY, date, body, "dev-" + id);
		jdbc.update("""
				insert into post_judgment (post_id, type_label, bug_symptom, urgency, urgency_reason, result)
				values (?, 'OTHER', 'NONE', ?, '개발용', 'NOT_GROUPED')""", id, urgency);
		snapshots.invalidateAll();
	}

	@Test
	void notGroupedListHasAllUrgenciesSortedAndKeepsUngroupedHighOnly() throws Exception {
		JsonNode all = notGrouped(LIVLY, "", A);
		List<String> listed = ids(all);
		// 고정 데이터: Q-005(HIGH 11-26), R-0401(HIGH 11-24), R-0402(NORMAL 11-25), R-0403(LOW 11-26).
		// 같은 긴급도(HIGH)에서는 날짜 늦은 Q-005가 앞선다.
		assertThat(listed).containsExactly("Q-005", "R-0401", "R-0402", "R-0403");
		assertThat(all.get("total").asInt()).isEqualTo(4);
		all.get("items").forEach(p -> {
			assertThat(p.get("result").asString()).isEqualTo("NOT_GROUPED");
			assertThat(p.get("moved").asBoolean()).isFalse();
		});
		// 긴급도 순위(HIGH > NORMAL > LOW > null) -> 날짜 늦은 순 -> 글 ID 오름차순
		int rank = -1;
		for (JsonNode p : all.get("items")) {
			int r = switch (p.get("urgency").isNull() ? "NULL" : p.get("urgency").asString()) {
				case "HIGH" -> 0;
				case "NORMAL" -> 1;
				case "LOW" -> 2;
				default -> 3;
			};
			assertThat(r).isGreaterThanOrEqualTo(rank);
			rank = r;
		}
		// 기존 /ungrouped는 여전히 HIGH만
		assertThat(ids(ungrouped(LIVLY, "", A))).containsExactly("Q-005", "R-0401");
	}

	@Test
	void notGroupedSortsSameUrgencyAndDateByPostIdAscending() throws Exception {
		insertNotGrouped("R-0911", "2026-11-25", "NORMAL", "개발용 지어낸 글");
		insertNotGrouped("R-0910", "2026-11-25", "NORMAL", "개발용 지어낸 글");
		insertNotGrouped("R-0912", "2026-11-26", "NORMAL", "개발용 지어낸 글");

		List<String> listed = ids(notGrouped(LIVLY, "", A));
		// NORMAL 안에서 날짜 늦은 순, 같은 날짜면 글 ID 오름차순.
		assertThat(listed).containsExactly("Q-005", "R-0401", "R-0912", "R-0402", "R-0910", "R-0911", "R-0403");
	}

	@Test
	void notGroupedExcludesUnprocessedAndUnplayedPending() throws Exception {
		List<String> listed = ids(notGrouped(LIVLY, "", A));
		assertThat(listed).noneMatch(id -> id.startsWith("R-05"));
		assertThat(listed).doesNotContain(DevFixture.Q_021, DevFixture.Q_023_ATTACHED, DevFixture.Q_024_HOLD);

		// NOT_GROUPED 판정을 가진 재생 대기 글: 재생하지 않은 방문자에게는 보이지 않는다.
		jdbc.update("""
				insert into post (id, channel, package_id, market, lang, posted_on, rating, app_version, body, source_ref,
				  seed_role, seed_order, answerable, synthetic, excerpt_ko)
				values ('Q-0990', 'INQUIRY', ?, null, 'ko', '2026-11-23'::date, null, null, '개발용 지어낸 문의', null,
				  'PENDING', null, true, true, null)""", LIVLY);
		jdbc.update("""
				insert into post_judgment (post_id, type_label, bug_symptom, urgency, urgency_reason, result)
				values ('Q-0990', 'OTHER', 'NONE', 'HIGH', '개발용', 'NOT_GROUPED')""");
		snapshots.invalidateAll();
		assertThat(ids(notGrouped(LIVLY, "", A))).doesNotContain("Q-0990");

		// 재생한 방문자(A)에게만 보이고, B에게는 여전히 보이지 않는다.
		jdbc.update("insert into visitor values (?, now(), now()) on conflict do nothing", A);
		jdbc.update("insert into visitor_replay values (?, ?, now())", A, "Q-0990");
		assertThat(ids(notGrouped(LIVLY, "", A))).contains("Q-0990");
		assertThat(ids(notGrouped(LIVLY, "", B))).doesNotContain("Q-0990");
	}

	int notGroupedCountSum(String visitor) throws Exception {
		JsonNode c = timeline(LIVLY, visitor).get("notGroupedCounts");
		return c.get("review").asInt() + c.get("inquiry").asInt();
	}

	@Test
	void notGroupedCountsMatchListTotalByChannelAndIgnoreUnplayedPending() throws Exception {
		JsonNode c = timeline(LIVLY, A).get("notGroupedCounts");
		// 고정 데이터: 리뷰 R-0401, R-0402, R-0403 + 문의 Q-005. 처리 전 글과 재생 대기 글은 세지 않는다.
		assertThat(c.get("review").asInt()).isEqualTo(3);
		assertThat(c.get("inquiry").asInt()).isEqualTo(1);
		assertThat(notGroupedCountSum(A)).isEqualTo(notGrouped(LIVLY, "", A).get("total").asInt());

		// 재생하지 않은 대기 글(NOT_GROUPED 판정 있음)은 세지 않고, 재생한 방문자에게만 늘어난다.
		jdbc.update("""
				insert into post (id, channel, package_id, market, lang, posted_on, rating, app_version, body, source_ref,
				  seed_role, seed_order, answerable, synthetic, excerpt_ko)
				values ('Q-0991', 'INQUIRY', ?, null, 'ko', '2026-11-23'::date, null, null, '개발용 지어낸 문의', null,
				  'PENDING', null, true, true, null)""", LIVLY);
		jdbc.update("""
				insert into post_judgment (post_id, type_label, bug_symptom, urgency, urgency_reason, result)
				values ('Q-0991', 'OTHER', 'NONE', 'LOW', '개발용', 'NOT_GROUPED')""");
		snapshots.invalidateAll();
		assertThat(timeline(LIVLY, A).get("notGroupedCounts").get("inquiry").asInt()).isEqualTo(1);

		jdbc.update("insert into visitor values (?, now(), now()) on conflict do nothing", A);
		jdbc.update("insert into visitor_replay values (?, ?, now())", A, "Q-0991");
		assertThat(timeline(LIVLY, A).get("notGroupedCounts").get("inquiry").asInt()).isEqualTo(2);
		assertThat(notGroupedCountSum(A)).isEqualTo(notGrouped(LIVLY, "", A).get("total").asInt());
		assertThat(timeline(LIVLY, B).get("notGroupedCounts").get("inquiry").asInt()).isEqualTo(1);
	}

	@Test
	void closingHoldAsOtherRaisesNotGroupedCountOnlyForThatVisitor() throws Exception {
		int aBefore = notGroupedCountSum(A);
		int bBefore = notGroupedCountSum(B);
		MockHttpServletResponse res = mvc.perform(post("/api/v1/posts/R-0301/move")
				.header("X-Visitor-Id", A)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"target\":\"OTHER\"}")).andReturn().getResponse();
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);

		assertThat(notGroupedCountSum(A)).isEqualTo(aBefore + 1);
		assertThat(notGroupedCountSum(A)).isEqualTo(notGrouped(LIVLY, "", A).get("total").asInt());
		assertThat(notGroupedCountSum(B)).isEqualTo(bBefore);
	}

	@Test
	void notGroupedResponseMatchesApiShape() throws Exception {
		JsonNode page = notGrouped(LIVLY, "?page=0&size=20", A);
		assertThat(Set.copyOf(page.propertyNames())).isEqualTo(Set.of("items", "page", "size", "total"));
		assertThat(page.get("items").size()).isEqualTo(4);
		for (JsonNode p : page.get("items")) {
			assertThat(Set.copyOf(p.propertyNames())).isEqualTo(POST_KEYS);
			assertThat(p.get("holdReason").isNull()).isTrue();
			assertThat(p.get("issueId").isNull()).isTrue();
		}
	}

	@Test
	void notGroupedPagesAndKeeps200CharsAnd20Items() throws Exception {
		int base = notGrouped(LIVLY, "", A).get("total").asInt();
		String longBody = "가".repeat(300);
		for (int i = 0; i < 25; i++) {
			insertNotGrouped(String.format("R-09%02d", i), "2026-11-2" + (i % 10), i % 2 == 0 ? "LOW" : "NORMAL",
					longBody);
		}
		JsonNode page = notGrouped(LIVLY, "?size=50", A);
		assertThat(page.get("size").asInt()).isEqualTo(20);
		assertThat(page.get("items").size()).isEqualTo(20);
		assertThat(page.get("total").asInt()).isEqualTo(base + 25);
		long truncated = 0;
		for (JsonNode p : page.get("items")) {
			assertThat(p.get("excerpt").asString().codePointCount(0, p.get("excerpt").asString().length()))
					.isLessThanOrEqualTo(200);
			if (p.get("excerptTruncated").asBoolean()) {
				truncated++;
				assertThat(p.get("excerpt").asString()).hasSize(200);
			}
		}
		assertThat(truncated).isGreaterThan(0);
		JsonNode second = notGrouped(LIVLY, "?page=1&size=20", A);
		assertThat(second.get("items").size()).isEqualTo(base + 25 - 20);
		assertThat(second.get("page").asInt()).isEqualTo(1);
	}

	@Test
	void notGroupedMissingAppIs404AndUnprocessedAppIsEmpty() throws Exception {
		jdbc.update("delete from post_judgment where post_id in (select id from post where package_id = ?)",
				DevFixture.POKECOLO);
		snapshots.invalidateAll();
		JsonNode page = notGrouped(DevFixture.POKECOLO, "", A);
		assertThat(page.get("items").size()).isZero();
		assertThat(page.get("total").asInt()).isZero();

		MockHttpServletResponse res = mvc.perform(get("/api/v1/apps/no.such.app/not-grouped").header("X-Visitor-Id", A))
				.andReturn().getResponse();
		assertThat(res.getStatus()).isEqualTo(404);
		assertThat(JSON.readTree(res.getContentAsString()).get("code").asString()).isEqualTo("NOT_FOUND");
		res = mvc.perform(get("/api/v1/apps/" + LIVLY + "/not-grouped?page=-1").header("X-Visitor-Id", A))
				.andReturn().getResponse();
		assertThat(res.getStatus()).isEqualTo(400);
	}

	@Test
	void notGroupedShowsVisitorClosedPostAsMovedOnlyForThatVisitor() throws Exception {
		MockHttpServletResponse res = mvc.perform(post("/api/v1/posts/R-0301/move")
				.header("X-Visitor-Id", A)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"target\":\"OTHER\"}")).andReturn().getResponse();
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);

		JsonNode a = notGrouped(LIVLY, "?size=20", A);
		boolean found = false;
		for (JsonNode p : a.get("items")) {
			if (p.get("id").asString().equals("R-0301")) {
				found = true;
				assertThat(p.get("moved").asBoolean()).isTrue();
				assertThat(p.get("result").asString()).isEqualTo("NOT_GROUPED");
			}
		}
		assertThat(found).isTrue();
		assertThat(ids(notGrouped(LIVLY, "?size=20", B))).doesNotContain("R-0301");
	}
}
