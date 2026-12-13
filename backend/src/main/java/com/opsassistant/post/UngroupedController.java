package com.opsassistant.post;

import com.opsassistant.common.page.PageResponse;
import com.opsassistant.visitor.VisitorId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 긴급 높음(묶이지 않음) 목록 (API 1.3 GET /apps/{packageId}/ungrouped, FR-48). */
@RestController
@RequestMapping("/api/v1")
public class UngroupedController {

	private final UngroupedService ungrouped;

	public UngroupedController(UngroupedService ungrouped) {
		this.ungrouped = ungrouped;
	}

	@GetMapping("/apps/{packageId}/ungrouped")
	public PageResponse<PostDto> ungrouped(@PathVariable String packageId, VisitorId visitorId,
			@RequestParam(required = false) String page, @RequestParam(required = false) String size) {
		return ungrouped.ungrouped(packageId, visitorId.value(), page, size);
	}

	/** 묶지 않은 글 전부(긴급도 무관) 목록. 기존 /ungrouped와 같은 응답 형태. */
	@GetMapping("/apps/{packageId}/not-grouped")
	public PageResponse<PostDto> notGrouped(@PathVariable String packageId, VisitorId visitorId,
			@RequestParam(required = false) String page, @RequestParam(required = false) String size) {
		return ungrouped.notGrouped(packageId, visitorId.value(), page, size);
	}
}
