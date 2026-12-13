package com.opsassistant.seed.process;

import static com.opsassistant.seed.process.ProcessFixture.OTHER;
import static com.opsassistant.seed.process.ProcessFixture.PKG;
import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.common.type.Market;
import com.opsassistant.post.Post;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.prompt.CandidateIssue;
import com.opsassistant.support.EmbeddedPostgresConfig;
import com.opsassistant.support.ScriptedRag;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** 2단계 후보 검색 (기능명세서 3.1, FR-15). 후보 상한은 5로 줄여 둔다. */
@SpringBootTest(properties = "ops.candidate-issue-max=5")
@Import({EmbeddedPostgresConfig.class, ScriptedPortsConfig.class, ProcessFixture.class})
class CandidateFinderTests {

	@Autowired
	ProcessFixture data;
	@Autowired
	ScriptedPortsConfig.Scripts scripts;
	@Autowired
	CandidateFinder finder;

	Post target;

	@BeforeEach
	void setUp() {
		scripts.reset();
		data.reset();
		target = data.inquiry("Q-100", PKG, "2026-11-25", 100, "유료 구역에 들어가면 타이틀로 돌아가요");
	}

	private ScriptedRag rag() {
		return scripts.rag();
	}

	private static List<String> ids(CandidateResult r) {
		return r.candidates().stream().map(CandidateIssue::issueId).toList();
	}

	private static CandidateIssue find(CandidateResult r, String issueId) {
		return r.candidates().stream().filter(c -> c.issueId().equals(issueId)).findFirst().orElseThrow();
	}

	/** issueId마다 글 하나를 붙인다. seedOrder가 클수록 나중에 붙은 이슈다. */
	private void issueWithPost(String issueId, String title, String postId, int seedOrder) {
		data.issue(issueId, PKG, title, title + " 요약");
		data.review(postId, PKG, Market.JP, "2026-11-20", seedOrder, title + " 글");
		data.member(postId, issueId);
	}

	@Test
	void fr15_candidateUsesCurrentMembershipOfSimilarPost() {
		issueWithPost("ISS-001", "처음 이슈", "R-1", 1);
		data.issue("ISS-002", PKG, "옮겨 간 이슈", "요약");
		data.review("R-2", PKG, Market.KR, "2026-11-21", 2, "비슷한 글");
		data.member("R-2", "ISS-001");
		data.moveMembership("R-2", "ISS-002");
		rag().postsResult(List.of(new PostHit("R-2", 0.9)));

		CandidateResult r = finder.find(target);

		assertThat(find(r, "ISS-002").fromSimilarPost()).isTrue();
		assertThat(find(r, "ISS-001").fromSimilarPost()).isFalse();
		assertThat(ids(r)).first().isEqualTo("ISS-002");
	}

	@Test
	void fr15_emptyRagStillHasSameAppIssues() {
		issueWithPost("ISS-001", "타이틀 복귀 오류", "R-1", 1);
		issueWithPost("ISS-002", "로그인 실패", "R-2", 2);
		rag().postsResult(List.of());

		CandidateResult r = finder.find(target);

		assertThat(ids(r)).containsExactlyInAnyOrder("ISS-001", "ISS-002");
		assertThat(r.candidates()).noneMatch(CandidateIssue::fromSimilarPost);
	}

	@Test
	void fr15_otherAppIssuesNeverCandidates() {
		issueWithPost("ISS-001", "같은 앱 이슈", "R-1", 1);
		data.issue("ISS-009", OTHER, "다른 앱 이슈", "요약");
		data.review("X-1", OTHER, Market.KR, "2026-11-20", 3, "다른 앱 글");
		data.member("X-1", "ISS-009");
		rag().postsResult(List.of(new PostHit("X-1", 0.99), new PostHit("R-1", 0.1)));

		CandidateResult r = finder.find(target);

		assertThat(ids(r)).containsExactly("ISS-001");
	}

