package com.opsassistant.prepcard;

import com.opsassistant.common.type.RunKind;
import com.opsassistant.prepcard.dto.PrepCardRunCompletedEvent;
import com.opsassistant.replay.Run;
import com.opsassistant.replay.RunCompletion;
import com.opsassistant.update.AppUpdate;
import com.opsassistant.visitor.VisitorReleaseNote;
import com.opsassistant.visitor.VisitorReleaseNoteId;
import com.opsassistant.visitor.VisitorReleaseNoteRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 준비 카드 재생의 끝 반영 = 릴리스 노트 등록 기록 (FR-06·FR-07, 기능명세서 4.5). (방문자, 업데이트)마다 visitor_release_note 한 행.
 * 승인 기록은 만들지 않는다(NFR-06). 고정 데이터 표와 Claude·RAG 포트는 건드리지 않는다.
 */
@Component
public class PrepCardRunCompletion implements RunCompletion {

	private final PrepCardRepository cards;
	private final PrepCardQueryService queries;
	private final VisitorReleaseNoteRepository registrations;
	private final Clock clock;

	public PrepCardRunCompletion(PrepCardRepository cards, PrepCardQueryService queries,
			VisitorReleaseNoteRepository registrations, Clock clock) {
		this.cards = cards;
		this.queries = queries;
		this.registrations = registrations;
		this.clock = clock;
	}

	@Override
	public RunKind kind() {
		return RunKind.PREP_CARD;
	}

	/** 예정 업데이트의 준비 카드 실행만 공개 재생 대상이다. */
	@Override
	@Transactional(readOnly = true)
	public boolean isPublicTarget(Run run) {
		if (run.getPrepCardId() == null) {
			return false;
		}
		return cards.findById(run.getPrepCardId())
				.map(card -> queries.isPlanned(queries.updateOf(card)))
				.orElse(false);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public PrepCardRunCompletedEvent complete(Run run, String visitorId) {
		PrepCard card = cards.findById(run.getPrepCardId())
				.orElseThrow(() -> new IllegalStateException("run without prep card: " + run.getId()));
		AppUpdate update = queries.updateOf(card);
		VisitorReleaseNoteId key = new VisitorReleaseNoteId(visitorId, update.getId());
		boolean applied = !registrations.existsById(key);
		if (applied) {
			registrations.saveAndFlush(new VisitorReleaseNote(visitorId, update.getId(), card.getReleaseNoteId(),
					Instant.now(clock).truncatedTo(ChronoUnit.MICROS)));
		}
		return new PrepCardRunCompletedEvent(run.getId(), applied, card.getId());
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public PrepCardRunCompletedEvent notApplied(Run run, String visitorId) {
		return new PrepCardRunCompletedEvent(run.getId(), false, run.getPrepCardId());
	}
}
