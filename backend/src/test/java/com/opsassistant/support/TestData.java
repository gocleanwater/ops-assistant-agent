package com.opsassistant.support;

import com.opsassistant.devdata.DevFixture;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 내장 DB의 모든 표를 비우고 개발용 고정 데이터를 다시 넣는다. API 테스트는 @BeforeEach에서 reset()을 부른다.
 * 사용: 테스트 클래스에 @Import({EmbeddedPostgresConfig.class, TestData.class}). (컴포넌트 스캔에 잡히지 않게 어노테이션은 두지 않는다.)
 */
public class TestData {

	static final List<String> ALL_TABLES = List.of("app", "app_market", "app_update", "change_item",
			"release_note", "post", "post_judgment", "post_summary", "issue", "issue_membership", "issue_impact",
			"manual_clause", "post_info_check", "issue_action", "draft", "prep_card", "prep_card_item",
			"run", "run_step", "visitor", "visitor_replay", "visitor_post_move", "visitor_release_note",
			"approval_record", "visitor_resolution");

	private final JdbcTemplate jdbc;
	private final DevFixture fixture;
	private final FixedSnapshotProvider snapshots;

	public TestData(JdbcTemplate jdbc, DevFixture fixture, FixedSnapshotProvider snapshots) {
		this.jdbc = jdbc;
		this.fixture = fixture;
		this.snapshots = snapshots;
	}

	public void reset() {
		jdbc.execute("TRUNCATE " + String.join(", ", ALL_TABLES) + " RESTART IDENTITY CASCADE");
		snapshots.invalidateAll();
		fixture.load();
	}
}
