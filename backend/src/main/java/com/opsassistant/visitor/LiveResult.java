package com.opsassistant.visitor;

import com.opsassistant.common.type.BugSymptom;
import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;
import com.opsassistant.counting.JudgmentFact;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.seed.process.StepLine;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/** 방문자 한 명이 실제로 받은 판정과 재접속 시 돌려줄 단계 기록. */
public record LiveResult(Judgment judgment, List<StepLine> steps) {

	public record Judgment(String postId, TypeLabel typeLabel, BugSymptom bugSymptom, String symptomKo,
			Urgency urgency, String urgencyReason, String stage, PostResult result, HoldReason holdReason,
			String issueId, String reason, String issueSummaryAfter) {

		public static Judgment from(PostJudgment j) {
			return new Judgment(j.getPostId(), j.getTypeLabel(), j.getBugSymptom(), j.getSymptomKo(), j.getUrgency(),
					j.getUrgencyReason(), j.getStage(), j.getResult(), j.getHoldReason(), j.getIssueId(),
					j.getReason(), j.getIssueSummaryAfter());
		}

		public static Judgment effective(Judgment live, PostJudgment fixed) {
			return live != null || fixed == null ? live : from(fixed);
		}

		public JudgmentFact fact() {
			return new JudgmentFact(postId, result, holdReason, issueId, typeLabel, urgency);
		}
	}

	@Converter
	public static class JsonConverter implements AttributeConverter<LiveResult, String> {
		private static final JsonMapper MAPPER = JsonMapper.builder().build();

		@Override
		public String convertToDatabaseColumn(LiveResult value) {
			return value == null ? null : MAPPER.writeValueAsString(value);
		}

		@Override
		public LiveResult convertToEntityAttribute(String value) {
			return value == null ? null : MAPPER.readValue(value, LiveResult.class);
		}
	}
}
