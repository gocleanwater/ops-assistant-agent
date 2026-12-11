package com.opsassistant.visitor;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 처음으로 되돌리기 (API 1.1 POST /visitor/reset, 기능명세서 4.6). */
@RestController
@RequestMapping("/api/v1")
public class ResetController {

	private final ResetService reset;

	public ResetController(ResetService reset) {
		this.reset = reset;
	}

	@PostMapping("/visitor/reset")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void reset(VisitorId visitorId) {
		reset.reset(visitorId.value());
	}
}
