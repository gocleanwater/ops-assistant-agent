package com.opsassistant.post;

import com.opsassistant.visitor.VisitorId;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 글 옮기기 (API 1.3 POST /posts/{postId}/move, FR-18·FR-19). */
@RestController
@RequestMapping("/api/v1")
public class MoveController {

	private final MoveService moves;

	public MoveController(MoveService moves) {
		this.moves = moves;
	}

	@PostMapping("/posts/{postId}/move")
	public MoveResponse move(@PathVariable String postId, VisitorId visitorId,
			@RequestBody(required = false) MoveRequest request) {
		return moves.move(postId, visitorId.value(), request);
	}
}
