package com.opsassistant.common.page;

import java.util.List;

public record PageResponse<T>(List<T> items, int page, int size, long total) {

	public static <T> PageResponse<T> slice(List<T> all, PageParams p) {
		long from = (long) p.page() * p.size();
		if (from >= all.size()) {
			return new PageResponse<>(List.of(), p.page(), p.size(), all.size());
		}
		int end = (int) Math.min(from + p.size(), all.size());
		return new PageResponse<>(List.copyOf(all.subList((int) from, end)), p.page(), p.size(), all.size());
	}
}
