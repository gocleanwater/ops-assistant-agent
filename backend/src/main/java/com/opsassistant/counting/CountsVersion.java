package com.opsassistant.counting;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

/**
 * 집계 식별값 (기능명세서 4.3, FR-33). 항목은 '|', 항목 안은 ','로 이어 SHA-256 소문자 16진수로 만든다.
 * 긴급도, stale, 글 ID는 넣지 않는다.
 */
public final class CountsVersion {

	private static final String NONE = "-";

	private static final Comparator<VersionCount> VERSION_ASC_UNKNOWN_LAST = Comparator.comparing(
			VersionCount::version, Comparator.nullsLast(VersionOrder::compare))
			.thenComparing(VersionCount::version, Comparator.nullsLast(Comparator.naturalOrder()));

	private CountsVersion() {
	}

	public static String of(IssueAggregate a) {
		return sha256(canonical(a));
	}

	static String canonical(IssueAggregate a) {
		List<String> items = new ArrayList<>();
		items.add(a.baseUpdate() == null ? NONE : a.baseUpdate().id());
		for (CountLine line : a.counts()) {
			items.add(String.join(",", line.market().name(), period(line.before()), period(line.after()),
					line.verdict().name(), line.outOfRangeReason() == null ? NONE : line.outOfRangeReason().name()));
		}
		items.add(a.channelCounts().review() + "," + a.channelCounts().inquiry());
		for (VersionCount v : a.affectedVersions().stream().sorted(VERSION_ASC_UNKNOWN_LAST).toList()) {
			items.add((v.version() == null ? NONE : v.version()) + ":" + v.count());
		}
		a.missingInfo().stream()
				.sorted(Comparator.comparing(MissingInfo::infoKey))
				.forEach(m -> items.add(m.infoKey().name() + ":" + m.required() + ":" + m.missing()));
		return String.join("|", items);
	}

	private static String period(PeriodCount p) {
		return String.join(",", p.from().toString(), p.to().toString(), String.valueOf(p.related()),
				String.valueOf(p.total()), String.valueOf(p.versionUnknown()));
	}

	private static String sha256(String s) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256을 쓸 수 없다", e);
		}
	}
}
