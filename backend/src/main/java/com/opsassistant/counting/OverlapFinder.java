package com.opsassistant.counting;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** 기간 겹침 (C-9): 전 기간 시작 ~ 후 기간 끝 안에 기준일이 있는 다른 업데이트. */
public final class OverlapFinder {

	private static final Comparator<UpdateFact> ORDER = Comparator
			.comparing(UpdateFact::baseDate)
			.thenComparing(UpdateFact::id);

	private OverlapFinder() {
	}

	public static List<UpdateFact> overlaps(UpdateFact update, Collection<UpdateFact> sameAppUpdates,
			CountRules rules) {
		if (update.baseDate() == null) {
			return List.of();
		}
		LocalDate from = Windows.before(update.baseDate(), rules.windowDays()).from();
		LocalDate to = Windows.after(update.baseDate(), rules.windowDays()).to();
		Period whole = new Period(from, to);
		return sameAppUpdates.stream()
				.filter(u -> !u.id().equals(update.id()))
				.filter(u -> u.baseDate() != null && whole.contains(u.baseDate()))
				.sorted(ORDER)
				.toList();
	}
}
