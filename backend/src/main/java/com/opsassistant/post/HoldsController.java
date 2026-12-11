package com.opsassistant.post;

import com.opsassistant.common.page.PageResponse;
import com.opsassistant.visitor.VisitorId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 보류함 (API 1.3 GET /apps/{packageId}/holds). */
@RestController
@RequestMapping("/api/v1")
public class HoldsController {

	private final HoldsService holds;

	public HoldsController(HoldsService holds) {
		this.holds = holds;
	}

	@GetMapping("/apps/{packageId}/holds")
	public PageResponse<PostDto> holds(@PathVariable String packageId, VisitorId visitorId,
			@RequestParam(required = false) String page, @RequestParam(required = false) String size) {
		return holds.holds(packageId, visitorId.value(), page, size);
	}
}
