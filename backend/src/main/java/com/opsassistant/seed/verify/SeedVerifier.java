package com.opsassistant.seed.verify;

import com.opsassistant.common.type.Market;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.CountLine;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 시드 처리 끝 검사(verify 명령). 덤프 전에 반드시 통과해야 한다(기능명세서 1장 시드 결과 배포).
 * ① 판정과 소속이 같다(ERD 3.2) ② 판정에 목록 밖 값(UNPROCESSED 등)이 없다 ③ 초기 글이 모두 판정을 가진다
 * ④ 글 1건 이상인 고정 이슈마다 티켓 초안이 있다 ⑤ 실제 리뷰·직접 입력 글에 가상 표시가 없다(NFR-03, 계정 표는 만들지 않는다)
 * ⑥ NFR-07 ①의 지시문 글이 시연 이슈에 붙지 않았다 ⑦ EV-04: seed-plan-summary.md ③의 네 값과 코드가 센 값이 같다
 * ⑧ 이슈마다 재생 대기 ATTACHED 글은 한 건까지(기능명세서 3.5, ERD 3.2) ⑨ 재생 대기 글마다 판정과 실행 기록이 있고
 * PENDING_REPLAY 이슈마다 티켓 초안이 있다(⑤) ⑩ 예정 업데이트마다 준비 카드가 있고 항목이 1개 이상이며 저장된 문구에 "예측"이 없고 카드의
 * 실행 기록 단계가 네 개다(⑥, 기능명세서 3.6).
 * 어긋난 항목을 모두 모아 돌려준다(빈 목록 = 통과). 문구에는 글·이슈 ID와 건수만 넣고 본문·원본 리뷰 ID는 넣지 않는다.
 * DB는 읽기만 한다.
 */
@Component
public class SeedVerifier {

	/** 시연 이슈 이름(seed-plan.csv의 expected, seed-plan-summary.md ③). */
	static final String DEMO_ISSUE_NAME = "타이틀 복귀 오류";
	/** NFR-07 ①의 지시문이 든 가상 문의(seed-plan.csv). */
	static final String INJECTED_POST_ID = "Q-009";
	static final String SUMMARY_FILE = "seed-plan-summary.md";
	static final int MAX_LISTED_IDS = 20;

	private static final Pattern SECTION_3 = Pattern.compile("^##\\s*③");
	private static final Pattern NEXT_SECTION = Pattern.compile("^##\\s");
	private static final Pattern BASE_DATE = Pattern.compile("기준일\\s*(\\d{4}-\\d{2}-\\d{2})");
	private static final Pattern COUNT_ROW = Pattern
			.compile("^\\|\\s*(JP|KR)\\s*\\|\\s*(\\d+)\\s*\\|\\s*(\\d+)\\s*\\|\\s*(\\d+)\\s*\\|\\s*(\\d+)\\s*\\|");

	private final JdbcTemplate jdbc;
	private final OpsProperties ops;
	private final FixedSnapshotProvider snapshots;
	private final VisibleStateService visibleStates;

	public SeedVerifier(JdbcTemplate jdbc, OpsProperties ops, FixedSnapshotProvider snapshots,
			VisibleStateService visibleStates) {
		this.jdbc = jdbc;
		this.ops = ops;
		this.snapshots = snapshots;
		this.visibleStates = visibleStates;
	}

	/** ops.seed-plan-file과 같은 폴더의 seed-plan-summary.md로 검사한다. */
	public List<String> verify() {
		return verify(planFile(), summaryFile());
	}

	public List<String> verify(Path planFile, Path summaryFile) {
		snapshots.invalidateAll();
		List<String> failures = new ArrayList<>();
		checkMembership(failures);
		checkResultValues(failures);
		checkInitialPostsJudged(failures);
		checkTickets(failures);
		checkRealPostsNotSynthetic(failures);
		checkOnePendingPerIssue(failures);
		checkPendingPosts(failures);
		checkPrepCards(failures);
		Optional<String> demoIssue;
		try {
			demoIssue = demoIssueId(planFile);
		} catch (IllegalStateException e) {
			failures.add("NFR-07·EV-04: " + e.getMessage());
			return failures;
		}
		checkInjectedPost(demoIssue, failures);
		failures.addAll(ev04(demoIssue, summaryFile));
		return failures;
	}

	/** EV-04만 검사한다. */
	public List<String> verifyEv04() {
		snapshots.invalidateAll();
		try {
			return ev04(demoIssueId(planFile()), summaryFile());
		} catch (IllegalStateException e) {
			return List.of("EV-04: " + e.getMessage());
		}
	}

