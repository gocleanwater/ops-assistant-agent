package com.opsassistant.seed.cli;

import com.opsassistant.seed.guard.BudgetGuard;
import java.util.List;

/**
 * process 한 번의 결과. postsProcessed는 이번에 판정을 저장한 글 수, issuesProcessed는 이번에 처리한 이슈 ID,
 * pendingProcessed는 ⑤에서 처리한 재생 대기 글 ID, prepCardsCreated는 ⑥에서 만든 준비 카드 ID, summariesCreated는 ⑦에서 저장한 글 요약 수.
 * stoppedAtLimit이면 ops.seed-process-limit에 닿아 이슈 단계(④)·⑤·⑥·⑦을 돌지 않았다. usage는 이번 실행의 Claude 사용량(알 수 없으면 null).
 */
public record ProcessReport(int postsProcessed, boolean stoppedAtLimit, List<String> issuesProcessed,
		List<String> pendingProcessed, List<String> prepCardsCreated, int summariesCreated, BudgetGuard.Usage usage) {
}
