package com.opsassistant.counting;

import java.util.List;
import java.util.Map;

/**
 * 한 앱의 고정 데이터. 모든 방문자에게 같다. 글 본문은 담지 않는다.
 *
 * @param posts             그 앱의 모든 글(미처리 리뷰, 재생 대기 글 포함)
 * @param judgments         postId → 판정. 없으면 UNPROCESSED
 * @param initialMembership postId → issueId (issue_membership)
 * @param issues            origin FIXED와 PENDING_REPLAY만
 */
public record FixedSnapshot(String packageId, boolean appProcessed, List<PostFact> posts,
		Map<String, JudgmentFact> judgments, Map<String, String> initialMembership, List<IssueFact> issues,
		List<UpdateFact> updates, List<MarketRange> ranges, List<InfoCheckFact> infoChecks,
		List<RequiredInfoRule> requiredInfoRules) {
}
