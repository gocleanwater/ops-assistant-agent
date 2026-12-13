package com.opsassistant.post;

import com.opsassistant.common.page.PageParams;
import com.opsassistant.common.page.PageResponse;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.HoldAndUngroupedCounter;
import com.opsassistant.counting.JudgmentFact;
import com.opsassistant.counting.PostSortKey;
import com.opsassistant.counting.PostSorter;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 긴급 높음(묶이지 않음) 목록 (API 1.3 GET /apps/{packageId}/ungrouped, FR-48).
 * 타임라인의 ungroupedHighCounts와 같은 HoldAndUngroupedCounter를 쓰므로 total이 항상 맞는다.
 * 정렬은 보류함과 같다.
 */
@Service
public class UngroupedService {

	private final FixedSnapshotProvider snapshots;
	private final VisibleStateService visibleStates;
	private final PostViewAssembler postViews;
	private final OpsProperties props;

	public UngroupedService(FixedSnapshotProvider snapshots, VisibleStateService visibleStates,
			PostViewAssembler postViews, OpsProperties props) {
		this.snapshots = snapshots;
		this.visibleStates = visibleStates;
		this.postViews = postViews;
		this.props = props;
	}

	@Transactional(readOnly = true)
	public PageResponse<PostDto> ungrouped(String packageId, String visitorId, String page, String size) {
		PageParams params = PageParams.of(page, size, props.postPageSize());
		FixedSnapshot snapshot = snapshots.get(packageId); // 없는 앱이면 404 NOT_FOUND
		VisibleState state = visibleStates.forVisitor(packageId, visitorId);
		List<String> sortedIds = HoldAndUngroupedCounter.ungroupedHighPosts(state, snapshot).stream()
				.map(p -> {
					JudgmentFact j = snapshot.judgments().get(p.id());
					return new PostSortKey(p.id(), j == null ? null : j.urgency(), p.postedOn());
				})
				.sorted(PostSorter.BY_URGENCY_DATE_ID)
				.map(PostSortKey::postId)
				.toList();
		PageResponse<String> pageOfIds = PageResponse.slice(sortedIds, params);
		return new PageResponse<>(postViews.views(pageOfIds.items(), state), pageOfIds.page(), pageOfIds.size(),
				pageOfIds.total());
	}
}
