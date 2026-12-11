package com.opsassistant.issue;

import com.opsassistant.common.page.PageResponse;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.counting.IssueFact;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.issue.dto.IssueDetailResponse;
import com.opsassistant.post.PostDto;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.visitor.VisitorId;
import java.util.Comparator;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 이슈 API (API 1.3): "옮기기"에서 고를 목록, 이슈 상세, 기준 스냅샷, 묶인 글 목록. */
@RestController
@RequestMapping("/api/v1")
public class IssueController {

	public record IssueItem(String id, String title, IssueOrigin origin, boolean empty) {
	}

	public record IssueListResponse(List<IssueItem> items) {
	}

	private final VisibleStateService visibleStates;
	private final IssueQueryService queries;

	public IssueController(VisibleStateService visibleStates, IssueQueryService queries) {
		this.visibleStates = visibleStates;
		this.queries = queries;
	}

	@GetMapping("/issues/{issueId}")
	public IssueDetailResponse detail(@PathVariable String issueId, VisitorId visitorId) {
		return queries.detail(issueId, visitorId.value());
	}

	@GetMapping("/issues/{issueId}/snapshot")
	public IssueDetailResponse snapshot(@PathVariable String issueId, VisitorId visitorId,
			@RequestParam(required = false) String at) {
		return queries.snapshot(issueId, visitorId.value(), at);
	}

	@GetMapping("/issues/{issueId}/posts")
	public PageResponse<PostDto> posts(@PathVariable String issueId, VisitorId visitorId,
			@RequestParam(required = false) String page, @RequestParam(required = false) String size,
			@RequestParam(required = false) String missingInfoKey, @RequestParam(required = false) String at) {
		return queries.posts(issueId, visitorId.value(), page, size, missingInfoKey, at);
	}

	@GetMapping("/apps/{packageId}/issues")
	public IssueListResponse issues(@PathVariable String packageId, VisitorId visitorId) {
		VisibleState state = visibleStates.forVisitor(packageId, visitorId.value());
		List<IssueItem> items = state.visibleIssues().stream()
				.sorted(Comparator.comparing(IssueFact::id))
				.map(i -> new IssueItem(i.id(), i.title(), i.origin(), state.postsOf(i.id()).isEmpty()))
				.toList();
		return new IssueListResponse(items);
	}
}
