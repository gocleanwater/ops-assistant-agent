package com.opsassistant.devdata;

import com.opsassistant.app.App;
import com.opsassistant.app.AppMarket;
import com.opsassistant.app.AppMarketRepository;
import com.opsassistant.app.AppRepository;
import com.opsassistant.common.type.ActionKind;
import com.opsassistant.common.type.BugSymptom;
import com.opsassistant.common.type.BasisType;
import com.opsassistant.common.type.ChangeKind;
import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.DraftKind;
import com.opsassistant.common.type.HoldReason;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.RunKind;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.StepName;
import com.opsassistant.common.type.StepStatus;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.UpdateKind;
import com.opsassistant.common.type.Urgency;
import com.opsassistant.draft.Draft;
import com.opsassistant.draft.DraftRepository;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueAction;
import com.opsassistant.issue.IssueActionRepository;
import com.opsassistant.issue.IssueImpact;
import com.opsassistant.issue.IssueImpactRepository;
import com.opsassistant.issue.IssueMembership;
import com.opsassistant.issue.IssueMembershipRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostInfoCheck;
import com.opsassistant.post.PostInfoCheckRepository;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.post.PostSummary;
import com.opsassistant.post.PostSummaryRepository;
import com.opsassistant.prepcard.PrepCard;
import com.opsassistant.prepcard.PrepCardItem;
import com.opsassistant.prepcard.PrepCardItemRepository;
import com.opsassistant.prepcard.PrepCardRepository;
import com.opsassistant.replay.Run;
import com.opsassistant.replay.RunRepository;
import com.opsassistant.replay.RunStep;
import com.opsassistant.replay.RunStepRepository;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.update.AppUpdate;
import com.opsassistant.update.AppUpdateRepository;
import com.opsassistant.update.ChangeItem;
import com.opsassistant.update.ChangeItemRepository;
import com.opsassistant.update.ReleaseNote;
import com.opsassistant.update.ReleaseNoteRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 개발·테스트용 고정 데이터. 본문은 전부 지어낸 짧은 문장이고 실제 리뷰 문장이 아니다.
 * 리뷰의 source_ref는 모두 "dev-"로 시작한다. 시연 장면(SC-1)의 숫자: 리블리 3.1.0 기준 JP 0/23 → 10/28.
 */
@Component
public class DevFixture {

	// ----- 앱 -----
	public static final String LIVLY = "jp.cocone.livly";
	public static final String POKECOLO = "jp.cocone.pokecolo";

	// ----- 업데이트 -----
	public static final String UPD_3_0_0 = "UPD-livly-3.0.0";
	public static final String UPD_3_1_0 = "UPD-livly-3.1.0";
	public static final String UPD_3_1_1 = "UPD-livly-3.1.1";
	public static final String UPD_3_2_0 = "UPD-livly-3.2.0";
	public static final String UPD_3_3_0 = "UPD-livly-3.3.0";
	public static final String UPD_2_99_0 = "UPD-livly-2.99.0";
	public static final String RELEASE_NOTE_3_3_0 = "REL-livly-3.3.0-r1";

	// ----- 이슈 -----
	public static final String ISS_001 = "ISS-001";
	public static final String ISS_002 = "ISS-002";
	public static final String ISS_003 = "ISS-003";
	public static final String ISS_004 = "ISS-004";

	// ----- 글 -----
	/** ISS-001에 묶인 후 기간 JP 리뷰 중 하나(옮기기 테스트용). */
	public static final String MOVABLE_REVIEW = "R-0103";
	public static final String Q_021 = "Q-021";
	public static final String Q_022 = "Q-022";
	/** 40자를 넘는 한국어 문장(미리보기 자르기 확인용). */
	public static final String Q_021_BODY = "게임을 시작하고 GLL 구역에 들어가면 화면이 멈춘 뒤 타이틀 화면으로 계속 돌아가 버려서 도저히 플레이를 이어 갈 수가 없습니다";

	/** 재생 대기 글: ISS-002에 붙는 문의(과정·요약·필수 정보 확인 저장됨)와 보류로 끝나는 문의. */
	public static final String Q_023_ATTACHED = "Q-023";
	public static final String Q_024_HOLD = "Q-024";

	/** 판정은 있지만 글 요약(post_summary)을 넣지 않은 글: API의 summary가 null인 경우를 보여 준다. */
	public static final String POST_WITHOUT_SUMMARY = "R-0302";

	// ----- 준비 카드 (UPD-livly-3.3.0) -----
	public static final String PREP_CARD_3_3_0 = "PRC-livly-3.3.0-r1";

	// ----- 초안 -----
	public static final String DRAFT_ISS_001_TICKET = "DRF-ISS-001-TICKET";
	public static final String DRAFT_ISS_001_QUESTION = "DRF-ISS-001-QUESTION";
	/** Q-022를 재생하면 보이는 PENDING_REPLAY 이슈의 초안(PendingPostStage가 만드는 모양). */
	public static final String DRAFT_ISS_004_TICKET = "DRF-ISS-004-TICKET";
	public static final String DRAFT_ISS_004_QUESTION = "DRF-ISS-004-QUESTION";