	@Test
	void fr15_similarPostIssuesFirstThenRecentUpToMax() {
		issueWithPost("ISS-001", "일", "R-1", 1);
		issueWithPost("ISS-002", "이", "R-2", 2);
		issueWithPost("ISS-003", "삼", "R-3", 3);
		issueWithPost("ISS-004", "사", "R-4", 4);
		issueWithPost("ISS-005", "오", "R-5", 5);
		issueWithPost("ISS-006", "육", "R-6", 6);
		data.review("R-1b", PKG, Market.KR, "2026-11-22", 7, "일의 두 번째 글");
		data.member("R-1b", "ISS-001");
		// 글이 0건인 이슈는 후보가 아니다.
		data.issue("ISS-007", PKG, "빈 이슈", "요약");
		rag().postsResult(List.of(new PostHit("R-2", 0.5), new PostHit("R-1", 0.3), new PostHit("R-1b", 0.9)));

		CandidateResult r = finder.find(target);

		// ISS-001(최고 0.9), ISS-002(0.5), 그다음 마지막으로 글이 붙은 순서의 역순(ISS-006, 005, 004), 상한 5.
		assertThat(ids(r)).containsExactly("ISS-001", "ISS-002", "ISS-006", "ISS-005", "ISS-004");
		assertThat(r.candidates().subList(0, 2)).allMatch(CandidateIssue::fromSimilarPost);
		assertThat(r.candidates().subList(2, 5)).noneMatch(CandidateIssue::fromSimilarPost);
	}

	@Test
	void fr15_unknownPostIdsFromRagAreDropped() {
		issueWithPost("ISS-001", "타이틀 복귀 오류", "R-1", 1);
		rag().postsResult(List.of(new PostHit("R-999", 0.99), new PostHit("R-1", 0.4)));

		CandidateResult r = finder.find(target);

		assertThat(ids(r)).containsExactly("ISS-001");
		assertThat(r.line()).isEqualTo("후보 이슈 1개 (비슷한 글에서: '타이틀 복귀 오류')");
	}

	@Test
	void fr15_initialPostExcludesItself() {
		rag().postsResult(List.of(new PostHit("Q-100", 1.0)));

		CandidateResult r = finder.find(target);

		assertThat(rag().postSearches()).singleElement().satisfies(s -> {
			assertThat(s.text()).isEqualTo(target.getBody());
			assertThat(s.packageId()).isEqualTo(PKG);
			assertThat(s.topK()).isEqualTo(8);
			assertThat(s.excludePostIds()).containsExactly("Q-100");
		});
		assertThat(r.candidates()).isEmpty();
	}

	@Test
	void candidateSummaryLineNamesUpToThreeSimilarIssues() {
		issueWithPost("ISS-001", "가", "R-1", 1);
		issueWithPost("ISS-002", "나", "R-2", 2);
		issueWithPost("ISS-003", "다", "R-3", 3);
		issueWithPost("ISS-004", "라", "R-4", 4);
		rag().postsResult(List.of(new PostHit("R-3", 0.9), new PostHit("R-1", 0.8), new PostHit("R-4", 0.7),
				new PostHit("R-2", 0.6)));

		CandidateResult r = finder.find(target);

		assertThat(r.line()).isEqualTo("후보 이슈 4개 (비슷한 글에서: '다', '가', '라')");
	}

	@Test
	void candidateLineSaysNoneWhenNoSimilarIssue() {
		issueWithPost("ISS-001", "가", "R-1", 1);
		issueWithPost("ISS-002", "나", "R-2", 2);
		rag().postsResult(List.of());

		CandidateResult r = finder.find(target);

		assertThat(r.line()).isEqualTo("후보 이슈 2개 (비슷한 글에서: 없음)");
	}

	@Test
	void representativeExcerptsAreLatestTwoCutToExcerptChars() {
		data.issue("ISS-001", PKG, "타이틀 복귀 오류", "요약");
		String longBody = "가".repeat(250);
		data.review("R-1", PKG, Market.JP, "2026-11-20", 1, "오래된 글");
		data.review("R-2", PKG, Market.JP, "2026-11-22", 2, longBody);
		data.review("R-3", PKG, Market.KR, "2026-11-22", 3, "같은 날 늦은 ID");
		data.member("R-1", "ISS-001");
		data.member("R-2", "ISS-001");
		data.member("R-3", "ISS-001");

		CandidateIssue c = finder.find(target).candidates().getFirst();

		assertThat(c.title()).isEqualTo("타이틀 복귀 오류");
		assertThat(c.summary()).isEqualTo("요약");
		assertThat(c.representativeExcerpts()).containsExactly("가".repeat(200), "같은 날 늦은 ID");
	}

	@Test
	void ragQueryIsCutToRagTextLimit() {
		// RAG 요청 형식의 text 상한(4000자)을 넘는 글은 앞 4000자만 보낸다. 이모지가 경계에서 깨지지 않는다.
		String body = "가".repeat(3999) + "😀" + "나".repeat(50);
		Post longPost = data.inquiry("Q-101", PKG, "2026-11-25", 101, body);
		rag().postsResult(List.of());

		finder.find(longPost);

		assertThat(rag().postSearches()).singleElement()
				.satisfies(s -> assertThat(s.text()).isEqualTo("가".repeat(3999) + "😀"));
	}
}
