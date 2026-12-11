package com.opsassistant.common.dto;

import com.opsassistant.counting.VersionCount;

/** API 0.3의 AffectedVersions 한 줄. version null = 버전 미상. */
public record VersionCountDto(String version, int count) {

	public static VersionCountDto from(VersionCount v) {
		return new VersionCountDto(v.version(), v.count());
	}
}