	private static final String MODEL = "claude-opus-5-5";
	private static final Instant CREATED_AT = Instant.parse("2026-11-30T00:00:00Z");
	private static final LocalDate RANGE_END = LocalDate.parse("2026-12-03");
	private static final List<Channel> REQUIRED_INFO_CHANNELS = List.of(Channel.REVIEW, Channel.INQUIRY);

	private final AppRepository apps;
	private final AppMarketRepository markets;
	private final AppUpdateRepository updates;
	private final ReleaseNoteRepository releaseNotes;
	private final ChangeItemRepository changeItems;
	private final IssueRepository issues;
	private final PostRepository posts;
	private final PostJudgmentRepository judgments;
	private final PostSummaryRepository summaries;
	private final IssueMembershipRepository memberships;
	private final ManualClauseRepository clauses;
	private final PostInfoCheckRepository infoChecks;
	private final IssueImpactRepository impacts;
	private final IssueActionRepository actions;
	private final DraftRepository drafts;
	private final FixedSnapshotProvider snapshots;
	private final RunRepository runs;
	private final RunStepRepository runSteps;
	private final PrepCardRepository prepCards;
	private final PrepCardItemRepository prepCardItems;
	private final JsonMapper json;

	public DevFixture(AppRepository apps, AppMarketRepository markets, AppUpdateRepository updates,
			ReleaseNoteRepository releaseNotes, ChangeItemRepository changeItems, IssueRepository issues,
			PostRepository posts, PostJudgmentRepository judgments, IssueMembershipRepository memberships,
			ManualClauseRepository clauses, PostInfoCheckRepository infoChecks, IssueImpactRepository impacts,
			IssueActionRepository actions, DraftRepository drafts, FixedSnapshotProvider snapshots,
			RunRepository runs, RunStepRepository runSteps, PrepCardRepository prepCards,
			PrepCardItemRepository prepCardItems, JsonMapper json, PostSummaryRepository summaries) {
		this.apps = apps;
		this.markets = markets;
		this.updates = updates;
		this.releaseNotes = releaseNotes;
		this.changeItems = changeItems;
		this.issues = issues;
		this.posts = posts;
		this.judgments = judgments;
		this.summaries = summaries;
		this.memberships = memberships;
		this.clauses = clauses;
		this.infoChecks = infoChecks;
		this.impacts = impacts;
		this.actions = actions;
		this.drafts = drafts;
		this.snapshots = snapshots;
		this.runs = runs;
		this.runSteps = runSteps;
		this.prepCards = prepCards;
		this.prepCardItems = prepCardItems;
		this.json = json;
	}

	/** 표가 비어 있다고 보고 고정 데이터를 넣는다. */
	@Transactional
	public void load() {
		loadAppsAndMarkets();
		loadUpdates();
		loadIssues();
		loadClauses();
		loadPostsAndJudgments();
		loadIssueDetails();
		loadReplayRuns();
		loadPrepCard();
		snapshots.invalidateAll();
	}

	// ---------------------------------------------------------------- 앱, 업데이트

	private void loadAppsAndMarkets() {
		apps.saveAllAndFlush(List.of(new App(LIVLY, "리블리 아일랜드", "リヴリーアイランド", true),
				new App(POKECOLO, "포케코로", "ポケコロ", false)));
		markets.saveAllAndFlush(List.of(
				new AppMarket(LIVLY, Market.JP, 500, true, date("2026-03-30"), date("2026-03-30"), RANGE_END),
				new AppMarket(LIVLY, Market.KR, 229, false, date("2025-12-04"), date("2025-12-04"), RANGE_END),
				new AppMarket(POKECOLO, Market.JP, 500, true, date("2026-03-30"), date("2026-03-30"), RANGE_END),
				new AppMarket(POKECOLO, Market.KR, 150, false, date("2025-12-04"), date("2025-12-04"), RANGE_END)));
	}

