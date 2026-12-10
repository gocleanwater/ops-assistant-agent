package com.opsassistant.draft;

import com.opsassistant.draft.dto.DecisionRequest;
import com.opsassistant.draft.dto.DecisionResponse;
import com.opsassistant.draft.dto.DraftResponse;
import com.opsassistant.visitor.VisitorId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 초안 API (API 1.4): 조회와 결정(승인·수정 후 승인·반려). */
@RestController
@RequestMapping("/api/v1")
public class DraftController {

	private final DraftQueryService queries;
	private final DraftDecisionService decisions;

	public DraftController(DraftQueryService queries, DraftDecisionService decisions) {
		this.queries = queries;
		this.decisions = decisions;
	}

	@GetMapping("/drafts/{draftId}")
	public DraftResponse draft(@PathVariable String draftId, VisitorId visitorId) {
		return queries.get(draftId, visitorId.value());
	}

	@PostMapping("/drafts/{draftId}/decision")
	public DecisionResponse decide(@PathVariable String draftId, VisitorId visitorId,
			@RequestBody DecisionRequest request) {
		return decisions.decide(draftId, visitorId.value(), request);
	}
}
