package com.opsassistant.post;

import com.opsassistant.common.page.PageParams;
import com.opsassistant.common.page.PageResponse;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.HoldAndUngroupedCounter;
import com.opsassistant.counting.JudgmentFact;
import com.opsassistant.counting.PostFact;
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
		return list(packageId, visitorId, page, size, true);
	}

	/** 묶지 않은 글 전부(긴급도 무관). 방문자가 "그 외로 닫기" 한 글도 포함한다. */
	@Transactional(readOnly = true)
	public PageResponse<PostDto> notGrouped(String packageId, String visitorId, String page, String size) {
		return list(packageId, visitorId, page, size, false);
	}

	private PageResponse<PostDto> list(String packageId, String visitorId, String page, String size,
			boolean highOnly) {
		PageParams params = PageParams.of(page, size, props.postPageSize());
		FixedSnapshot snapshot = snapshots.get(packageId); // 없는 앱이면 404 NOT_FOUND
		VisibleState state = visibleStates.forVisitor(packageId, visitorId);
		List<PostFact> posts = highOnly ? HoldAndUngroupedCounter.ungroupedHighPosts(state, snapshot)
				: state.notGroupedPosts();
		List<String> sortedIds = posts.stream()
				.map(p -> {
					JudgmentFact j = state.judgment(snapshot, p.id());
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