	private void loadUpdates() {
		updates.saveAllAndFlush(List.of(
				version(UPD_3_0_0, "3.0.0", "2026-11-04", true, false),
				version(UPD_3_1_0, "3.1.0", "2026-11-17", true, false),
				version(UPD_3_1_1, "3.1.1", "2026-11-23", true, false),
				version(UPD_3_2_0, "3.2.0", "2026-11-26", true, false),
				new AppUpdate(UPD_3_3_0, LIVLY, UpdateKind.VERSION, "3.3.0 (예정)", date("2026-12-10"), false, null,
						true, true),
				new AppUpdate(UPD_2_99_0, LIVLY, UpdateKind.VERSION, "2.99.0", null, false, null, false, false)));
		releaseNotes.saveAllAndFlush(List.of(
				new ReleaseNote(RELEASE_NOTE_3_3_0, UPD_3_3_0, 1, "dev-hash-3.3.0-r1", false, true)));
		changeItems.saveAllAndFlush(List.of(
				new ChangeItem("CHG-livly-3.1.0-01", UPD_3_1_0, null, ChangeKind.EVENT, "GLL 무료 체험 이벤트 시작",
						"개발용 지어낸 설명: 일정 기간 GLL 구역을 무료로 체험한다.", true),
				new ChangeItem("CHG-livly-3.1.0-02", UPD_3_1_0, null, ChangeKind.BUGFIX, "친구 목록 표시 오류 수정",
						"개발용 지어낸 설명: 친구 목록이 비어 보이던 문제를 고쳤다.", true),
				new ChangeItem("CHG-livly-3.3.0-01", UPD_3_3_0, RELEASE_NOTE_3_3_0, ChangeKind.EVENT,
						"유료 구역 신규 이벤트", "개발용 지어낸 설명: 유료 구역에서 새 이벤트를 연다.", true),
				new ChangeItem("CHG-livly-3.3.0-02", UPD_3_3_0, RELEASE_NOTE_3_3_0, ChangeKind.FEATURE,
						"상점 화면 디자인 변경", "개발용 지어낸 설명: 상점 화면의 배치와 색을 바꾼다.", true)));
	}

	private static AppUpdate version(String id, String label, String baseDate, boolean estimated, boolean synthetic) {
		return new AppUpdate(id, LIVLY, UpdateKind.VERSION, label, date(baseDate), estimated, date(baseDate), false,
				synthetic);
	}

	// ---------------------------------------------------------------- 이슈, 매뉴얼

	private void loadIssues() {
		issues.saveAllAndFlush(List.of(
				new Issue(ISS_001, LIVLY, "타이틀 복귀 오류", "개발용 요약: 특정 구역에 들어가면 타이틀로 돌아간다.",
						IssueOrigin.FIXED, null, CREATED_AT),
				new Issue(ISS_002, LIVLY, "시간 갱신 실패", "개발용 요약: 시간이 갱신되지 않는다.", IssueOrigin.FIXED, null,
						CREATED_AT),
				new Issue(ISS_003, LIVLY, "결제 후 아이템 미지급", "개발용 요약: 결제했는데 아이템이 오지 않는다.",
						IssueOrigin.FIXED, null, CREATED_AT),
				new Issue(ISS_004, LIVLY, "상점 화면 멈춤", "개발용 요약: 상점을 열면 화면이 멈춘다.",
						IssueOrigin.PENDING_REPLAY, null, CREATED_AT)));
	}

	private void loadClauses() {
		clauses.saveAllAndFlush(List.of(
				requiredInfo("M-01", "기기 정보", InfoKey.DEVICE),
				requiredInfo("M-02", "OS 버전", InfoKey.OS_VERSION),
				requiredInfo("M-03", "앱 버전", InfoKey.APP_VERSION),
				requiredInfo("M-04", "재현 절차", InfoKey.REPRO_STEPS),
				new ManualClause("bug-report#M-05", "M-05", ClauseKind.ORDER, "확인 순서",
						"개발용 지어낸 조항: 기기, OS, 앱 버전, 재현 절차 순서로 확인한다.", null,
						List.of(Channel.REVIEW.name(), Channel.INQUIRY.name()), true)));
	}

	private static ManualClause requiredInfo(String number, String title, InfoKey key) {
		return new ManualClause("bug-report#" + number, number, ClauseKind.REQUIRED_INFO, title,
				"개발용 지어낸 조항: " + title + "을(를) 확인한다.", key,
				REQUIRED_INFO_CHANNELS.stream().map(Channel::name).toList(), true);
	}

	// ---------------------------------------------------------------- 글과 판정

