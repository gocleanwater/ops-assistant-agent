package com.opsassistant.seed.prompt;

import java.util.List;

/** 묶기 판단의 후보 이슈. representativeExcerpts는 대표 글 본문 앞부분. */
public record CandidateIssue(String issueId, String title, String summary, List<String> representativeExcerpts,
		boolean fromSimilarPost) {
}
