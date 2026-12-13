package com.opsassistant.prepcard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.common.dto.BaseUpdateDto;
import com.opsassistant.common.dto.ChannelCountsDto;
import com.opsassistant.common.dto.CountDto;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.devdata.DevFixture;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import com.opsassistant.visitor.ResetService;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 작업 4-5: 준비 카드 API (API 1.5). 릴리스 노트 등록(runId만, 반영은 SSE 끝), GET …/prep-card, 항목 결정, 모두 승인.
 * 개발용 고정 데이터의 준비 카드를 지우고 3.3.0(예정) 릴리스 노트에 값을 아는 두 항목짜리 카드와 그 실행을 넣는다. 1번 항목은 ISS-001을 근거로 한
 * PAST_ISSUE이고 건수는 고정 데이터 기준으로 복사해 둔다(PrepCardStage와 같은 모양). 2번 항목은 NONE.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "ops.replay-gap-max-ms=20")
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
@ExtendWith(OutputCaptureExtension.class)
class PrepCardApiTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
	static final String UPD = DevFixture.UPD_3_3_0;
	static final String CARD = "PRC-livly-3.3.0-r1";
	static final String ITEM1 = "PCI-livly-3.3.0-r1-01";
	static final String ITEM2 = "PCI-livly-3.3.0-r1-02";
	static final String RUN = "RUN-" + CARD;
	static final JsonMapper JSON = JsonMapper.builder().build();
	static final Set<String> CARD_KEYS = Set.of("registered", "id", "updateId", "updateLabel", "status", "basisAt",
			"synthetic", "items");
	static final Set<String> ITEM_KEYS = Set.of("id", "seq", "status", "changeItem", "basisType", "basisReason",
			"observed", "linkedChange", "clauses", "editable", "approval");
	static final Set<String> OBSERVED_KEYS = Set.of("issue", "evidenceLabel", "baseUpdate", "counts", "currentCounts",
			"channelCounts", "currentChannelCounts");
	static final Set<String> EDITABLE_KEYS = Set.of("expectedInquiries", "preCheckRequest", "answerTemplateKo",
			"answerTemplateJa", "answerTemplateJaKo", "watchItem");
	static final Set<String> APPROVAL_KEYS = Set.of("action", "edited", "decidedAt", "recordLabels", "body",
			"rejectReasonCode", "rejectReasonText");

	@LocalServerPort
	int port;
	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	FixedSnapshotProvider snapshots;
	@Autowired
	VisibleStateService visibleStates;
	@Autowired
	JsonMapper springJson;
	@Autowired
	LlmPort llm;
	@Autowired
	RagSearchPort rag;
	@Autowired
	ResetService resetService;
	@Autowired
	TransactionTemplate tx;

	final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(5)).build();

	@BeforeEach
	void reset() {
		testData.reset();
		insertCard();
	}

	// ---------------------------------------------------------------- fixture

	void insertCard() {
		// 개발용 고정 데이터에 같은 ID의 카드가 있으므로 지우고, 이 테스트가 값을 아는 카드를 넣는다
		jdbc.update("delete from run_step where run_id = ?", RUN);
		jdbc.update("delete from run where id = ?", RUN);
		jdbc.update("delete from prep_card_item where card_id = ?", CARD);
		jdbc.update("delete from prep_card where id = ?", CARD);
		jdbc.update("insert into prep_card (id, release_note_id, basis_at) values (?, ?, '2026-12-03T03:00:00Z'::timestamptz)",
				CARD, DevFixture.RELEASE_NOTE_3_3_0);
		jdbc.update("""
				insert into prep_card_item (id, card_id, change_item_id, seq, basis_type, basis_issue_id, basis_clause_ids,
				  basis_reason, basis_counts, narrative)
				values (?, ?, 'CHG-livly-3.3.0-01', 1, 'PAST_ISSUE', ?, '{}', '개발용 근거 이유', ?::jsonb, ?::jsonb)""",
				ITEM1, CARD, DevFixture.ISS_001, basisCounts(DevFixture.ISS_001).toString(), narrative("1").toString());
		jdbc.update("""
				insert into prep_card_item (id, card_id, change_item_id, seq, basis_type, basis_issue_id, basis_clause_ids,
				  basis_reason, basis_counts, narrative)
				values (?, ?, 'CHG-livly-3.3.0-02', 2, 'NONE', null, '{}', null, null, ?::jsonb)""",
				ITEM2, CARD, narrative("2").toString());
		jdbc.update("""
				insert into run (id, kind, post_id, prep_card_id, model, executed_at, input_tokens, output_tokens)
				values (?, 'PREP_CARD', null, ?, 'claude-opus-5-5', now(), 10, 20)""", RUN, CARD);
		String[][] steps = { { "READ_NOTE", "변경 항목 2개" }, { "FIND_ISSUES", "후보 이슈 1개" },
				{ "PICK_BASIS", "지난 이슈 1개, 근거 없음 1개" }, { "BUILD_CARD", "항목 2개 작성" } };
		for (int i = 0; i < steps.length; i++) {
			jdbc.update("insert into run_step (run_id, seq, step, status, summary, gap_ms) values (?, ?, ?, 'DONE', ?, 0)",
					RUN, i + 1, steps[i][0], steps[i][1]);
		}
	}

	/** PrepCardStage.basisCounts와 같은 모양: 고정 데이터(초기 소속)로 센 값. */
	JsonNode basisCounts(String issueId) {
		FixedSnapshot s = snapshots.get(DevFixture.LIVLY);
		IssueAggregate a = IssueAggregator.aggregate(issueId, visibleStates.basis(DevFixture.LIVLY), s,
				visibleStates.rules());
		ObjectNode node = springJson.createObjectNode();
		node.set("baseUpdate", springJson.valueToTree(BaseUpdateDto.from(a.baseUpdate())));
		node.set("counts", springJson.valueToTree(a.counts().stream().map(CountDto::from).toList()));
		node.set("channelCounts", springJson.valueToTree(ChannelCountsDto.from(a.channelCounts())));
		return node;
	}

	static ObjectNode narrative(String tag) {
		ObjectNode n = JSON.createObjectNode();
		n.putArray("expectedInquiries").add("예상 문의 " + tag);
		n.put("preCheckRequest", "사전 확인 요청 " + tag);
		n.put("answerTemplateKo", "답변 " + tag);
		n.put("answerTemplateJa", "回答 " + tag);
		n.put("answerTemplateJaKo", "답변 번역 " + tag);
		n.put("watchItem", "감시 항목 " + tag);
		return n;
	}

	// ---------------------------------------------------------------- helpers

	MockHttpServletResponse register(String updateId, String visitor) throws Exception {
		return mvc.perform(post("/api/v1/updates/" + updateId + "/release-note/register").header("X-Visitor-Id", visitor))
				.andReturn().getResponse();
	}

	JsonNode registerOk(String visitor) throws Exception {
		MockHttpServletResponse res = register(UPD, visitor);
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		return JSON.readTree(res.getContentAsString());
	}

	record SseEvent(String name, JsonNode data) {
	}

	List<SseEvent> stream(String runId, String visitor) throws Exception {
		HttpResponse<String> res = http.send(eventsRequest(runId, visitor), HttpResponse.BodyHandlers.ofString());
		assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
		return parseEvents(res.body());
	}

	HttpRequest eventsRequest(String runId, String visitor) {
		return HttpRequest.newBuilder(
				URI.create("http://localhost:" + port + "/api/v1/runs/" + runId + "/events?visitorId=" + visitor))
				.header("Accept", "text/event-stream").timeout(Duration.ofSeconds(20)).GET().build();
	}

	/**
	 * 되돌리기가 스트림 도중에 커밋되게 한다: 방문자 잠금을 쥔 트랜잭션에서 되돌린 뒤(아직 커밋 전) 스트림을 열고, 커밋한 다음 끝까지 읽는다.
	 * 스트림의 반영 트랜잭션은 이 잠금이 풀릴 때까지 기다리므로 시간에 기대지 않는다.
	 */
	List<SseEvent> streamWithResetMidway(String runId, String visitor) {
		AtomicReference<HttpResponse<Stream<String>>> opened = new AtomicReference<>();
		tx.executeWithoutResult(status -> {
			resetService.reset(visitor);
			try {
				opened.set(http.send(eventsRequest(runId, visitor), HttpResponse.BodyHandlers.ofLines()));
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
		assertThat(opened.get().statusCode()).isEqualTo(200);
		try (Stream<String> lines = opened.get().body()) {
			return parseEvents(String.join("\n", lines.toList()) + "\n");
		}
	}

	static List<SseEvent> parseEvents(String body) {
		List<SseEvent> events = new ArrayList<>();
		String name = null;
		StringBuilder data = new StringBuilder();
		for (String line : body.split("\n", -1)) {
			if (line.isEmpty()) {
				if (name != null) {
					events.add(new SseEvent(name, JSON.readTree(data.toString())));
				}
				name = null;
				data.setLength(0);
			} else if (line.startsWith("event:")) {
				name = line.substring("event:".length()).strip();
			} else if (line.startsWith("data:")) {
				data.append(line.substring("data:".length()));
			}
		}
		return events;
	}

	/** 등록하고 스트림을 끝까지 듣는다. run.completed의 data를 돌려준다. */
	JsonNode registerAndStream(String visitor) throws Exception {
		JsonNode reg = registerOk(visitor);
		List<SseEvent> events = stream(reg.get("runId").asString(), visitor);
		assertThat(events.getLast().name()).isEqualTo("run.completed");
		return events.getLast().data();
	}

	JsonNode getJson(String url, String visitor) throws Exception {
		MockHttpServletResponse res = mvc.perform(get(url).header("X-Visitor-Id", visitor)).andReturn().getResponse();
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		return JSON.readTree(res.getContentAsString());
	}

	JsonNode card(String visitor) throws Exception {
		return getJson("/api/v1/updates/" + UPD + "/prep-card", visitor);
	}

	JsonNode item(JsonNode card, String itemId) {
		for (JsonNode i : card.get("items")) {
			if (i.get("id").asString().equals(itemId)) {
				return i;
			}
		}
		throw new AssertionError("no item " + itemId);
	}

	MockHttpServletResponse decide(String itemId, String visitor, String body) throws Exception {
		return mvc.perform(post("/api/v1/prep-card-items/" + itemId + "/decision").header("X-Visitor-Id", visitor)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse();
	}

	JsonNode decideOk(String itemId, String visitor, String body) throws Exception {
		MockHttpServletResponse res = decide(itemId, visitor, body);
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		return JSON.readTree(res.getContentAsString());
	}

	static String approve() {
		return "{\"action\":\"APPROVE\",\"editable\":{},\"rejectReasonCode\":null,\"rejectReasonText\":null}";
	}

	static String reject() {
		return "{\"action\":\"REJECT\",\"editable\":{},\"rejectReasonCode\":\"NOT_NEEDED\",\"rejectReasonText\":null}";
	}

	MockHttpServletResponse approveAll(String cardId, String visitor) throws Exception {
		return mvc.perform(post("/api/v1/prep-cards/" + cardId + "/approve-all").header("X-Visitor-Id", visitor))
				.andReturn().getResponse();
	}

	static void expectError(MockHttpServletResponse res, int status, String code) throws Exception {
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(status);
		assertThat(JSON.readTree(res.getContentAsString()).get("code").asString()).isEqualTo(code);
	}

	String cardStatus(String visitor) throws Exception {
		return card(visitor).get("status").asString();
	}

	int count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Integer.class, args);
	}

	JsonNode timelineUpdate(String updateId, String visitor) throws Exception {
		for (JsonNode u : getJson("/api/v1/apps/" + DevFixture.LIVLY + "/timeline", visitor).get("updates")) {
			if (u.get("id").asString().equals(updateId)) {
				return u;
			}
		}
		throw new AssertionError("no update " + updateId);
	}

	static Set<String> keys(JsonNode node) {
		Set<String> keys = new HashSet<>();
		node.propertyNames().forEach(keys::add);
		return keys;
	}

	// ---------------------------------------------------------------- 등록 (FR-06, FR-07)

	@Test
	void fr07_registerTwiceYieldsOneCard() throws Exception {
		JsonNode first = registerOk(A);
		assertThat(first.get("prepCardId").asString()).isEqualTo(CARD);
		assertThat(first.get("runId").asString()).isEqualTo(RUN);
		assertThat(first.get("alreadyRegistered").asBoolean()).isFalse();
		stream(RUN, A);

		JsonNode second = registerOk(A);
		assertThat(second.get("prepCardId").asString()).isEqualTo(CARD);
		assertThat(second.get("alreadyRegistered").asBoolean()).isTrue();
		JsonNode completed = stream(RUN, A).getLast().data();
		assertThat(completed.get("applied").asBoolean()).isFalse();

		assertThat(count("select count(*) from visitor_release_note where visitor_id = ?", A)).isEqualTo(1);
		assertThat(count("select count(*) from prep_card")).isEqualTo(1);
		assertThat(card(A).get("id").asString()).isEqualTo(CARD);
	}

	@Test
	void prepCardNotRegisteredBeforeStreamCompletes(CapturedOutput output) throws Exception {
		registerOk(A);
		JsonNode before = card(A);
		assertThat(keys(before)).containsExactly("registered");
		assertThat(before.get("registered").asBoolean()).isFalse();
		assertThat(count("select count(*) from visitor_release_note")).isZero();

		// 마지막 단계 전에 끊으면 등록되지 않는다.
		jdbc.update("update run_step set gap_ms = 60000 where run_id = ? and seq = 2", RUN);
		try (Socket socket = new Socket("localhost", port)) {
			OutputStream out = socket.getOutputStream();
			out.write(("GET /api/v1/runs/" + RUN + "/events?visitorId=" + A + " HTTP/1.1\r\n"
					+ "Host: localhost\r\nAccept: text/event-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
			out.flush();
			BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
			String line;
			while ((line = in.readLine()) != null && !line.startsWith("event:step.completed")) {
				// 첫 단계가 올 때까지 읽는다.
			}
			assertThat(line).isNotNull();
		}
		String marker = "runId=" + RUN + " outcome=DISCONNECTED";
		long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
		while (!output.getAll().contains(marker) && System.nanoTime() < deadline) {
			Thread.sleep(10);
		}
		assertThat(output.getAll()).contains(marker);
		assertThat(card(A).get("registered").asBoolean()).isFalse();
		assertThat(timelineUpdate(UPD, A).get("releaseNoteRegistered").asBoolean()).isFalse();

		jdbc.update("update run_step set gap_ms = 0 where run_id = ?", RUN);
		stream(RUN, A);
		assertThat(card(A).get("registered").asBoolean()).isTrue();
		assertThat(card(B).get("registered").asBoolean()).isFalse();
	}

	@Test
	void fr37_resetDuringRegisterStreamDoesNotRegister() throws Exception {
		registerOk(A);

		List<SseEvent> events = streamWithResetMidway(RUN, A);

		assertThat(events.getLast().name()).isEqualTo("run.completed");
		JsonNode completed = events.getLast().data();
		assertThat(keys(completed)).isEqualTo(Set.of("runId", "applied", "prepCardId"));
		assertThat(completed.get("applied").asBoolean()).isFalse();
		assertThat(count("select count(*) from visitor_release_note where visitor_id = ?", A)).isZero();
		assertThat(card(A).get("registered").asBoolean()).isFalse();
		assertThat(timelineUpdate(UPD, A).get("releaseNoteRegistered").asBoolean()).isFalse();
	}

	@Test
	void registerOnNonPlannedUpdateIs400() throws Exception {
		expectError(register(DevFixture.UPD_3_1_0, A), 400, "INVALID_REQUEST");
		expectError(register(DevFixture.UPD_2_99_0, A), 400, "INVALID_REQUEST");
		expectError(register("UPD-nope", A), 404, "NOT_FOUND");
		assertThat(count("select count(*) from visitor_release_note")).isZero();
	}

	@Test
	void prepCardRunCompletedCarriesPrepCardId() throws Exception {
		JsonNode reg = registerOk(A);
		List<SseEvent> events = stream(reg.get("runId").asString(), A);
		assertThat(events.stream().map(SseEvent::name).toList()).containsExactly("run.started", "step.completed",
				"step.completed", "step.completed", "step.completed", "run.completed");
		JsonNode started = events.getFirst().data();
		assertThat(started.get("kind").asString()).isEqualTo("PREP_CARD");
		assertThat(started.get("steps").toString())
				.isEqualTo("[\"READ_NOTE\",\"FIND_ISSUES\",\"PICK_BASIS\",\"BUILD_CARD\"]");
		JsonNode completed = events.getLast().data();
		assertThat(keys(completed)).isEqualTo(Set.of("runId", "applied", "prepCardId"));
		assertThat(completed.get("runId").asString()).isEqualTo(RUN);
		assertThat(completed.get("applied").asBoolean()).isTrue();
		assertThat(completed.get("prepCardId").asString()).isEqualTo(CARD);
		// 재생은 승인 기록을 만들지 않는다(NFR-06).
		assertThat(count("select count(*) from approval_record")).isZero();
	}

	@Test
	void timelineRegisteredAndPrepCardStatusAfterRegister() throws Exception {
		JsonNode before = timelineUpdate(UPD, A);
		assertThat(before.get("releaseNoteRegistered").asBoolean()).isFalse();
		assertThat(before.get("prepCardStatus").isNull()).isTrue();
		assertThat(timelineUpdate(DevFixture.UPD_3_1_0, A).get("prepCardStatus").isNull()).isTrue();

		registerAndStream(A);
		JsonNode after = timelineUpdate(UPD, A);
		assertThat(after.get("releaseNoteRegistered").asBoolean()).isTrue();
		assertThat(after.get("prepCardStatus").asString()).isEqualTo("IN_PROGRESS");

		assertThat(approveAll(CARD, A).getStatus()).isEqualTo(200);
		assertThat(timelineUpdate(UPD, A).get("prepCardStatus").asString()).isEqualTo("READY");

		JsonNode other = timelineUpdate(UPD, B);
		assertThat(other.get("releaseNoteRegistered").asBoolean()).isFalse();
		assertThat(other.get("prepCardStatus").isNull()).isTrue();
	}

	// ---------------------------------------------------------------- 조회 모양 (FR-10)

	@Test
	void prepCardMatchesApiShape() throws Exception {
		registerAndStream(A);
		JsonNode card = card(A);
		assertThat(keys(card)).isEqualTo(CARD_KEYS);
		assertThat(card.get("registered").asBoolean()).isTrue();
		assertThat(card.get("id").asString()).isEqualTo(CARD);
		assertThat(card.get("updateId").asString()).isEqualTo(UPD);
		assertThat(card.get("updateLabel").asString()).isEqualTo("3.3.0 (예정)");
		assertThat(card.get("status").asString()).isEqualTo("IN_PROGRESS");
		assertThat(card.get("basisAt").asString()).isEqualTo("2026-12-03T03:00:00Z");
		assertThat(card.get("synthetic").asBoolean()).isTrue();
		assertThat(card.get("items")).hasSize(2);

		JsonNode past = card.get("items").get(0);
		assertThat(keys(past)).isEqualTo(ITEM_KEYS);
		assertThat(past.get("id").asString()).isEqualTo(ITEM1);
		assertThat(past.get("seq").asInt()).isEqualTo(1);
		assertThat(past.get("status").asString()).isEqualTo("PENDING");
		assertThat(keys(past.get("changeItem"))).isEqualTo(Set.of("id", "kind", "title", "description", "synthetic"));
		assertThat(past.get("changeItem").get("id").asString()).isEqualTo("CHG-livly-3.3.0-01");
		assertThat(past.get("changeItem").get("kind").asString()).isEqualTo("EVENT");
		assertThat(past.get("basisType").asString()).isEqualTo("PAST_ISSUE");
		assertThat(past.get("basisReason").asString()).isEqualTo("개발용 근거 이유");
		JsonNode observed = past.get("observed");
		assertThat(keys(observed)).isEqualTo(OBSERVED_KEYS);
		assertThat(keys(observed.get("issue"))).isEqualTo(Set.of("id", "title"));
		assertThat(observed.get("issue").get("id").asString()).isEqualTo(DevFixture.ISS_001);
		int reviews = observed.get("channelCounts").get("review").asInt();
		assertThat(reviews).isPositive();
		assertThat(observed.get("evidenceLabel").asString()).isEqualTo("실제 리뷰 " + reviews + "건");
		assertThat(keys(observed.get("baseUpdate"))).isEqualTo(Set.of("id", "label", "baseDate", "baseDateEstimated"));
		assertThat(observed.get("baseUpdate").get("id").asString()).isEqualTo(DevFixture.UPD_3_1_0);
		assertThat(observed.get("counts")).isNotEmpty();
		assertThat(observed.get("counts").get(0).get("market").asString()).isEqualTo("JP");
		assertThat(keys(observed.get("counts").get(0)))
				.isEqualTo(Set.of("market", "before", "after", "verdict", "outOfRangeReason"));
		assertThat(observed.get("currentCounts")).isEqualTo(observed.get("counts"));
		assertThat(observed.get("currentChannelCounts")).isEqualTo(observed.get("channelCounts"));
		assertThat(keys(past.get("linkedChange")))
				.isEqualTo(Set.of("id", "kind", "title", "updateLabel", "synthetic"));
		assertThat(past.get("linkedChange").get("id").asString()).isEqualTo("CHG-livly-3.1.0-01");
		assertThat(past.get("linkedChange").get("updateLabel").asString()).isEqualTo("3.1.0");
		assertThat(past.get("clauses").isArray()).isTrue();
		assertThat(keys(past.get("editable"))).isEqualTo(EDITABLE_KEYS);
		assertThat(past.get("editable").get("expectedInquiries").get(0).asString()).isEqualTo("예상 문의 1");
		assertThat(past.get("approval").isNull()).isTrue();

		JsonNode none = card.get("items").get(1);
		assertThat(keys(none)).isEqualTo(ITEM_KEYS);
		assertThat(none.get("basisType").asString()).isEqualTo("NONE");
		assertThat(none.get("basisReason").isNull()).isTrue();
		assertThat(none.get("observed").isNull()).isTrue();
		assertThat(none.get("linkedChange").isNull()).isTrue();
		assertThat(none.get("clauses")).isEmpty();
	}

	@Test
	void fr10_cardCountsUnchangedAfterVisitorMove() throws Exception {
		registerAndStream(A);
		JsonNode before = item(card(A), ITEM1).get("observed");
		mvc.perform(post("/api/v1/posts/" + DevFixture.MOVABLE_REVIEW + "/move").header("X-Visitor-Id", A)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"target\":\"ISSUE\",\"issueId\":\"" + DevFixture.ISS_002 + "\"}"))
				.andReturn();
		assertThat(count("select count(*) from visitor_post_move where visitor_id = ?", A)).isEqualTo(1);
		JsonNode after = item(card(A), ITEM1).get("observed");
		assertThat(after.get("counts")).isEqualTo(before.get("counts"));
		assertThat(after.get("channelCounts")).isEqualTo(before.get("channelCounts"));
		assertThat(after.get("baseUpdate")).isEqualTo(before.get("baseUpdate"));
		assertThat(after.get("evidenceLabel")).isEqualTo(before.get("evidenceLabel"));
	}

	@Test
	void currentCountsFollowVisitorMoveWithFixedBaseUpdate() throws Exception {
		registerAndStream(A);
		registerAndStream(B);
		JsonNode before = item(card(A), ITEM1).get("observed");
		int afterRelated = before.get("currentCounts").get(0).get("after").get("related").asInt();
		int reviews = before.get("currentChannelCounts").get("review").asInt();
		mvc.perform(post("/api/v1/posts/" + DevFixture.MOVABLE_REVIEW + "/move").header("X-Visitor-Id", A)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"target\":\"ISSUE\",\"issueId\":\"" + DevFixture.ISS_002 + "\"}"))
				.andReturn();
		JsonNode after = item(card(A), ITEM1).get("observed");
		JsonNode jp = after.get("currentCounts").get(0);
		assertThat(jp.get("market").asString()).isEqualTo("JP");
		assertThat(jp.get("after").get("related").asInt()).isEqualTo(afterRelated - 1);
		assertThat(jp.get("after").get("total").asInt())
				.isEqualTo(before.get("currentCounts").get(0).get("after").get("total").asInt());
		assertThat(jp.get("after").get("from")).isEqualTo(before.get("counts").get(0).get("after").get("from"));
		assertThat(after.get("currentChannelCounts").get("review").asInt()).isEqualTo(reviews - 1);
		assertThat(after.get("baseUpdate").get("id").asString()).isEqualTo(DevFixture.UPD_3_1_0);
		// 다른 방문자는 그대로.
		assertThat(item(card(B), ITEM1).get("observed").get("currentCounts")).isEqualTo(before.get("currentCounts"));
	}

	// ---------------------------------------------------------------- 카드 상태 (FR-11)

	@Test
	void fr11_oneApprovedOnePendingIsNotReady() throws Exception {
		registerAndStream(A);
		JsonNode res = decideOk(ITEM1, A, approve());
		assertThat(res.get("cardStatus").asString()).isEqualTo("IN_PROGRESS");
		assertThat(cardStatus(A)).isEqualTo("IN_PROGRESS");
	}

	@Test
	void fr11_twoApprovedIsReady() throws Exception {
		registerAndStream(A);
		decideOk(ITEM1, A, approve());
		JsonNode res = decideOk(ITEM2, A, approve());
		assertThat(res.get("cardStatus").asString()).isEqualTo("READY");
		assertThat(cardStatus(A)).isEqualTo("READY");
		registerAndStream(B);
		assertThat(cardStatus(B)).isEqualTo("IN_PROGRESS");
	}

	@Test
	void fr11_oneApprovedOneRejectedIsReady() throws Exception {
		registerAndStream(A);
		decideOk(ITEM1, A, reject());
		JsonNode res = decideOk(ITEM2, A, approve());
		assertThat(res.get("cardStatus").asString()).isEqualTo("READY");
		assertThat(cardStatus(A)).isEqualTo("READY");
	}

	@Test
	void fr11_twoRejectedIsRejected() throws Exception {
		registerAndStream(A);
		decideOk(ITEM1, A, reject());
		JsonNode res = decideOk(ITEM2, A, reject());
		assertThat(res.get("cardStatus").asString()).isEqualTo("REJECTED");
		assertThat(cardStatus(A)).isEqualTo("REJECTED");
	}

	@Test
	void fr11_singleItemApprovedIsReady() throws Exception {
		jdbc.update("delete from prep_card_item where id = ?", ITEM2);
		registerAndStream(A);
		assertThat(cardStatus(A)).isEqualTo("IN_PROGRESS");
		JsonNode res = decideOk(ITEM1, A, approve());
		assertThat(res.get("cardStatus").asString()).isEqualTo("READY");
	}

	@Test
	void fr11_rejectedItemHasNoReadyLabels() throws Exception {
		registerAndStream(A);
		JsonNode rejected = decideOk(ITEM2, A, reject()).get("item");
		assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
		JsonNode labels = rejected.get("approval").get("recordLabels");
		assertThat(labels.toString()).doesNotContain("준비됨").doesNotContain("요청 기록됨");

		JsonNode approved = decideOk(ITEM1, A, approve()).get("item");
		assertThat(approved.get("approval").get("recordLabels").toString())
				.isEqualTo("[\"준비됨\",\"요청 기록됨\"]");
	}

	// ---------------------------------------------------------------- 항목 결정

	@Test
	void itemDecisionBeforeRegisterIs409() throws Exception {
		registerOk(A); // runId만 받고 스트림을 듣지 않았다.
		expectError(decide(ITEM1, A, approve()), 409, "NOT_REGISTERED");
		expectError(decide(ITEM1, B, approve()), 409, "NOT_REGISTERED");
		expectError(decide("PCI-nope", A, approve()), 404, "NOT_FOUND");
		assertThat(count("select count(*) from approval_record")).isZero();
	}

	@Test
	void approveAllBeforeRegisterIs409() throws Exception {
		expectError(approveAll(CARD, A), 409, "NOT_REGISTERED");
		expectError(approveAll("PRC-nope", A), 404, "NOT_FOUND");
		assertThat(count("select count(*) from approval_record")).isZero();
	}

	@Test
	void approveAllApprovesOnlyPendingItemsUnedited() throws Exception {
		registerAndStream(A);
		decideOk(ITEM2, A, reject());
		MockHttpServletResponse res = approveAll(CARD, A);
		assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
		JsonNode card = JSON.readTree(res.getContentAsString());
		assertThat(keys(card)).isEqualTo(CARD_KEYS);
		assertThat(item(card, ITEM1).get("status").asString()).isEqualTo("APPROVED");
		assertThat(item(card, ITEM1).get("approval").get("edited").asBoolean()).isFalse();
		assertThat(item(card, ITEM2).get("status").asString()).isEqualTo("REJECTED");
		assertThat(card.get("status").asString()).isEqualTo("READY");
		assertThat(count("select count(*) from approval_record where visitor_id = ? and target_type = 'PREP_ITEM'", A))
				.isEqualTo(2);
	}

	@Test
	void itemApprovedTwiceIs409AlreadyDecided() throws Exception {
		registerAndStream(A);
		decideOk(ITEM1, A, approve());
		expectError(decide(ITEM1, A, approve()), 409, "ALREADY_DECIDED");
		expectError(decide(ITEM1, A, reject()), 409, "ALREADY_DECIDED");
		assertThat(count("select count(*) from approval_record where visitor_id = ?", A)).isEqualTo(1);
	}

	@Test
	void rejectedItemCanBeApprovedLater() throws Exception {
		registerAndStream(A);
		decideOk(ITEM1, A, reject());
		JsonNode res = decideOk(ITEM1, A,
				"{\"action\":\"APPROVE\",\"editable\":{\"watchItem\":\"고친 감시 항목\"}}");
		assertThat(res.get("item").get("status").asString()).isEqualTo("APPROVED");
		assertThat(res.get("item").get("editable").get("watchItem").asString()).isEqualTo("고친 감시 항목");
		assertThat(res.get("item").get("approval").get("edited").asBoolean()).isTrue();
		assertThat(count("select count(*) from approval_record where visitor_id = ? and superseded = true", A))
				.isEqualTo(1);
		assertThat(count("select count(*) from approval_record where visitor_id = ? and superseded = false", A))
				.isEqualTo(1);
		// 새로 불러도 고친 칸이 남아 있다.
		assertThat(item(card(A), ITEM1).get("editable").get("watchItem").asString()).isEqualTo("고친 감시 항목");
	}

	@Test
	void itemUnknownEditableKeyIs400LockedField() throws Exception {
		registerAndStream(A);
		expectError(decide(ITEM1, A, "{\"action\":\"APPROVE\",\"editable\":{\"basisReason\":\"x\"}}"), 400,
				"LOCKED_FIELD");
		expectError(decide(ITEM1, A, "{\"action\":\"APPROVE\",\"editable\":{\"nope\":\"x\"}}"), 400, "LOCKED_FIELD");
		expectError(decide(ITEM1, A, "{\"action\":\"APPROVE\",\"editable\":{\"expectedInquiries\":\"x\"}}"), 400,
				"INVALID_REQUEST");
		expectError(decide(ITEM1, A, "{\"editable\":{}}"), 400, "INVALID_REQUEST");
		assertThat(count("select count(*) from approval_record")).isZero();
	}

	@Test
	void itemRejectWithoutReasonIs400() throws Exception {
		registerAndStream(A);
		expectError(decide(ITEM1, A, "{\"action\":\"REJECT\",\"editable\":{}}"), 400, "REJECT_REASON_REQUIRED");
		expectError(decide(ITEM1, A, "{\"action\":\"REJECT\",\"rejectReasonCode\":\"OTHER\",\"rejectReasonText\":\" \"}"),
				400, "REJECT_REASON_REQUIRED");
		JsonNode ok = decideOk(ITEM1, A,
				"{\"action\":\"REJECT\",\"rejectReasonCode\":\"OTHER\",\"rejectReasonText\":\"다른 이유\"}");
		assertThat(ok.get("item").get("approval").get("rejectReasonCode").asString()).isEqualTo("OTHER");
		assertThat(ok.get("item").get("approval").get("rejectReasonText").asString()).isEqualTo("다른 이유");
	}

	@Test
	void itemDecisionResponseMatchesApiShape() throws Exception {
		registerAndStream(A);
		JsonNode res = decideOk(ITEM1, A,
				"{\"action\":\"APPROVE\",\"editable\":{\"expectedInquiries\":[\"고친 문의\"]},\"rejectReasonCode\":null,\"rejectReasonText\":null}");
		assertThat(keys(res)).isEqualTo(Set.of("item", "cardStatus"));
		JsonNode item = res.get("item");
		assertThat(keys(item)).isEqualTo(ITEM_KEYS);
		assertThat(item.get("status").asString()).isEqualTo("APPROVED");
		assertThat(item.get("editable").get("expectedInquiries").toString()).isEqualTo("[\"고친 문의\"]");
		JsonNode approval = item.get("approval");
		assertThat(keys(approval)).isEqualTo(APPROVAL_KEYS);
		assertThat(approval.get("action").asString()).isEqualTo("APPROVE");
		assertThat(approval.get("edited").asBoolean()).isTrue();
		assertThat(approval.get("decidedAt").asString()).endsWith("Z");
		assertThat(keys(approval.get("body"))).isEqualTo(Set.of("editable", "locked"));
		assertThat(approval.get("body").get("editable").get("expectedInquiries").toString())
				.isEqualTo("[\"고친 문의\"]");
		assertThat(approval.get("rejectReasonCode").isNull()).isTrue();
		assertThat(approval.get("rejectReasonText").isNull()).isTrue();
		// 기록: PREP_ITEM, counts_version 없음, counts_snapshot은 항목의 basis_counts 복사본.
		assertThat(count("""
				select count(*) from approval_record where visitor_id = ? and target_type = 'PREP_ITEM'
				  and prep_card_item_id = ? and counts_version is null and counts_snapshot is not null""", A, ITEM1))
				.isEqualTo(1);
		// 사람 승인 전에는 카드가 준비됨이 아니다(NFR-06).
		assertThat(res.get("cardStatus").asString()).isEqualTo("IN_PROGRESS");
	}

	// ---------------------------------------------------------------- NFR-11

	@Test
	void publicPrepCardApiMakesZeroPortCalls() throws Exception {
		registerAndStream(A);
		card(A);
		decideOk(ITEM1, A, approve());
		approveAll(CARD, A);
		timelineUpdate(UPD, A);
		assertThat(((ForbiddenLlmAdapter) llm).callCount()).isZero();
		assertThat(((ForbiddenRagAdapter) rag).callCount()).isZero();
	}

	@Test
	void tooLongTextReturns400InvalidRequestAndStoresNothing() throws Exception {
		registerAndStream(A);
		ObjectNode longReason = JSON.createObjectNode().put("action", "REJECT").put("rejectReasonCode", "OTHER")
				.put("rejectReasonText", "가".repeat(501));
		expectError(decide(ITEM1, A, longReason.toString()), 400, "INVALID_REQUEST");
		ObjectNode longText = JSON.createObjectNode().put("action", "APPROVE");
		longText.putObject("editable").put("watchItem", "가".repeat(4001));
		expectError(decide(ITEM1, A, longText.toString()), 400, "INVALID_REQUEST");
		ObjectNode longListItem = JSON.createObjectNode().put("action", "APPROVE");
		longListItem.putObject("editable").putArray("expectedInquiries").add("짧은 문의").add("가".repeat(4001));
		expectError(decide(ITEM1, A, longListItem.toString()), 400, "INVALID_REQUEST");
		assertThat(count("select count(*) from approval_record")).isZero();

		ObjectNode ok = JSON.createObjectNode().put("action", "APPROVE");
		ok.putObject("editable").put("watchItem", "가".repeat(4000)).putArray("expectedInquiries").add("가".repeat(4000));
		decideOk(ITEM1, A, ok.toString());
	}
}
