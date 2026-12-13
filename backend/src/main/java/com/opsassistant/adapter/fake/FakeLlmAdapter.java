package com.opsassistant.adapter.fake;

import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** 개발 프로필용. 호출 종류마다 모양이 맞는 고정 JSON을 돌려준다. */
public class FakeLlmAdapter implements LlmPort {

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private static final Map<CallType, String> REPLIES = Map.of(
			CallType.POST_SUMMARY, """
					{"ko":"테스트용 글 요약","ja":"テスト用の投稿要約","en":"Test post summary"}""",
			CallType.TYPE_JUDGE, """
					{"typeLabel":"BUG","bugSymptom":"HAS","symptomKo":"테스트용 증상 문장","urgency":"NORMAL","urgencyReason":"테스트용 이유"}""",
			CallType.GROUPING, """
					{"decision":"NEW","issueId":"","stage":"테스트용 단계","reason":"테스트용 이유","newIssueTitle":"테스트용 이슈"}""",
			CallType.SUMMARY, """
					{"summary":"테스트용 요약"}""",
			CallType.IMPACT, """
					{"relatedChangeItemId":"","reason":"테스트용 이유"}""",
			CallType.INFO_CHECK, """
					{"results":[{"infoKey":"APP_VERSION","status":"CONFIRMED"}]}""",
			CallType.ACTIONS, """
					{"items":[{"kind":"NEXT_STEP","text":"테스트용 다음 할 일","clauseId":"","owner":"","due":"","done":false}]}""",
			CallType.TICKET, """
					{"title":"테스트용 티켓","symptom":"테스트용 증상","reproHints":"테스트용 재현 단서","severity":"MEDIUM","severityReason":"테스트용 이유"}""",
			CallType.QUESTION, """
					{"body":"테스트용 확인 질문"}""",
			CallType.PREP_ITEM, """
					{"basisIssueId":"","basisClauseIds":[],"basisIssueReason":"","basisClauseReason":"","expectedInquiries":["테스트용 예상 문의"],"preCheckRequest":"테스트용 사전 확인 요청","answerTemplateKo":"테스트용 답변","answerTemplateJa":"テスト用の回答","answerTemplateJaKo":"테스트용 답변","watchItem":"테스트용 확인 항목"}""");

	@Override
	public LlmReply call(LlmCall call) {
		return new LlmReply(MAPPER.readTree(REPLIES.get(call.type())), 0, 0, "fake");
	}
}
