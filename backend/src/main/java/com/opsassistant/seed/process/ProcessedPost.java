package com.opsassistant.seed.process;

import com.opsassistant.issue.Issue;
import com.opsassistant.post.PostJudgment;
import java.time.Instant;
import java.util.List;

/**
 * 다섯 단계를 계산한 결과(아직 저장하지 않음). newIssue는 NEW_ISSUE일 때만, updatedIssueId·updatedSummary는 ATTACHED일 때만.
 * 소속(issue_membership)은 judgment가 ATTACHED·NEW_ISSUE일 때 judgment.issueId로 만든다.
 */
public record ProcessedPost(String postId, Instant executedAt, String model, int inputTokens, int outputTokens,
		PostJudgment judgment, Issue newIssue, String updatedIssueId, String updatedSummary, List<StepLine> steps) {
}