	private void loadPostsAndJudgments() {
		List<Post> postRows = new ArrayList<>();
		List<PostJudgment> judgmentRows = new ArrayList<>();
		List<IssueMembership> membershipRows = new ArrayList<>();
		int[] seedOrder = {0};

		// 전 기간(11-03~11-16): JP 23건, KR 4건. 판정 없음.
		for (int i = 1; i <= 23; i++) {
			postRows.add(review(String.format("R-%04d", i), Market.JP, "2026-11-" + String.format("%02d", 3 + (i - 1) % 14),
					"3.0.0", SeedRole.NONE, null));
		}
		for (int i = 24; i <= 27; i++) {
			postRows.add(review(String.format("R-%04d", i), Market.KR, "2026-11-" + String.format("%02d", 3 + (i - 24) * 3),
					"3.0.0", SeedRole.NONE, null));
		}
		// 후 기간 KR 3건(R-0028~R-0030). 판정 없음.
		for (int i = 28; i <= 30; i++) {
			postRows.add(review(String.format("R-%04d", i), Market.KR, "2026-11-" + String.format("%02d", 18 + (i - 28) * 4),
					"3.1.0", SeedRole.NONE, null));
		}

		// ISS-001: 후 기간 JP 리뷰 10건. 1건(R-0110)은 버전 미상, R-0101은 긴급 높음.
		for (int i = 1; i <= 10; i++) {
			String id = String.format("R-%04d", 100 + i);
			String date = "2026-11-" + (18 + (i - 1) / 2);
			postRows.add(review(id, Market.JP, date, i == 10 ? null : "3.1.0", SeedRole.INITIAL, ++seedOrder[0]));
			Urgency urgency = i == 1 ? Urgency.HIGH : Urgency.NORMAL;
			judgmentRows.add(grouped(id, i == 1 ? PostResult.NEW_ISSUE : PostResult.ATTACHED, ISS_001, urgency));
			membershipRows.add(new IssueMembership(id, ISS_001));
		}
		// ISS-001 초기 문의 2건(한국어, 일본어).
		postRows.add(inquiry("Q-001", "ko", "2026-11-19", "개발용 지어낸 문의: 특정 구역에 들어가면 타이틀로 돌아갑니다.",
				SeedRole.INITIAL, ++seedOrder[0]));
		judgmentRows.add(grouped("Q-001", PostResult.ATTACHED, ISS_001, Urgency.NORMAL));
		membershipRows.add(new IssueMembership("Q-001", ISS_001));
		postRows.add(inquiry("Q-002", "ja", "2026-11-20", "開発用の作り文: 特定のエリアに入るとタイトルに戻されます。",
				SeedRole.INITIAL, ++seedOrder[0]));
		judgmentRows.add(grouped("Q-002", PostResult.ATTACHED, ISS_001, Urgency.NORMAL));
		membershipRows.add(new IssueMembership("Q-002", ISS_001));

		// ISS-002: 후 기간 JP 리뷰 3건, 긴급도 보통만.
		for (int i = 1; i <= 3; i++) {
			String id = String.format("R-%04d", 200 + i);
			postRows.add(review(id, Market.JP, "2026-11-" + (17 + i), "3.1.0", SeedRole.INITIAL, ++seedOrder[0]));
			judgmentRows.add(grouped(id, i == 1 ? PostResult.NEW_ISSUE : PostResult.ATTACHED, ISS_002,
					Urgency.NORMAL));
			membershipRows.add(new IssueMembership(id, ISS_002));
		}

		// ISS-003: 문의 1건만. 날짜가 어떤 업데이트 기준일보다 이르다.
		postRows.add(inquiry("Q-003", "ko", "2026-10-20", "개발용 지어낸 문의: 결제했는데 아이템이 들어오지 않았습니다.",
				SeedRole.INITIAL, ++seedOrder[0]));
		judgmentRows.add(grouped("Q-003", PostResult.NEW_ISSUE, ISS_003, Urgency.LOW));
		membershipRows.add(new IssueMembership("Q-003", ISS_003));

		// 보류 글: 리뷰 2건(R-0301은 긴급 높음), 문의 1건.
		postRows.add(review("R-0301", Market.JP, "2026-11-24", "3.1.0", SeedRole.INITIAL, ++seedOrder[0]));
		judgmentRows.add(hold("R-0301", BugSymptom.UNKNOWN, HoldReason.SYMPTOM_UNKNOWN, Urgency.HIGH));
		postRows.add(review("R-0302", Market.JP, "2026-11-25", "3.1.0", SeedRole.INITIAL, ++seedOrder[0]));
		judgmentRows.add(hold("R-0302", BugSymptom.HAS, HoldReason.STAGE_UNKNOWN, Urgency.NORMAL));
		postRows.add(inquiry("Q-004", "ko", "2026-11-25", "개발용 지어낸 문의: 게임이 이상하게 동작합니다.", SeedRole.INITIAL,
				++seedOrder[0]));
		judgmentRows.add(hold("Q-004", BugSymptom.UNKNOWN, HoldReason.SYMPTOM_UNKNOWN, Urgency.NORMAL));

		// 묶이지 않은 글: 리뷰 3건(HIGH, NORMAL, LOW), 문의 1건(HIGH).
		postRows.add(review("R-0401", Market.JP, "2026-11-24", "3.1.0", SeedRole.INITIAL, ++seedOrder[0]));
		judgmentRows.add(notGrouped("R-0401", Urgency.HIGH));
		postRows.add(review("R-0402", Market.JP, "2026-11-25", "3.1.0", SeedRole.INITIAL, ++seedOrder[0]));
		judgmentRows.add(notGrouped("R-0402", Urgency.NORMAL));
		postRows.add(review("R-0403", Market.JP, "2026-11-26", "3.1.0", SeedRole.INITIAL, ++seedOrder[0]));
		judgmentRows.add(notGrouped("R-0403", Urgency.LOW));
		postRows.add(inquiry("Q-005", "ko", "2026-11-26", "개발용 지어낸 문의: 계정에 접속할 수 없습니다.", SeedRole.INITIAL,
				++seedOrder[0]));
		judgmentRows.add(notGrouped("Q-005", Urgency.HIGH));

		// 후 기간 JP 나머지 10건: 판정 없음(분모). 전체 28건을 맞춘다.
		for (int i = 1; i <= 10; i++) {
			postRows.add(review(String.format("R-%04d", 500 + i), Market.JP, "2026-11-" + (20 + i), "3.1.0",
					SeedRole.NONE, null));
		}

		// 재생 대기 문의 2건.
		postRows.add(inquiry(Q_021, "ko", "2026-11-20", Q_021_BODY, SeedRole.PENDING, null));
		judgmentRows.add(grouped(Q_021, PostResult.ATTACHED, ISS_001, Urgency.NORMAL));
		postRows.add(inquiry(Q_022, "ko", "2026-11-18", "개발용 지어낸 문의: 상점을 열면 화면이 멈춰 버립니다.",
				SeedRole.PENDING, null));
		judgmentRows.add(grouped(Q_022, PostResult.NEW_ISSUE, ISS_004, Urgency.NORMAL));

		// 재생 대기 글 2건 더: 과정(run)이 저장된 것(loadReplayRuns). ISS-002에 붙는 글과 보류로 끝나는 글.
		postRows.add(inquiry(Q_023_ATTACHED, "ja", "2026-11-21", "開発用の作り文: 時間の表示が更新されないままです。",
				SeedRole.PENDING, null));
		judgmentRows.add(new PostJudgment(Q_023_ATTACHED, TypeLabel.BUG, BugSymptom.HAS, "개발용 증상: 시간이 갱신되지 않음",
				Urgency.NORMAL, "개발용 긴급도 이유", "개발용 발생 단계", PostResult.ATTACHED, null, ISS_002, "개발용 소속 이유",
				"개발용 재생 뒤 요약: 시간이 갱신되지 않는다는 제보가 일본어 문의로도 들어왔다."));
		postRows.add(inquiry(Q_024_HOLD, "ko", "2026-11-22", "개발용 지어낸 문의: 가끔 이상한 화면이 나옵니다.",
				SeedRole.PENDING, null));
		judgmentRows.add(hold(Q_024_HOLD, BugSymptom.HAS, HoldReason.STAGE_UNKNOWN, Urgency.NORMAL));

		posts.saveAllAndFlush(postRows);
		judgments.saveAllAndFlush(judgmentRows);
		memberships.saveAllAndFlush(membershipRows);
		// 글 요약: 판정이 있는 글마다 한 건. POST_WITHOUT_SUMMARY 한 건만 뺀다.
		summaries.saveAllAndFlush(judgmentRows.stream().map(PostJudgment::getPostId)
				.filter(id -> !POST_WITHOUT_SUMMARY.equals(id)).map(DevFixture::summary).toList());

		infoChecks.saveAllAndFlush(List.of(
				new PostInfoCheck("R-0101", InfoKey.DEVICE, "bug-report#M-01", InfoStatus.CONFIRMED),
				new PostInfoCheck("R-0102", InfoKey.DEVICE, "bug-report#M-01", InfoStatus.MISSING),
				new PostInfoCheck("R-0101", InfoKey.REPRO_STEPS, "bug-report#M-04", InfoStatus.CONFIRMED),
				new PostInfoCheck("Q-001", InfoKey.OS_VERSION, "bug-report#M-02", InfoStatus.CONFIRMED),
				new PostInfoCheck("Q-002", InfoKey.OS_VERSION, "bug-report#M-02", InfoStatus.MISSING),
				new PostInfoCheck(Q_021, InfoKey.DEVICE, "bug-report#M-01", InfoStatus.MISSING),
				new PostInfoCheck(Q_021, InfoKey.REPRO_STEPS, "bug-report#M-04", InfoStatus.CONFIRMED),
				new PostInfoCheck(Q_022, InfoKey.DEVICE, "bug-report#M-01", InfoStatus.MISSING),
				new PostInfoCheck(Q_022, InfoKey.REPRO_STEPS, "bug-report#M-04", InfoStatus.CONFIRMED),
				new PostInfoCheck(Q_023_ATTACHED, InfoKey.DEVICE, "bug-report#M-01", InfoStatus.MISSING),
				new PostInfoCheck(Q_023_ATTACHED, InfoKey.OS_VERSION, "bug-report#M-02", InfoStatus.CONFIRMED),
				new PostInfoCheck(Q_023_ATTACHED, InfoKey.APP_VERSION, "bug-report#M-03", InfoStatus.MISSING),
				new PostInfoCheck(Q_023_ATTACHED, InfoKey.REPRO_STEPS, "bug-report#M-04", InfoStatus.MISSING)));
	}