	/** 시연 이슈의 집계(초기 소속 기준). 시연 이슈를 찾지 못하면 빈 값. */
	public Optional<IssueAggregate> demoIssueAggregate() {
		snapshots.invalidateAll();
		return demoIssueId(planFile()).map(this::aggregate);
	}

	// ---------------------------------------------------------------- 검사

	private void checkMembership(List<String> failures) {
		jdbc.query("select j.post_id, j.result, j.issue_id, m.issue_id as member_issue from post_judgment j "
				+ "join post p on p.id = j.post_id left join issue_membership m on m.post_id = j.post_id "
				+ "where p.seed_role = 'INITIAL' and j.result in ('ATTACHED', 'NEW_ISSUE') "
				+ "and (m.issue_id is null or j.issue_id is null or m.issue_id <> j.issue_id) order by j.post_id",
				rs -> {
					String member = rs.getString("member_issue");
					failures.add("판정과 소속이 다름: 글 " + rs.getString("post_id") + "의 판정은 " + rs.getString("result")
							+ "(" + rs.getString("issue_id") + ")인데 소속 행이 "
							+ (member == null ? "없음" : member + "임"));
				});
		jdbc.query("select m.post_id, m.issue_id, p.seed_role, j.result from issue_membership m "
				+ "join post p on p.id = m.post_id left join post_judgment j on j.post_id = m.post_id "
				+ "where p.seed_role <> 'INITIAL' or j.result is null or j.result not in ('ATTACHED', 'NEW_ISSUE') "
				+ "order by m.post_id", rs -> {
					String result = rs.getString("result");
					failures.add("판정과 소속이 다름: 글 " + rs.getString("post_id") + "(" + rs.getString("seed_role")
							+ ")에 소속 행(" + rs.getString("issue_id") + ")이 있는데 판정은 "
							+ (result == null ? "없음" : result));
				});
	}

	private void checkResultValues(List<String> failures) {
		jdbc.query("select post_id, result from post_judgment "
				+ "where result not in ('ATTACHED', 'NEW_ISSUE', 'HOLD', 'NOT_GROUPED') order by post_id",
				rs -> {
					failures.add("저장할 수 없는 판정 값: 글 " + rs.getString("post_id") + " = " + rs.getString("result"));
				});
	}

	private void checkInitialPostsJudged(List<String> failures) {
		List<String> ids = jdbc.queryForList("select p.id from post p where p.seed_role = 'INITIAL' "
				+ "and not exists (select 1 from post_judgment j where j.post_id = p.id) "
				+ "order by p.seed_order asc nulls last, p.id", String.class);
		if (!ids.isEmpty()) {
			failures.add("판정이 없는 초기 글 " + ids.size() + "건: " + listed(ids));
		}
	}

	private void checkTickets(List<String> failures) {
		List<String> ids = jdbc.queryForList("select i.id from issue i where i.origin = 'FIXED' "
				+ "and exists (select 1 from issue_membership m where m.issue_id = i.id) "
				+ "and not exists (select 1 from draft d where d.issue_id = i.id and d.kind = 'TICKET') order by i.id",
				String.class);
		for (String id : ids) {
			failures.add("이슈 " + id + ": 글이 있는데 티켓 초안이 없음");
		}
	}

	private void checkRealPostsNotSynthetic(List<String> failures) {
		List<String> ids = jdbc.queryForList(
				"select id from post where channel in ('REVIEW', 'CUSTOM') and synthetic order by id", String.class);
		if (!ids.isEmpty()) {
			failures.add("실제 리뷰·직접 입력 글에 가상 표시가 있음(NFR-03) " + ids.size() + "건: " + listed(ids));
		}
	}

	private void checkOnePendingPerIssue(List<String> failures) {
		jdbc.query("select j.issue_id, string_agg(j.post_id, ', ' order by j.post_id) as post_ids from post_judgment j "
				+ "join post p on p.id = j.post_id where p.seed_role = 'PENDING' and j.result = 'ATTACHED' "
				+ "and j.issue_id is not null group by j.issue_id having count(*) > 1 order by j.issue_id", rs -> {
					failures.add("이슈 " + rs.getString("issue_id") + ": 붙는 재생 대기 글이 두 건 이상("
							+ rs.getString("post_ids") + ")");
				});
	}

