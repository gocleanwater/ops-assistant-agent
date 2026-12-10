package com.opsassistant.update;

import com.opsassistant.update.dto.TimelineResponse;
import com.opsassistant.visitor.VisitorId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class TimelineController {

	private final TimelineService service;

	public TimelineController(TimelineService service) {
		this.service = service;
	}

	@GetMapping("/apps/{packageId}/timeline")
	public TimelineResponse timeline(@PathVariable String packageId, VisitorId visitorId) {
		return service.timeline(packageId, visitorId.value());
	}
}
