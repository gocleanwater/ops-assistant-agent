package com.opsassistant.seed.process;

import com.opsassistant.app.App;
import com.opsassistant.app.AppMarket;
import com.opsassistant.app.AppMarketRepository;
import com.opsassistant.app.AppRepository;
import com.opsassistant.common.type.BugSymptom;
import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.UpdateKind;
import com.opsassistant.common.type.Urgency;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueMembership;
import com.opsassistant.issue.IssueMembershipRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.update.AppUpdate;
import com.opsassistant.update.AppUpdateRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 글 처리 테스트의 데이터. 리포지토리로 지어낸 글·이슈를 넣는다. 사용: @Import(ProcessFixture.class).
 * (컴포넌트 스캔에 잡히지 않게 어노테이션은 두지 않는다.)
 */
public class ProcessFixture {

	public static final String PKG = "pkg";
	public static final String OTHER = "other";

	static final List<String> ALL_TABLES = List.of("app", "app_market", "app_update", "change_item",
			"release_note", "post", "post_judgment", "post_summary", "issue", "issue_membership", "issue_impact",
			"manual_clause", "post_info_check", "issue_action", "draft", "prep_card", "prep_card_item",
			"run", "run_step", "visitor", "visitor_replay", "visitor_post_move", "visitor_release_note",
			"approval_record", "visitor_resolution");

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final JdbcTemplate jdbc;
	private final AppRepository apps;
	private final AppMarketRepository markets;
	private final AppUpdateRepository updates;
	private final PostRepository posts;
	private final PostJudgmentRepository judgments;
	private final IssueRepository issues;
	private final IssueMembershipRepository memberships;
	private final FixedSnapshotProvider snapshots;

	public ProcessFixture(JdbcTemplate jdbc, AppRepository apps, AppMarketRepository markets,
			AppUpdateRepository updates, PostRepository posts, PostJudgmentRepository judgments,
			IssueRepository issues, IssueMembershipRepository memberships, FixedSnapshotProvider snapshots) {
		this.jdbc = jdbc;
		this.apps = apps;
		this.markets = markets;
		this.updates = updates;
		this.posts = posts;
		this.judgments = judgments;
		this.issues = issues;
		this.memberships = memberships;
		this.snapshots = snapshots;
	}

	/** 모든 표를 비우고 앱 두 개(pkg, other)를 넣는다. */
	public void reset() {
		jdbc.execute("TRUNCATE " + String.join(", ", ALL_TABLES) + " RESTART IDENTITY CASCADE");
		app(PKG);
		app(OTHER);
		snapshots.invalidateAll();
	}

	private void app(String pkg) {
		apps.save(new App(pkg, "앱 " + pkg, "アプリ " + pkg, true));
		for (Market m : Market.values()) {
			markets.save(new AppMarket(pkg, m, 100, false, LocalDate.of(2025, 12, 4), LocalDate.of(2025, 12, 4),
					LocalDate.of(2026, 12, 3)));
		}
	}

	public void update(String id, String pkg, String baseDate) {
		LocalDate date = LocalDate.parse(baseDate);
		updates.save(new AppUpdate(id, pkg, UpdateKind.VERSION, id, date, false, date, false, false));
		snapshots.invalidateAll();
	}

	public Post review(String id, String pkg, Market market, String date, Integer seedOrder, String body) {
		Post p = posts.save(new Post(id, Channel.REVIEW, pkg, market, market == Market.JP ? "ja" : "ko",
				LocalDate.parse(date), 4, "3.1.0", body, null, SeedRole.INITIAL, seedOrder, true, false, null));
		snapshots.invalidateAll();
		return p;
	}

	public Post inquiry(String id, String pkg, String date, Integer seedOrder, String body) {
		Post p = posts.save(new Post(id, Channel.INQUIRY, pkg, null, "ko", LocalDate.parse(date), null, null, body,
				null, SeedRole.INITIAL, seedOrder, true, true, null));
		snapshots.invalidateAll();
		return p;
	}

	public void issue(String id, String pkg, String title, String summary) {
		issues.save(new Issue(id, pkg, title, summary, IssueOrigin.FIXED, null, Instant.parse("2026-12-01T00:00:00Z")));
		snapshots.invalidateAll();
	}

	/** 앞서 처리된 글처럼 판정(ATTACHED)과 고정 소속을 넣는다. */
	public void member(String postId, String issueId) {
		judgments.save(new PostJudgment(postId, TypeLabel.BUG, BugSymptom.HAS, "증상", Urgency.NORMAL, "이유", "단계",
				PostResult.ATTACHED, null, issueId, "같은 증상", null));
		memberships.save(new IssueMembership(postId, issueId));
		snapshots.invalidateAll();
	}

	/** 고정 소속을 다른 이슈로 바꾼다(판정도 같이). */
	public void moveMembership(String postId, String issueId) {
		memberships.deleteById(postId);
		judgments.deleteById(postId);
		memberships.flush();
		judgments.flush();
		member(postId, issueId);
	}

	// ---- 대본 JSON ----

	public static String type(String typeLabel, String bugSymptom, String symptomKo, String urgency, String urgencyReason) {
		ObjectNode n = JSON.createObjectNode();
		n.put("typeLabel", typeLabel);
		n.put("bugSymptom", bugSymptom);
		n.put("symptomKo", symptomKo);
		n.put("urgency", urgency);
		n.put("urgencyReason", urgencyReason);
		return JSON.writeValueAsString(n);
	}

	public static String bug(String symptomKo) {
		return type("BUG", "HAS", symptomKo, "HIGH", "유료 구역을 쓸 수 없음");
	}

	public static String group(String decision, String issueId, String stage, String reason, String newIssueTitle) {
		ObjectNode n = JSON.createObjectNode();
		n.put("decision", decision);
		n.put("issueId", issueId);
		n.put("stage", stage);
		n.put("reason", reason);
		n.put("newIssueTitle", newIssueTitle);
		return JSON.writeValueAsString(n);
	}

	public static String attach(String issueId) {
		return group("ATTACH", issueId, "유료 구역에 들어갈 때", "발생 단계와 증상이 같다", "");
	}

	public static String newIssue(String title) {
		return group("NEW", "", "유료 구역에 들어갈 때", "맞는 후보가 없다", title);
	}

	public static String summary(String text) {
		ObjectNode n = JSON.createObjectNode();
		n.put("summary", text);
		return JSON.writeValueAsString(n);
	}
}
