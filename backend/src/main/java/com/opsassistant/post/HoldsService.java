package com.opsassistant.post;

import com.opsassistant.common.page.PageParams;
import com.opsassistant.common.page.PageResponse;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.FixedSnapshot;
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
 * 보류함 (API 1.3 GET /apps/{packageId}/holds, FR-18). 그 방문자에게 HOLD로 보이는 글을
 * 긴급도 순위 → 날짜 늦은 순 → 글 ID 순으로 준다(FR-48).
 */
@Service
public class HoldsService {

	private final FixedSnapshotProvider snapshots;
	private final VisibleStateService visibleStates;
	private final PostViewAssembler postViews;
	private final OpsProperties props;

	public HoldsService(FixedSnapshotProvider snapshots, VisibleStateService visibleStates,
			PostViewAssembler postViews, OpsProperties props) {
		this.snapshots = snapshots;
		this.visibleStates = visibleStates;
		this.postViews = postViews;
		this.props = props;
	}

	@Transactional(readOnly = true)
	public PageResponse<PostDto> holds(String packageId, String visitorId, String page, String size) {
		PageParams params = PageParams.of(page, size, props.postPageSize());
		FixedSnapshot snapshot = snapshots.get(packageId); // 없는 앱이면 404 NOT_FOUND
		VisibleState state = visibleStates.forVisitor(packageId, visitorId);
		List<String> sortedIds = state.holdPosts().stream()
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
