package com.opsassistant.prepcard;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.prepcard.dto.RegisterResponse;
import com.opsassistant.replay.Run;
import com.opsassistant.replay.RunRepository;
import com.opsassistant.update.AppUpdate;
import com.opsassistant.visitor.VisitorReleaseNoteId;
import com.opsassistant.visitor.VisitorReleaseNoteRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 릴리스 노트 등록 시작 (API 1.5 POST /updates/{updateId}/release-note/register, FR-06·FR-07). 재생할 runId와 카드 ID만 돌려주고
 * 방문자 상태는 바꾸지 않는다(글 재생의 play와 같다). 등록은 그 runId의 SSE 끝에서 {@link PrepCardRunCompletion}이 한 번만 기록한다.
 */
@Service
public class PrepCardRegisterService {

	private final PrepCardQueryService queries;
	private final RunRepository runs;
	private final VisitorReleaseNoteRepository registrations;

	public PrepCardRegisterService(PrepCardQueryService queries, RunRepository runs,
			VisitorReleaseNoteRepository registrations) {
		this.queries = queries;
		this.runs = runs;
		this.registrations = registrations;
	}

	/**
	 * 없는 업데이트는 404, 예정 업데이트가 아니면 400 INVALID_REQUEST. 카드나 저장된 과정이 없으면 404. 이미 등록한 방문자는 그 판의 카드를
	 * alreadyRegistered=true로 돌려준다.
	 */
	@Transactional(readOnly = true)
	public RegisterResponse register(String updateId, String visitorId) {
		AppUpdate update = queries.requireUpdate(updateId);
		if (!queries.isPlanned(update)) {
			throw new ApiException(ErrorCode.INVALID_REQUEST);
		}
		boolean already = registrations.existsById(new VisitorReleaseNoteId(visitorId, updateId));
		PrepCard card = (already ? queries.registeredCard(updateId, visitorId) : queries.currentCard(updateId))
				.or(() -> queries.currentCard(updateId))
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		Run run = runs.findByPrepCardId(card.getId()).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
		return new RegisterResponse(card.getId(), run.getId(), already);
	}
}