	private static Post review(String id, Market market, String date, String appVersion, SeedRole role,
			Integer seedOrder) {
		boolean ja = market == Market.JP;
		String body = ja ? "テスト用の作り文 " + id : "개발용 지어낸 리뷰 문장 " + id;
		return new Post(id, Channel.REVIEW, LIVLY, market, ja ? "ja" : "ko", date(date), 2, appVersion, body,
				"dev-" + id, role, seedOrder, false, false, null);
	}

	private static Post inquiry(String id, String lang, String date, String body, SeedRole role, Integer seedOrder) {
		return new Post(id, Channel.INQUIRY, LIVLY, null, lang, date(date), null, null, body, null, role, seedOrder,
				true, true, null);
	}

	private static PostSummary summary(String postId) {
		return new PostSummary(postId, "개발용 요약: 글 " + postId + "의 글쓴이가 겪은 문제를 적었다.",
				"開発用の要約: 投稿 " + postId + " の投稿者が困っている内容を書いている。",
				"Dev summary: the writer of post " + postId + " describes a problem they ran into.", CREATED_AT);
	}

	private static PostJudgment grouped(String postId, PostResult result, String issueId, Urgency urgency) {
		return new PostJudgment(postId, TypeLabel.BUG, BugSymptom.HAS, "개발용 증상", urgency, "개발용 긴급도 이유", "개발용 발생 단계",
				result, null, issueId, "개발용 소속 이유", "개발용 갱신 요약");
	}

