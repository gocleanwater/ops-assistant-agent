package com.opsassistant.schema;

import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.app.App;
import com.opsassistant.app.AppRepository;
import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.DraftKind;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.draft.Draft;
import com.opsassistant.draft.DraftRepository;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueImpact;
import com.opsassistant.issue.IssueImpactRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.visitor.Visitor;
import com.opsassistant.visitor.VisitorRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 엔티티가 스키마와 맞는지(ddl-auto=validate 통과), jsonb·text[] 열이 왕복되는지 확인한다. */
@SpringBootTest
@Import(EmbeddedPostgresConfig.class)
class EntityMappingTests {

	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	AppRepository apps;
	@Autowired
	VisitorRepository visitors;
	@Autowired
	IssueRepository issues;
	@Autowired
	IssueImpactRepository impacts;
	@Autowired
	ManualClauseRepository clauses;
	@Autowired
	DraftRepository drafts;

	@BeforeEach
	void clean() {
		jdbc.execute("TRUNCATE " + String.join(", ", SchemaConstraintTests.ALL_TABLES) + " RESTART IDENTITY CASCADE");
	}

	@Test
	void jsonbAndArrayColumnsRoundTrip() {
		apps.save(new App("pkg", "앱", "アプリ", true));
		issues.save(new Issue("ISS-1", "pkg", "제목", null, IssueOrigin.FIXED, null, Instant.parse("2026-11-01T00:00:00Z")));

		JsonNode narrative = JsonMapper.builder().build()
				.readTree("{\"title\":\"티켓\",\"reproHints\":[\"a\",\"b\"],\"n\":3}");
		drafts.save(new Draft("DRF-1", DraftKind.TICKET, "ISS-1", null, null, narrative));
		assertThat(drafts.findById("DRF-1").orElseThrow().getNarrative()).isEqualTo(narrative);

		impacts.save(new IssueImpact("ISS-1", null, null, null, List.of("bug-report#M-01", "bug-report#M-02")));
		assertThat(impacts.findById("ISS-1").orElseThrow().getClauseIds())
				.containsExactly("bug-report#M-01", "bug-report#M-02");

		clauses.save(new ManualClause("bug-report#M-01", "M-01", ClauseKind.REQUIRED_INFO, "제목", "본문",
				InfoKey.DEVICE, List.of(Channel.REVIEW.name(), Channel.INQUIRY.name()), true));
		assertThat(clauses.findById("bug-report#M-01").orElseThrow().getTargetChannels())
				.containsExactly("REVIEW", "INQUIRY");
	}

	@Test
	void visitorRoundTrip() {
		Instant now = Instant.parse("2026-12-01T00:00:00Z");
		visitors.save(new Visitor("v1", now, now));
		Visitor v = visitors.findById("v1").orElseThrow();
		v.setLastSeenAt(now.plusSeconds(60));
		visitors.save(v);
		assertThat(visitors.findById("v1").orElseThrow().getLastSeenAt()).isEqualTo(now.plusSeconds(60));
	}
}
