package com.opsassistant.prepcard;

import com.opsassistant.prepcard.dto.PrepCardResponse;
import com.opsassistant.prepcard.dto.PrepDecisionRequest;
import com.opsassistant.prepcard.dto.PrepDecisionResponse;
import com.opsassistant.prepcard.dto.RegisterResponse;
import com.opsassistant.visitor.VisitorId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 준비 카드 API (API 1.5): 릴리스 노트 등록, 카드 조회, 항목 결정, 모두 승인. */
@RestController
@RequestMapping("/api/v1")
public class PrepCardController {

	private final PrepCardRegisterService register;
	private final PrepCardQueryService queries;
	private final PrepCardDecisionService decisions;

	public PrepCardController(PrepCardRegisterService register, PrepCardQueryService queries,
			PrepCardDecisionService decisions) {
		this.register = register;
		this.queries = queries;
		this.decisions = decisions;
	}

	@PostMapping("/updates/{updateId}/release-note/register")
	public RegisterResponse register(@PathVariable String updateId, VisitorId visitorId) {
		return register.register(updateId, visitorId.value());
	}

	/** 등록 전이면 { registered: false }, 뒤면 {@link PrepCardResponse}. */
	@GetMapping("/updates/{updateId}/prep-card")
	public Object prepCard(@PathVariable String updateId, VisitorId visitorId) {
		return queries.get(updateId, visitorId.value());
	}

	@PostMapping("/prep-card-items/{itemId}/decision")
	public PrepDecisionResponse decide(@PathVariable String itemId, VisitorId visitorId,
			@RequestBody PrepDecisionRequest request) {
		return decisions.decide(itemId, visitorId.value(), request);
	}

	@PostMapping("/prep-cards/{cardId}/approve-all")
	public PrepCardResponse approveAll(@PathVariable String cardId, VisitorId visitorId) {
		return decisions.approveAll(cardId, visitorId.value());
	}
}
