package com.opsassistant.issue;

import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.counting.IssueFact;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.visitor.VisitorId;
import java.util.Comparator;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 이슈 API. 지금은 "옮기기"에서 고를 목록만 있다(API 1.3). */
@RestController
@RequestMapping("/api/v1")
public class IssueController {

	public record IssueItem(String id, String title, IssueOrigin origin, boolean empty) {
	}

	public record IssueListResponse(List<IssueItem> items) {
	}

	private final VisibleStateService visibleStates;

	public IssueController(VisibleStateService visibleStates) {
		this.visibleStates = visibleStates;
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