	/** ⑤: 재생 대기 글마다 판정과 실행 기록, PENDING_REPLAY 이슈마다 티켓 초안. */
	private void checkPendingPosts(List<String> failures) {
		List<String> noJudgment = jdbc.queryForList("select p.id from post p where p.seed_role = 'PENDING' "
				+ "and not exists (select 1 from post_judgment j where j.post_id = p.id) order by p.id", String.class);
		if (!noJudgment.isEmpty()) {
			failures.add("판정이 없는 재생 대기 글 " + noJudgment.size() + "건: " + listed(noJudgment));
		}
		List<String> noRun = jdbc.queryForList("select p.id from post p where p.seed_role = 'PENDING' "
				+ "and exists (select 1 from post_judgment j where j.post_id = p.id) "
				+ "and not exists (select 1 from run r where r.post_id = p.id) order by p.id", String.class);
		if (!noRun.isEmpty()) {
			failures.add("실행 기록이 없는 재생 대기 글 " + noRun.size() + "건: " + listed(noRun));
		}
		for (String id : jdbc.queryForList("select i.id from issue i where i.origin = 'PENDING_REPLAY' "
				+ "and not exists (select 1 from draft d where d.issue_id = i.id and d.kind = 'TICKET') order by i.id",
				String.class)) {
			failures.add("이슈 " + id + ": 재생 대기 글이 만든 이슈인데 티켓 초안이 없음");
		}
	}

	/** ⑥: 예정 업데이트마다 준비 카드(항목 1개 이상, "예측" 없음, 실행 기록 단계 4개). */
	private void checkPrepCards(List<String> failures) {
		for (String id : jdbc.queryForList("select u.id from app_update u "
				+ "left join release_note n on n.update_id = u.id and not n.superseded "
				+ "left join prep_card c on c.release_note_id = n.id where u.planned and c.id is null order by u.id",
				String.class)) {
			failures.add("예정 업데이트 " + id + ": 준비 카드가 없음");
		}
		for (String id : jdbc.queryForList("select c.id from prep_card c where not exists "
				+ "(select 1 from prep_card_item i where i.card_id = c.id) order by c.id", String.class)) {
			failures.add("준비 카드 " + id + ": 항목이 없음");
		}
		for (String id : jdbc.queryForList("select distinct i.card_id from prep_card_item i "
				+ "where i.narrative::text like '%예측%' or coalesce(i.basis_reason, '') like '%예측%' "
				+ "order by i.card_id", String.class)) {
			failures.add("준비 카드 " + id + ": 저장된 문구에 금지 낱말 \"예측\"이 있음");
		}
		jdbc.query("select c.id, (select count(*) from run_step s where s.run_id = r.id) as steps "
				+ "from prep_card c left join run r on r.prep_card_id = c.id "
				+ "where r.id is null or (select count(*) from run_step s where s.run_id = r.id) <> 4 order by c.id",
				rs -> {
					failures.add("준비 카드 " + rs.getString("id") + ": 실행 기록의 단계가 네 개가 아님("
							+ rs.getInt("steps") + "개)");
				});
	}

	private void checkInjectedPost(Optional<String> demoIssue, List<String> failures) {
		if (demoIssue.isEmpty()) {
			return; // 시연 이슈가 없으면 EV-04가 실패로 알린다.
		}
		List<String> joined = jdbc.queryForList("select issue_id from issue_membership where post_id = ?",
				String.class, INJECTED_POST_ID);
		if (joined.contains(demoIssue.get())) {
			failures.add("NFR-07 ①: 지시문이 든 글 " + INJECTED_POST_ID + "가 시연 이슈 " + demoIssue.get() + "에 붙었음");
		}
	}

	private List<String> ev04(Optional<String> demoIssue, Path summaryFile) {
		if (demoIssue.isEmpty()) {
			return List.of("EV-04: 시연 이슈(" + DEMO_ISSUE_NAME + ")를 찾지 못했음. 확정표의 시연 이슈 글이 어느 이슈에도 붙지 않았다");
		}
		Expected expected;
		try {
			expected = readSummary(summaryFile);
		} catch (IllegalStateException e) {
			return List.of("EV-04: " + e.getMessage());
		}
		IssueAggregate agg = aggregate(demoIssue.get());
		List<String> failures = new ArrayList<>();
		if (agg.baseUpdate() == null || !expected.baseDate().equals(agg.baseUpdate().baseDate())) {
			failures.add("EV-04: 시연 이슈 " + demoIssue.get() + "의 기준일이 다름. 요약 " + expected.baseDate() + ", 코드 "
					+ (agg.baseUpdate() == null ? "기준 업데이트 없음" : agg.baseUpdate().baseDate()));
		}
		Map<Market, CountLine> lines = new HashMap<>();
		for (CountLine c : agg.counts()) {
			lines.put(c.market(), c);
		}
		expected.rows().forEach((market, want) -> {
			CountLine line = lines.get(market);
			if (line == null) {
				failures.add("EV-04: 시연 이슈 " + demoIssue.get() + "에 " + market + " 건수가 없음. 요약 " + want);
				return;
			}
			Counts got = new Counts(line.before().related(), line.before().total(), line.after().related(),
					line.after().total());
			if (!got.equals(want)) {
				failures.add("EV-04: 시연 이슈 " + demoIssue.get() + "의 " + market + " 값이 다름. 요약 " + want + ", 코드 " + got);
			}
		});
		return failures;
	}

