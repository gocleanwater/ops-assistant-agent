package com.opsassistant.replay;

import com.opsassistant.replay.dto.PlayResponse;
import com.opsassistant.visitor.VisitorId;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 재생 시작 (API 1.6 POST /pending-posts/{postId}/play). */
@RestController
@RequestMapping("/api/v1")
public class ReplayController {

	private final ReplayService replays;

	public ReplayController(ReplayService replays) {
		this.replays = replays;
	}

	@PostMapping("/pending-posts/{postId}/play")
	public PlayResponse play(@PathVariable String postId, VisitorId visitorId) {
		return replays.play(postId, visitorId.value());
	}
}
