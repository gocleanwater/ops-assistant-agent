package com.opsassistant.support;

import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/**
 * 테스트가 대본을 주는 가짜 Claude. 대본에 없는 호출은 AssertionError.
 * 다만 글 요약(POST_SUMMARY, 시드 처리 ⑦)은 process가 판정이 있는 글마다 부르므로, 대본이 없으면 기본 요약을 돌려준다
 * (호출 기록에는 남는다). 요약 응답을 따로 보려는 테스트는 POST_SUMMARY 대본을 넣는다.
 */
public class ScriptedLlm implements LlmPort {

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	/** 대본이 없을 때의 글 요약 응답. */
	public static final String DEFAULT_POST_SUMMARY = """
			{"ko":"대본 기본 요약","ja":"台本の既定要約","en":"Scripted default summary"}""";

	private final Map<CallType, Deque<Object>> queues = new EnumMap<>(CallType.class);
	private final List<LlmCall> calls = Collections.synchronizedList(new ArrayList<>());
	private RuntimeException alwaysFail;
	private int inputTokens = 100;
	private int outputTokens = 20;

	public synchronized void enqueue(CallType type, String json) {
		queues.computeIfAbsent(type, k -> new ArrayDeque<>()).add(json);
	}

	public synchronized void enqueueFailure(CallType type, RuntimeException failure) {
		queues.computeIfAbsent(type, k -> new ArrayDeque<>()).add(failure);
	}

	public synchronized void alwaysFail(RuntimeException failure) {
		this.alwaysFail = failure;
	}

	public synchronized void tokens(int inputTokens, int outputTokens) {
		this.inputTokens = inputTokens;
		this.outputTokens = outputTokens;
	}

	@Override
	public synchronized LlmReply call(LlmCall call) {
		calls.add(call);
		if (alwaysFail != null) {
			throw alwaysFail;
		}
		Deque<Object> queue = queues.get(call.type());
		if ((queue == null || queue.isEmpty()) && call.type() == CallType.POST_SUMMARY) {
			return new LlmReply(MAPPER.readTree(DEFAULT_POST_SUMMARY), inputTokens, outputTokens, "scripted");
		}
		if (queue == null || queue.isEmpty()) {
			throw new AssertionError("대본에 없는 호출: " + call.type());
		}
		Object next = queue.poll();
		if (next instanceof RuntimeException failure) {
			throw failure;
		}
		return new LlmReply(MAPPER.readTree((String) next), inputTokens, outputTokens, "scripted");
	}

	public List<LlmCall> calls() {
		synchronized (calls) {
			return List.copyOf(calls);
		}
	}

	public List<LlmCall> calls(CallType type) {
		return calls().stream().filter(c -> c.type() == type).toList();
	}

	public int callCount() {
		return calls.size();
	}
}
