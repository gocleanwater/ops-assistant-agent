package com.opsassistant.common;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.visitor.VisitorId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 공통 규칙 테스트 전용 컨트롤러. */
@RestController
@RequestMapping("/test-support")
public class CommonTestController {

	public record NullableBody(String name, String missing) {
	}

	@GetMapping("/visitor")
	public String visitor(VisitorId visitorId) {
		return visitorId.value();
	}

	@GetMapping("/api-exception")
	public void apiException() {
		throw new ApiException(ErrorCode.COUNTS_CHANGED);
	}

	@GetMapping("/boom")
	public void boom() {
		throw new RuntimeException("SECRET-BODY-TEXT");
	}

	@GetMapping("/nulls")
	public NullableBody nulls() {
		return new NullableBody("a", null);
	}

	@GetMapping("/number")
	public int number(@RequestParam int n) {
		return n;
	}
}
