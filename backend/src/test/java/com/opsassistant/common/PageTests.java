package com.opsassistant.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.page.PageParams;
import com.opsassistant.common.page.PageResponse;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class PageTests {

	@Test
	void pageSizeOver20IsClampedTo20() {
		PageParams p = PageParams.of("1", "100", 20);
		assertThat(p.page()).isEqualTo(1);
		assertThat(p.size()).isEqualTo(20);
	}

	@Test
	void pageNegativeReturns400() {
		assertInvalid(() -> PageParams.of("-1", "10", 20));
		assertInvalid(() -> PageParams.of("0", "0", 20));
	}

	@Test
	void pageNonNumericReturns400() {
		assertInvalid(() -> PageParams.of("abc", null, 20));
		assertInvalid(() -> PageParams.of("0", "x", 20));
	}

	@Test
	void pageDefaultsToZeroAndMax() {
		PageParams p = PageParams.of(null, null, 20);
		assertThat(p).isEqualTo(new PageParams(0, 20));
	}

	@Test
	void sliceBeyondRangeReturnsEmptyItems() {
		List<Integer> all = IntStream.range(0, 25).boxed().toList();
		PageResponse<Integer> first = PageResponse.slice(all, new PageParams(0, 20));
		assertThat(first.items()).hasSize(20);
		assertThat(first.total()).isEqualTo(25);
		PageResponse<Integer> second = PageResponse.slice(all, new PageParams(1, 20));
		assertThat(second.items()).containsExactly(20, 21, 22, 23, 24);
		PageResponse<Integer> beyond = PageResponse.slice(all, new PageParams(5, 20));
		assertThat(beyond.items()).isEmpty();
		assertThat(beyond.page()).isEqualTo(5);
		assertThat(beyond.size()).isEqualTo(20);
		assertThat(beyond.total()).isEqualTo(25);
	}

	private static void assertInvalid(Runnable r) {
		assertThatThrownBy(r::run)
				.isInstanceOfSatisfying(ApiException.class,
						e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_REQUEST));
	}
}