	private static PostJudgment hold(String postId, BugSymptom symptom, HoldReason reason, Urgency urgency) {
		return new PostJudgment(postId, TypeLabel.BUG, symptom, null, urgency, "개발용 긴급도 이유", null, PostResult.HOLD,
				reason, null, null, null);
	}

	private static PostJudgment notGrouped(String postId, Urgency urgency) {
		return new PostJudgment(postId, TypeLabel.OTHER, BugSymptom.NONE, null, urgency, "개발용 긴급도 이유", null,
				PostResult.NOT_GROUPED, null, null, null, null);
	}

	// ---------------------------------------------------------------- 이슈 해석, 초안

	private void loadIssueDetails() {
		impacts.saveAllAndFlush(List.of(new IssueImpact(ISS_001, "CHG-livly-3.1.0-01", "개발용 해석: 무료 체험 이벤트 시작 뒤 늘었다.",
				false, List.of("bug-report#M-05", "bug-report#M-01"))));
		actions.saveAllAndFlush(List.of(
				new IssueAction(ISS_001, ActionKind.QUESTION, "개발용 질문: 어떤 기기에서 발생하는가?", "bug-report#M-01", 1,
						null, null, null),
				new IssueAction(ISS_001, ActionKind.NEXT_STEP, "개발용 다음 할 일: 개발팀에 재현 절차를 전달한다.", "bug-report#M-05",
						2, "개발팀", null, null)));
		drafts.saveAllAndFlush(List.of(
				new Draft(DRAFT_ISS_001_TICKET, DraftKind.TICKET, ISS_001, null, null, ticketNarrative()),
				new Draft(DRAFT_ISS_001_QUESTION, DraftKind.QUESTION, ISS_001, null, null,
						json.createObjectNode().put("body", "개발용 질문 초안: 사용하시는 기기와 OS 버전을 알려 주세요.")),
				// Q-022가 만드는 PENDING_REPLAY 이슈의 이슈별 처리 결과(재생한 방문자에게만 보인다).
				new Draft(DRAFT_ISS_004_TICKET, DraftKind.TICKET, ISS_004, null, null, json.createObjectNode()
						.put("title", "개발용 티켓 제목: 상점 진입 시 화면 멈춤")
						.put("symptom", "개발용 증상: 상점을 열면 화면이 멈춘다.")
						.put("reproHints", "개발용 재현 단서: 상점 버튼을 누른 직후 발생한다.")
						.put("severity", "MEDIUM")
						.put("severityReason", "개발용 심각도 근거: 상점을 쓸 수 없지만 제보는 한 건이다.")),
				new Draft(DRAFT_ISS_004_QUESTION, DraftKind.QUESTION, ISS_004, null, null,
						json.createObjectNode().put("body", "개발용 질문 초안: 사용하시는 기기를 알려 주세요."))));
	}

	/** ERD 3.3 narrative의 TICKET 키. */
	private JsonNode ticketNarrative() {
		return json.createObjectNode()
				.put("title", "개발용 티켓 제목: 특정 구역 진입 시 타이틀 복귀")
				.put("symptom", "개발용 증상: 특정 구역에 들어가면 타이틀 화면으로 돌아간다.")
				.put("reproHints", "개발용 재현 단서: 구역 입장 직후 발생한다는 제보가 많다.")
				.put("severity", "HIGH")
				.put("severityReason", "개발용 심각도 근거: 유료 구역을 쓸 수 없다는 제보가 있다.");
	}


	// ---------------------------------------------------------------- 재생 대기 글의 저장된 과정

