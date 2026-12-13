package com.opsassistant.devdata;

import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.TestData;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import({EmbeddedPostgresConfig.class, TestData.class})
class DevFixtureTests {

	@Autowired
	TestData testData;
	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void reset() {
		testData.reset();
	}

	@Test
	void devFixtureLoadsWithoutConstraintViolation() {
		// reset()이 예외 없이 끝났고, 핵심 행이 들어 있다.
		assertThat(jdbc.queryForObject("select count(*) from app", Integer.class)).isEqualTo(2);
		assertThat(jdbc.queryForObject("select count(*) from issue", Integer.class)).isEqualTo(4);
		assertThat(jdbc.queryForObject("select count(*) from app_update", Integer.class)).isEqualTo(6);
		assertThat(jdbc.queryForObject("select count(*) from manual_clause", Integer.class)).isEqualTo(5);
		assertThat(jdbc.queryForObject("select count(*) from post where channel = 'REVIEW' and market = 'JP'",
				Integer.class)).isEqualTo(51);
		// 한 번 더 불러도(reset 뒤 다시 적재) 제약 위반 없이 같은 결과.
		testData.reset();
		assertThat(jdbc.queryForObject("select count(*) from post", Integer.class)).isGreaterThan(60);
	}

	@Test
	void devFixtureStoresSummaryForEveryJudgedPostButOne() {
		List<String> missing = jdbc.queryForList("select j.post_id from post_judgment j "
				+ "where not exists (select 1 from post_summary s where s.post_id = j.post_id)", String.class);
		assertThat(missing).containsExactly(DevFixture.POST_WITHOUT_SUMMARY);
		Integer orphan = jdbc.queryForObject("select count(*) from post_summary s "
				+ "where not exists (select 1 from post_judgment j where j.post_id = s.post_id)", Integer.class);
		assertThat(orphan).isZero();
	}

	@Test
	void devFixtureChangeItemsAreSynthetic() {
		assertThat(jdbc.queryForObject("select count(*) from change_item", Integer.class)).isPositive();
		assertThat(jdbc.queryForObject("select count(*) from change_item where synthetic = false", Integer.class))
				.isZero();
		assertThat(jdbc.queryForObject("select count(*) from release_note where synthetic = false", Integer.class))
				.isZero();
		assertThat(jdbc.queryForObject("select count(*) from manual_clause where synthetic = false", Integer.class))
				.isZero();
		assertThat(jdbc.queryForObject("select count(*) from post where channel = 'INQUIRY' and synthetic = false",
				Integer.class)).isZero();
	}

	@Test
	void devFixtureReviewBodiesAreNotFromRealFiles() {
		List<String> refs = jdbc.queryForList("select source_ref from post where channel = 'REVIEW'", String.class);
		assertThat(refs).isNotEmpty().allMatch(r -> r != null && r.startsWith("dev-"));
	}
}