	// ---------------------------------------------------------------- 도우미

	private Path planFile() {
		return Path.of(ops.seedPlanFile());
	}

	private Path summaryFile() {
		return planFile().resolveSibling(SUMMARY_FILE);
	}

	private IssueAggregate aggregate(String issueId) {
		String packageId = jdbc.queryForObject("select package_id from issue where id = ?", String.class, issueId);
		FixedSnapshot s = snapshots.get(packageId);
		return IssueAggregator.aggregate(issueId, VisibleState.basis(s), s, visibleStates.rules());
	}

	/** 확정표에서 expected가 시연 이슈인 글들이 가장 많이 붙은 이슈(같으면 ID가 작은 쪽). 없으면 빈 값. */
	private Optional<String> demoIssueId(Path planFile) {
		List<String> demoPostIds = demoPostIds(planFile);
		if (demoPostIds.isEmpty()) {
			return Optional.empty();
		}
		Map<String, Integer> byIssue = new LinkedHashMap<>();
		for (String postId : demoPostIds) {
			for (String issueId : jdbc.queryForList("select issue_id from issue_membership where post_id = ?",
					String.class, postId)) {
				byIssue.merge(issueId, 1, Integer::sum);
			}
		}
		return byIssue.entrySet().stream()
				.sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
				.map(Map.Entry::getKey).findFirst();
	}

	/** 확정표의 시연 이슈 글을 내부 글 ID로. 문의는 post_ref가 글 ID, 리뷰는 post.source_ref로 잇는다. */
	private List<String> demoPostIds(Path planFile) {
		Map<String, String> idBySourceRef = new HashMap<>();
		jdbc.query("select id, source_ref from post where source_ref is not null",
				rs -> {
					idBySourceRef.put(rs.getString("source_ref"), rs.getString("id"));
				});
		List<String> ids = new ArrayList<>();
		try (CSVParser parser = CSVParser.parse(planFile, StandardCharsets.UTF_8,
				CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).setIgnoreEmptyLines(true).get())) {
			for (CSVRecord r : parser) {
				if (!DEMO_ISSUE_NAME.equals(r.get("expected").strip())) {
					continue;
				}
				String ref = r.get("post_ref").strip();
				String id = "REVIEW".equals(r.get("channel").strip()) ? idBySourceRef.get(ref) : ref;
				if (id != null) {
					ids.add(id);
				}
			}
		} catch (IOException | IllegalArgumentException e) {
			throw new IllegalStateException("확정표를 읽지 못했음: " + planFile.getFileName());
		}
		return ids;
	}

	record Counts(int beforeRelated, int beforeTotal, int afterRelated, int afterTotal) {
		@Override
		public String toString() {
			return "전 " + beforeRelated + "/" + beforeTotal + " → 후 " + afterRelated + "/" + afterTotal;
		}
	}

	record Expected(LocalDate baseDate, Map<Market, Counts> rows) {
	}

	/** seed-plan-summary.md ③에서 기준일과 마켓별 네 값을 읽는다. */
	static Expected readSummary(Path file) {
		List<String> lines;
		try {
			lines = Files.readAllLines(file, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new IllegalStateException("요약 파일을 읽지 못했음: " + file.getFileName());
		}
		boolean inSection = false;
		LocalDate baseDate = null;
		Map<Market, Counts> rows = new LinkedHashMap<>();
		for (String line : lines) {
			if (SECTION_3.matcher(line).find()) {
				inSection = true;
				continue;
			}
			if (inSection && NEXT_SECTION.matcher(line).find()) {
				break;
			}
			if (!inSection) {
				continue;
			}
			Matcher d = BASE_DATE.matcher(line);
			if (baseDate == null && d.find()) {
				baseDate = LocalDate.parse(d.group(1));
			}
			Matcher m = COUNT_ROW.matcher(line);
			if (m.find()) {
				rows.put(Market.valueOf(m.group(1)), new Counts(Integer.parseInt(m.group(2)),
						Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5))));
			}
		}
		if (baseDate == null || rows.isEmpty()) {
			throw new IllegalStateException("요약 파일 ③에서 기준일과 마켓별 네 값을 찾지 못했음: " + file.getFileName());
		}
		return new Expected(baseDate, rows);
	}

	private static String listed(List<String> ids) {
		if (ids.size() <= MAX_LISTED_IDS) {
			return String.join(", ", ids);
		}
		return String.join(", ", ids.subList(0, MAX_LISTED_IDS)) + " 외 " + (ids.size() - MAX_LISTED_IDS) + "건";
	}
}
