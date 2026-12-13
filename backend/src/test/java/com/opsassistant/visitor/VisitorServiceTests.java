package com.opsassistant.visitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 넣기와 잠금 사이에 정리 작업이 행을 지운 경우(05-backend-plan 3.5). */
class VisitorServiceTests {

	static final String ID = "00000000-0000-0000-0000-000000000001";
	static final Instant NOW = Instant.parse("2026-12-11T00:00:00Z");

	final VisitorRepository visitors = mock(VisitorRepository.class);
	final VisitorService service = new VisitorService(visitors, Clock.fixed(NOW, ZoneOffset.UTC));

	@Test
	void lockInsertsAgainWhenRowVanishedBeforeLock() {
		Visitor row = new Visitor(ID, NOW, NOW);
		when(visitors.lockById(ID)).thenReturn(Optional.empty()).thenReturn(Optional.of(row));

		Visitor locked = service.lock(ID);

		assertThat(locked).isSameAs(row);
		verify(visitors, times(2)).insertIfAbsent(eq(ID), any());
		verify(visitors, times(2)).lockById(ID);
	}

	@Test
	void lockFailsWhenRowVanishesTwice() {
		when(visitors.lockById(ID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.lock(ID)).isInstanceOf(IllegalStateException.class);
		verify(visitors, times(2)).insertIfAbsent(eq(ID), any());
	}

	@Test
	void touchIsOneConditionalUpdateWithOneHourWindow() {
		service.touch(ID);

		verify(visitors).touchIfStale(ID, NOW, NOW.minus(1, ChronoUnit.HOURS));
		verify(visitors, never()).insertIfAbsent(any(), any());
		verify(visitors, never()).lockById(any());
	}
}