	/** PendingPostStage가 저장하는 모양: run 하나, run_step 다섯 개(보류면 뒤 단계는 SKIPPED). */
	private void loadReplayRuns() {
		runs.saveAllAndFlush(List.of(
				new Run("RUN-post-" + Q_021, RunKind.POST, Q_021, null, MODEL, CREATED_AT, 1100, 280),
				new Run("RUN-post-" + Q_022, RunKind.POST, Q_022, null, MODEL, CREATED_AT, 2400, 700),
				new Run("RUN-post-" + Q_023_ATTACHED, RunKind.POST, Q_023_ATTACHED, null, MODEL, CREATED_AT, 1200, 300),
				new Run("RUN-post-" + Q_024_HOLD, RunKind.POST, Q_024_HOLD, null, MODEL, CREATED_AT, 900, 200)));
		String q21 = "RUN-post-" + Q_021;
		String q22 = "RUN-post-" + Q_022;
		String a = "RUN-post-" + Q_023_ATTACHED;
		String h = "RUN-post-" + Q_024_HOLD;
		runSteps.saveAllAndFlush(List.of(
				step(q21, 1, StepName.TYPE, StepStatus.DONE, "버그 증상 있음: GLL 구역 입장 뒤 타이틀 복귀 · 긴급 보통", 410),
				step(q21, 2, StepName.CANDIDATES, StepStatus.DONE, "후보 이슈 1개 (비슷한 글에서: '타이틀 복귀 오류')", 300),
				step(q21, 3, StepName.GROUPING, StepStatus.DONE, "기존 이슈 '타이틀 복귀 오류'에 붙임", 500),
				step(q21, 4, StepName.ISSUE_UPDATE, StepStatus.DONE, "이슈 요약을 다시 씀 · 문의 +1", 360),
				step(q21, 5, StepName.IMPACT, StepStatus.DONE, "판정 그대로: 증가", 150),
				step(q22, 1, StepName.TYPE, StepStatus.DONE, "버그 증상 있음: 상점을 열면 화면 멈춤 · 긴급 보통", 400),
				step(q22, 2, StepName.CANDIDATES, StepStatus.DONE, "후보 이슈 0개", 280),
				step(q22, 3, StepName.GROUPING, StepStatus.DONE, "새 이슈 '상점 화면 멈춤'을 만듦", 520),
				step(q22, 4, StepName.ISSUE_UPDATE, StepStatus.DONE, "새 이슈 요약 · 티켓 초안 · 확인 질문 초안", 900),
				step(q22, 5, StepName.IMPACT, StepStatus.DONE, "판단 보류(관련 변경 항목 없음)", 150),
				step(a, 1, StepName.TYPE, StepStatus.DONE, "버그 증상 있음: 시간이 갱신되지 않음 · 긴급 보통", 420),
				step(a, 2, StepName.CANDIDATES, StepStatus.DONE, "후보 이슈 1개 (비슷한 글에서: '시간 갱신 실패')", 310),
				step(a, 3, StepName.GROUPING, StepStatus.DONE, "기존 이슈 '시간 갱신 실패'에 붙임", 520),
				step(a, 4, StepName.ISSUE_UPDATE, StepStatus.DONE, "이슈 요약을 다시 씀 · 문의 +1", 380),
				step(a, 5, StepName.IMPACT, StepStatus.DONE, "JP 판정 바뀜: 판단 보류 → 증가", 150),
				step(h, 1, StepName.TYPE, StepStatus.DONE, "버그 증상 있음: 이상한 화면 · 긴급 보통", 400),
				step(h, 2, StepName.CANDIDATES, StepStatus.DONE, "후보 이슈 2개 (비슷한 글에서: '타이틀 복귀 오류', '상점 화면 멈춤')", 300),
				step(h, 3, StepName.GROUPING, StepStatus.DONE, "보류(발생 단계 불명)", 450),
				step(h, 4, StepName.ISSUE_UPDATE, StepStatus.SKIPPED, "건너뜀", 0),
				step(h, 5, StepName.IMPACT, StepStatus.SKIPPED, "건너뜀", 0)));
	}

	private static RunStep step(String runId, int seq, StepName name, StepStatus status, String summary, int gapMs) {
		return new RunStep(runId, seq, name, status, summary, gapMs);
	}

	// ---------------------------------------------------------------- 준비 카드

