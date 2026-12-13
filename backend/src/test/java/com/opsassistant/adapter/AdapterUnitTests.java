package com.opsassistant.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.adapter.fake.FakeLlmAdapter;
import com.opsassistant.adapter.fake.FakeRagAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.support.ScriptedLlm;
import com.opsassistant.support.ScriptedRag;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AdapterUnitTests {

	private static LlmCall call(CallType type) {
		return new LlmCall(type, "sys", "user", "{}", 100);
	}

	@Test
	void forbiddenAdapterThrowsAndCounts() {
		ForbiddenLlmAdapter llm = new ForbiddenLlmAdapter();
		assertThatThrownBy(() -> llm.call(call(CallType.SUMMARY)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("공개 모드에서는 Claude를 호출할 수 없습니다");
		assertThat(llm.callCount()).isEqualTo(1);

		ForbiddenRagAdapter rag = new ForbiddenRagAdapter();
		assertThatThrownBy(() -> rag.searchPosts("t", "p", 8, List.of()))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("RAG 서버를");
		assertThatThrownBy(() -> rag.searchManual("q", 6)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(rag::health).isInstanceOf(IllegalStateException.class);
		assertThat(rag.callCount()).isEqualTo(3);
	}

	@Test
	void fakeLlmReturnsJsonForEveryCallType() {
		FakeLlmAdapter fake = new FakeLlmAdapter();
		for (CallType type : CallType.values()) {
			LlmReply reply = fake.call(call(type));
			assertThat(reply.json()).as(type.name()).isNotNull();
			assertThat(reply.json().isObject()).as(type.name()).isTrue();
			assertThat(reply.json().size()).as(type.name()).isGreaterThan(0);
			assertThat(reply.model()).isEqualTo("fake");
			assertThat(reply.inputTokens()).isZero();
			assertThat(reply.outputTokens()).isZero();
		}
		assertThat(fake.call(call(CallType.TYPE_JUDGE)).json().get("typeLabel").asString()).isEqualTo("BUG");
		assertThat(fake.call(call(CallType.GROUPING)).json().get("decision").asString()).isEqualTo("NEW");
		assertThat(fake.call(call(CallType.SUMMARY)).json().get("summary").asString()).isEqualTo("테스트용 요약");
		assertThat(fake.call(call(CallType.POST_SUMMARY)).json().propertyNames()).containsExactlyInAnyOrder("ko", "ja", "en");
	}

	@Test
	void fakeRagReturnsEmptyResults() {
		FakeRagAdapter rag = new FakeRagAdapter();
		assertThat(rag.searchPosts("t", "p", 8, List.of())).isEmpty();
		assertThat(rag.searchManual("q", 6)).isEmpty();
		RagHealth health = rag.health();
		assertThat(health.status()).isEqualTo("ok");
		assertThat(health.postCount()).isZero();
		assertThat(health.clauseCount()).isZero();
		assertThat(health.embeddingModel()).isEqualTo("fake");
	}

	@Test
	void scriptedLlmRecordsEveryInput() {
		ScriptedLlm llm = new ScriptedLlm();
		llm.enqueue(CallType.SUMMARY, "{\"summary\":\"a\"}");
		llm.enqueue(CallType.TICKET, "{\"title\":\"t\"}");
		llm.call(new LlmCall(CallType.SUMMARY, "s1", "u1", "{}", 10));
		llm.call(new LlmCall(CallType.TICKET, "s2", "u2", "{}", 20));
		assertThat(llm.callCount()).isEqualTo(2);
		assertThat(llm.calls()).extracting(LlmCall::user).containsExactly("u1", "u2");
		assertThat(llm.calls(CallType.TICKET)).hasSize(1);
		assertThat(llm.calls(CallType.TICKET).get(0).maxOutputTokens()).isEqualTo(20);
	}

	@Test
	void scriptedLlmReturnsQueuedRepliesInOrder() {
		ScriptedLlm llm = new ScriptedLlm();
		llm.enqueue(CallType.SUMMARY, "{\"summary\":\"first\"}");
		llm.enqueueFailure(CallType.SUMMARY, new IllegalStateException("boom"));
		llm.enqueue(CallType.SUMMARY, "{\"summary\":\"third\"}");
		LlmReply first = llm.call(call(CallType.SUMMARY));
		assertThat(first.json().get("summary").asString()).isEqualTo("first");
		assertThat(first.inputTokens()).isEqualTo(100);
		assertThat(first.outputTokens()).isEqualTo(20);
		assertThat(first.model()).isEqualTo("scripted");
		assertThatThrownBy(() -> llm.call(call(CallType.SUMMARY))).hasMessage("boom");
		assertThat(llm.call(call(CallType.SUMMARY)).json().get("summary").asString()).isEqualTo("third");
	}

	@Test
	void scriptedLlmFailsOnUnscriptedCall() {
		ScriptedLlm llm = new ScriptedLlm();
		assertThatThrownBy(() -> llm.call(call(CallType.IMPACT)))
				.isInstanceOf(AssertionError.class).hasMessage("대본에 없는 호출: IMPACT");
		llm.alwaysFail(new IllegalArgumentException("always"));
		assertThatThrownBy(() -> llm.call(call(CallType.SUMMARY))).hasMessage("always");
	}

	@Test
	void scriptedRagRecordsSearchArguments() {
		ScriptedRag rag = new ScriptedRag();
		assertThat(rag.searchPosts("a", "pkg", 8, List.of("x"))).isEmpty();
		rag.postsResult(List.of(new PostHit("p1", 0.9)));
		rag.manualResult(List.of(new ClauseHit("c1", 0.5)));
		rag.healthResult(new RagHealth("ok", 1, 2, "m", Instant.EPOCH));
		assertThat(rag.searchPosts("b", "pkg2", 3, List.of())).containsExactly(new PostHit("p1", 0.9));
		assertThat(rag.searchManual("q", 6)).hasSize(1);
		assertThat(rag.health().clauseCount()).isEqualTo(2);
		assertThat(rag.postSearches()).containsExactly(
				new ScriptedRag.PostSearch("a", "pkg", 8, List.of("x")),
				new ScriptedRag.PostSearch("b", "pkg2", 3, List.of()));
		assertThat(rag.callCount()).isEqualTo(4);
		rag.failWith(new IllegalStateException("down"));
		assertThatThrownBy(() -> rag.searchManual("q", 1)).hasMessage("down");
	}
}
