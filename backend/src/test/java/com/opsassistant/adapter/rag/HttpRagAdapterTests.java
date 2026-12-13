package com.opsassistant.adapter.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.support.LocalHttpServer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 04-api.md 2부. 로컬 HTTP 서버로만 확인한다. */
class HttpRagAdapterTests {

	static final String TOKEN = "rag-token-not-real";

	final JsonMapper mapper = JsonMapper.builder().build();
	final LocalHttpServer server = new LocalHttpServer();

	@AfterEach
	void tearDown() {
		server.close();
	}

	HttpRagAdapter adapter(Duration timeout) {
		return new HttpRagAdapter(server.baseUrl(), TOKEN, timeout);
	}

	@Test
	void ragAdapterSendsTokenAndSnakeCase() {
		server.enqueue(200, """
				{"results":[{"post_id":"R-00412","score":0.83,"extra":"ignored"},{"post_id":"Q-002","score":0.5}],"took_ms":3}""");
		server.enqueue(200, """
				{"results":[{"clause_id":"bug-report#M-01","score":0.71}]}""");
		HttpRagAdapter rag = adapter(Duration.ofSeconds(5));

		List<PostHit> posts = rag.searchPosts("GLL 들어가면 튕겨요", "jp.cocone.livly", 8, List.of("Q-021"));
		List<ClauseHit> clauses = rag.searchManual("유료 구역 오류", 6);

		assertThat(posts).containsExactly(new PostHit("R-00412", 0.83), new PostHit("Q-002", 0.5));
		assertThat(clauses).containsExactly(new ClauseHit("bug-report#M-01", 0.71));

		List<LocalHttpServer.Recorded> reqs = server.requests();
		assertThat(reqs).hasSize(2);
		LocalHttpServer.Recorded p = reqs.get(0);
		assertThat(p.method()).isEqualTo("POST");
		assertThat(p.path()).isEqualTo("/rag/v1/search/posts");
		assertThat(p.header("X-Internal-Token")).isEqualTo(TOKEN);
		assertThat(p.header("Content-Type")).startsWith("application/json");
		JsonNode pb = mapper.readTree(p.body());
		assertThat(pb.get("text").asString()).isEqualTo("GLL 들어가면 튕겨요");
		assertThat(pb.get("package_id").asString()).isEqualTo("jp.cocone.livly");
		assertThat(pb.get("top_k").asInt()).isEqualTo(8);
		assertThat(pb.get("exclude_post_ids").get(0).asString()).isEqualTo("Q-021");
		assertThat(pb.has("packageId")).isFalse();

		LocalHttpServer.Recorded m = reqs.get(1);
		assertThat(m.path()).isEqualTo("/rag/v1/search/manual");
		assertThat(m.header("X-Internal-Token")).isEqualTo(TOKEN);
		JsonNode mb = mapper.readTree(m.body());
		assertThat(mb.get("query").asString()).isEqualTo("유료 구역 오류");
		assertThat(mb.get("top_k").asInt()).isEqualTo(6);
	}

	/** uvicorn(httptools)은 본문이 있는 POST에 h2c 업그레이드 헤더가 붙으면 400을 돌려준다. HTTP/1.1로 고정됐는지 확인한다. */
	@Test
	void ragAdapterDoesNotSendH2cUpgradeHeaders() {
		server.enqueue(200, "{\"results\":[]}");
		server.enqueue(200, "{\"results\":[]}");
		HttpRagAdapter rag = adapter(Duration.ofSeconds(5));

		rag.searchPosts("t", "p", 8, null);
		rag.searchManual("q", 6);

		List<LocalHttpServer.Recorded> reqs = server.requests();
		assertThat(reqs).hasSize(2);
		for (LocalHttpServer.Recorded req : reqs) {
			assertThat(req.header("Upgrade")).as("Upgrade 헤더").isNull();
			assertThat(req.header("HTTP2-Settings")).as("HTTP2-Settings 헤더").isNull();
			assertThat(String.valueOf(req.header("Connection"))).as("Connection 헤더").doesNotContain("Upgrade");
		}
	}

	@Test
	void ragAdapterOmitsExcludeWhenNullAndAcceptsEmptyResults() {
		server.enqueue(200, "{\"results\":[]}");
		assertThat(adapter(Duration.ofSeconds(5)).searchPosts("t", "p", 8, null)).isEmpty();
		assertThat(mapper.readTree(server.requests().get(0).body()).has("exclude_post_ids")).isFalse();
	}

	@Test
	void ragAdapter401And503BecomePortCallException() {
		server.enqueue(401, "{\"detail\":\"unauthorized\"}");
		server.enqueue(503, "{\"detail\":\"index not ready\"}");
		server.enqueue(400, "{\"detail\":\"top_k out of range\"}");
		HttpRagAdapter rag = adapter(Duration.ofSeconds(5));

		assertThatThrownBy(() -> rag.searchPosts("t", "p", 8, List.of()))
				.isInstanceOf(PortCallException.class).hasMessageContaining("401")
				.satisfies(e -> assertThat(e.getMessage()).doesNotContain("unauthorized"));
		assertThatThrownBy(() -> rag.searchManual("q", 6))
				.isInstanceOf(PortCallException.class).hasMessageContaining("503")
				.satisfies(e -> assertThat(e.getMessage()).doesNotContain("index not ready"));
		assertThatThrownBy(rag::health)
				.isInstanceOf(PortCallException.class).hasMessageContaining("400");
	}

	@Test
	void ragAdapterTimeoutBecomesPortCallException() {
		server.enqueue(new LocalHttpServer.Reply(200, "{\"results\":[]}", 2000));
		assertThatThrownBy(() -> adapter(Duration.ofMillis(300)).searchManual("q", 6))
				.isInstanceOf(PortCallException.class);
	}

	@Test
	void ragAdapterBrokenJsonBecomesPortCallException() {
		server.enqueue(200, "<html>proxy error</html>");
		assertThatThrownBy(() -> adapter(Duration.ofSeconds(5)).searchManual("q", 6))
				.isInstanceOf(PortCallException.class);
	}

	@Test
	void ragAdapterParsesHealth() {
		server.enqueue(200, """
				{"status":"ok","post_count":2210,"clause_count":14,"embedding_model":"multilingual-e5",
				 "index_built_at":"2026-12-10T02:00:00Z","version":"x"}""");
		RagHealth health = adapter(Duration.ofSeconds(5)).health();
		assertThat(health).isEqualTo(new RagHealth("ok", 2210, 14, "multilingual-e5", Instant.parse("2026-12-10T02:00:00Z")));
		LocalHttpServer.Recorded req = server.requests().get(0);
		assertThat(req.method()).isEqualTo("GET");
		assertThat(req.path()).isEqualTo("/rag/v1/health");
		assertThat(req.header("X-Internal-Token")).isEqualTo(TOKEN);
	}

	@Test
	void ragAdapterRequiresTokenFromEnvironment() {
		assertThatThrownBy(() -> HttpRagAdapter.fromEnvironment("http://localhost:8000", 10, Map.<String, String>of()::get))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("RAG_INTERNAL_TOKEN");
	}
}