	/** PrepCardStage가 저장하는 모양: 카드 하나, 항목 둘(지난 이슈 근거 / 근거 없음), run 하나에 단계 넷. */
	private void loadPrepCard() {
		Instant basisAt = Instant.parse("2026-12-08T00:00:00Z");
		prepCards.saveAndFlush(new PrepCard(PREP_CARD_3_3_0, RELEASE_NOTE_3_3_0, basisAt));
		prepCardItems.saveAllAndFlush(List.of(
				new PrepCardItem("PCI-livly-3.3.0-r1-01", PREP_CARD_3_3_0, "CHG-livly-3.3.0-01", 1, BasisType.PAST_ISSUE,
						ISS_001, List.of(), "개발용 근거: 지난 이벤트 직후 같은 구역에서 타이틀 복귀 제보가 늘었다.", issue001Counts(),
						prepNarrative(
								List.of("개발용 예상 문의: 새 이벤트 구역에 들어가면 타이틀로 돌아간다는 문의",
										"개발용 예상 문의: 이벤트 보상이 들어오지 않는다는 문의"),
								"개발팀에 새 구역 진입 시 강제 종료 여부를 미리 확인해 달라고 요청한다.",
								"안녕하세요. 새 구역 관련 불편을 겪으셨군요. 기기와 OS 버전, 발생 상황을 알려 주세요.",
								"お問い合わせありがとうございます。端末とOSのバージョン、発生状況をお知らせください。",
								"문의 감사합니다. 기기와 OS 버전, 발생 상황을 알려 주세요.",
								"이벤트 시작 뒤 일주일 동안 타이틀 복귀 문의 건수")),
				new PrepCardItem("PCI-livly-3.3.0-r1-02", PREP_CARD_3_3_0, "CHG-livly-3.3.0-02", 2, BasisType.NONE,
						null, List.of(), null, null,
						prepNarrative(List.of("개발용 예상 문의: 상점 화면이 바뀌어 원하는 항목을 못 찾겠다는 문의"),
								"개발팀에 상점 화면 배치 변경 범위를 확인해 달라고 요청한다.",
								"안녕하세요. 상점 화면이 개편되어 항목 위치가 바뀌었습니다. 안내 화면을 참고해 주세요.",
								"ショップ画面のレイアウトが変更されました。案内をご確認ください。",
								"상점 화면 배치가 바뀌었습니다. 안내를 확인해 주세요.",
								"상점 화면 멈춤 문의가 새로 생기는지"))));
		String runId = "RUN-" + PREP_CARD_3_3_0;
		runs.saveAndFlush(new Run(runId, RunKind.PREP_CARD, null, PREP_CARD_3_3_0, MODEL, basisAt, 2400, 900));
		runSteps.saveAllAndFlush(List.of(
				step(runId, 1, StepName.READ_NOTE, StepStatus.DONE, "변경 항목 2개: '유료 구역 신규 이벤트', '상점 화면 디자인 변경'", 350),
				step(runId, 2, StepName.FIND_ISSUES, StepStatus.DONE,
						"'유료 구역 신규 이벤트' 후보 1개('타이틀 복귀 오류') · '상점 화면 디자인 변경' 후보 0개", 620),
				step(runId, 3, StepName.PICK_BASIS, StepStatus.DONE,
						"'유료 구역 신규 이벤트': 지난 이슈 '타이틀 복귀 오류' · '상점 화면 디자인 변경': 근거 없음: 일반 점검", 540),
				step(runId, 4, StepName.BUILD_CARD, StepStatus.DONE,
						"항목 2개 작성(예상 문의, 사전 확인 요청, 답변 템플릿, 감시 항목), 지난 이슈 건수 1개 채움", 900)));
	}

	/** ISS-001의 시연 숫자(JP 0/23 → 10/28)를 근거 기준 시각 복사본으로 둔다. */
	private JsonNode issue001Counts() {
		ObjectNode node = json.createObjectNode();
		node.putObject("baseUpdate").put("id", UPD_3_1_0).put("label", "3.1.0").put("baseDate", "2026-11-17")
				.put("baseDateEstimated", true);
		var counts = node.putArray("counts");
		counts.add(countLine("JP", 0, 23, 10, 28, "INCREASE"));
		counts.add(countLine("KR", 0, 4, 0, 3, "LOW_SAMPLE"));
		node.putObject("channelCounts").put("review", 10).put("inquiry", 2);
		return node;
	}

	private ObjectNode countLine(String market, int bRel, int bTotal, int aRel, int aTotal, String verdict) {
		ObjectNode line = json.createObjectNode().put("market", market);
		line.putObject("before").put("related", bRel).put("total", bTotal).put("versionUnknown", 0)
				.put("from", "2026-11-03").put("to", "2026-11-16");
		line.putObject("after").put("related", aRel).put("total", aTotal).put("versionUnknown", aRel > 0 ? 1 : 0)
				.put("from", "2026-11-17").put("to", "2026-12-03");
		line.put("verdict", verdict);
		line.putNull("outOfRangeReason");
		return line;
	}

	private JsonNode prepNarrative(List<String> inquiries, String preCheck, String ko, String ja, String jaKo,
			String watch) {
		ObjectNode node = json.createObjectNode();
		var list = node.putArray("expectedInquiries");
		inquiries.forEach(list::add);
		node.put("preCheckRequest", preCheck);
		node.put("answerTemplateKo", ko);
		node.put("answerTemplateJa", ja);
		node.put("answerTemplateJaKo", jaKo);
		node.put("watchItem", watch);
		return node;
	}

	private static LocalDate date(String iso) {
		return LocalDate.parse(iso);
	}
}
