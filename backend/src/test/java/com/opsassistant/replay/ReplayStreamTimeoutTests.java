package com.opsassistant.replay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.devdata.DevFixture;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 재생 스트림 시간 제한(ops.replay-stream-timeout-ms, API 1.6). 단계 간격(1.5초 × 5단계)보다 훨씬 짧은 300ms로 두어, 스트림이 끝나기 전에
 * 시간이 지나게 한다. 시간이 지난 스트림은 끊긴 것으로 기록되고 반영되지 않는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {"ops.replay-gap-max-ms=1500", "ops.replay-stream-timeout-ms=300"})
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, TestData.class})
@ExtendWith(OutputCaptureExtension.class)
class ReplayStreamTimeoutTests {

	static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	static final String RUN = "RUN-post-" + DevFixture.Q_021;
	static final String[] STEPS = {"TYPE", "CANDIDATES", "GROUPING", "ISSUE_UPDATE", "IMPACT"};

	@LocalServerPort
	int port;
	@Autowired
	MockMvc mvc;
	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;

	@Test
	void timedOutStreamIsReportedDisconnectedAndNothingIsApplied(CapturedOutput output) throws Exception {
		testData.reset();
		jdbc.update("delete from run_step where run_id = ?", RUN);
		jdbc.update("delete from run where id = ?", RUN);
		jdbc.update("""
				insert into run (id, kind, post_id, prep_card_id, model, executed_at, input_tokens, output_tokens)
				values (?, 'POST', ?, null, 'claude-opus-5-5', now(), 10, 20)""", RUN, DevFixture.Q_021);
		for (int i = 0; i < STEPS.length; i++) {
			jdbc.update("insert into run_step (run_id, seq, step, status, summary, gap_ms) values (?, ?, ?, 'DONE', '요약', 60000)",
					RUN, i + 1, STEPS[i]);
		}
		mvc.perform(post("/api/v1/pending-posts/" + DevFixture.Q_021 + "/play").header("X-Visitor-Id", A))
				.andExpect(status().isOk());

		HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
		HttpResponse<String> res = http.send(HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/api/v1/runs/" + RUN + "/events?visitorId=" + A))
				.header("Accept", "text/event-stream").timeout(Duration.ofSeconds(20)).GET().build(),
				HttpResponse.BodyHandlers.ofString());

		// 시간이 지나 서버가 스트림을 닫았다. 끝까지 가지 못했으므로 run.completed는 없다.
		assertThat(res.body()).contains("event:run.started").doesNotContain("event:run.completed");
		String marker = "runId=" + RUN + " outcome=DISCONNECTED";
		long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
		while (!output.getAll().contains(marker) && System.nanoTime() < deadline) {
			Thread.sleep(10);
		}
		assertThat(output.getAll()).contains(marker);
		assertThat(jdbc.queryForObject("select count(*) from visitor_replay where visitor_id = ?", Integer.class, A))
				.isZero();
	}
}
