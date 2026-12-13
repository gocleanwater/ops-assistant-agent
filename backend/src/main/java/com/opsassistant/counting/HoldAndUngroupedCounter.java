package com.opsassistant.counting;

import com.opsassistant.common.type.Urgency;
import java.util.List;

/** 보류 건수(FR-18)와 "긴급 높음(묶이지 않음)" 건수·목록(FR-48). 방문자에게 보이는 글 상태로 센다. */
public final class HoldAndUngroupedCounter {

	private HoldAndUngroupedCounter() {
	}

	public static ChannelCounts holdCounts(VisibleState st) {
		return ChannelCounter.of(st.holdPosts());
	}

	public static ChannelCounts ungroupedHighCounts(VisibleState st, FixedSnapshot s) {
		return ChannelCounter.of(ungroupedHighPosts(st, s));
	}

	/** 보이는 NOT_GROUPED 글 전부(긴급도 무관, 방문자가 "그 외로 닫기" 한 글 포함)의 채널별 건수. */
	public static ChannelCounts notGroupedCounts(VisibleState st) {
		return ChannelCounter.of(st.notGroupedPosts());
	}

	/** 보이는 NOT_GROUPED 글 중 판정의 긴급도가 HIGH인 글. 정렬은 하지 않는다(스냅샷 순서). */
	public static List<PostFact> ungroupedHighPosts(VisibleState st, FixedSnapshot s) {
		return st.notGroupedPosts().stream()
				.filter(p -> {
					JudgmentFact j = s.judgments().get(p.id());
					return j != null && j.urgency() == Urgency.HIGH;
				})
				.toList();
	}
}
