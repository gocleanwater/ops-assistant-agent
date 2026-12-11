package com.opsassistant.manual;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.visitor.VisitorId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 조항 원문 (API 1.3 GET /manual/clauses/{clauseId}). ID의 '#'은 '%23'으로 인코딩되어 온다. */
@RestController
@RequestMapping("/api/v1")
public class ClauseController {

	public record ClauseResponse(String id, String number, ClauseKind kind, String title, String body,
			boolean synthetic) {
	}

	private final ManualClauseRepository clauses;

	public ClauseController(ManualClauseRepository clauses) {
		this.clauses = clauses;
	}

	@GetMapping("/manual/clauses/{clauseId}")
	public ClauseResponse clause(@PathVariable String clauseId, VisitorId visitorId) {
		ManualClause c = clauses.findById(clauseId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		return new ClauseResponse(c.getId(), c.getNumber(), c.getKind(), c.getTitle(), c.getBody(), c.getSynthetic());
	}
}
