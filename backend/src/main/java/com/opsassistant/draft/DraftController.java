package com.opsassistant.draft;

import com.opsassistant.draft.dto.DraftResponse;
import com.opsassistant.visitor.VisitorId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 초안 API (API 1.4). 지금은 조회만 있다. */
@RestController
@RequestMapping("/api/v1")
public class DraftController {

	private final DraftQueryService queries;

	public DraftController(DraftQueryService queries) {
		this.queries = queries;
	}

	@GetMapping("/drafts/{draftId}")
	public DraftResponse draft(@PathVariable String draftId, VisitorId visitorId) {
		return queries.get(draftId, visitorId.value());
	}
}
