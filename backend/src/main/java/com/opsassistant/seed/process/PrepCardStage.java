package com.opsassistant.seed.process;

import com.opsassistant.common.dto.BaseUpdateDto;
import com.opsassistant.common.dto.ChannelCountsDto;
import com.opsassistant.common.dto.CountDto;
import com.opsassistant.common.type.BasisType;
import com.opsassistant.common.type.ChangeKind;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.common.type.RunKind;
import com.opsassistant.common.type.StepName;
import com.opsassistant.common.type.StepStatus;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueImpact;
import com.opsassistant.issue.IssueImpactRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.prepcard.PrepCard;
import com.opsassistant.prepcard.PrepCardItem;
import com.opsassistant.prepcard.PrepCardItemRepository;
import com.opsassistant.prepcard.PrepCardRepository;
import com.opsassistant.replay.Run;
import com.opsassistant.replay.RunRepository;
import com.opsassistant.replay.RunStep;
import com.opsassistant.replay.RunStepRepository;
import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.LlmCall;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.LlmReply;
import com.opsassistant.seed.port.PortCallException;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.seed.prompt.ChangeItemInput;
import com.opsassistant.seed.prompt.ClauseInput;
import com.opsassistant.seed.prompt.LlmJson;
import com.opsassistant.seed.prompt.PrepCandidateInput;
import com.opsassistant.seed.prompt.PromptFactory;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.update.AppUpdate;
import com.opsassistant.update.AppUpdateRepository;
import com.opsassistant.update.ChangeItem;
import com.opsassistant.update.ChangeItemRepository;
import com.opsassistant.update.ReleaseNote;
import com.opsassistant.update.ReleaseNoteRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 준비 카드 생성 — 시드 처리 ⑥ (기능명세서 3.6, FR-07~10). 예정 업데이트의 릴리스 노트 판마다 카드 하나를 만들고, 과정을 네 단계
 * (READ_NOTE, FIND_ISSUES, PICK_BASIS, BUILD_CARD)로 저장한다. 카드·항목·재생본은 카드 하나마다 한 트랜잭션으로 저장한다.
 * RAG·Claude 호출 실패({@link PortCallException})와 "예측"이 두 번 나온 응답({@link PrepCardStageException})은 잡지 않는다: 그 카드는
 * 저장하지 않고 시드 처리를 멈춘다. 재개는 카드가 없는 릴리스 노트부터({@link #processAll}).
 * 고정 데이터만 읽는다(방문자 상태와 관계없음, FR-08). 컨트롤러에서 닿지 않는다(시드 처리 전용).
 */
@Service
public class PrepCardStage {

	static final String FORBIDDEN_WORD = "예측";
	static final List<StepName> STEPS = List.of(StepName.READ_NOTE, StepName.FIND_ISSUES, StepName.PICK_BASIS,
			StepName.BUILD_CARD);

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final Map<BasisType, String> BASIS_KO = Map.of(BasisType.PAST_ISSUE, "지난 이슈", BasisType.MANUAL,
			"매뉴얼상 점검", BasisType.NONE, "근거 없음: 일반 점검");

	private final AppUpdateRepository updates;
	private final ReleaseNoteRepository notes;
	private final ChangeItemRepository changeItems;
	private final IssueRepository issues;
	private final IssueImpactRepository impacts;
	private final ManualClauseRepository clauses;
	private final PrepCardRepository cards;
	private final PrepCardItemRepository cardItems;
	private final RunRepository runs;
	private final RunStepRepository runSteps;
	private final PromptFactory prompts;
	private final LlmPort llm;
	private final RagSearchPort rag;
	private final FixedSnapshotProvider snapshots;
	private final VisibleStateService visibleStates;
	private final OpsProperties ops;
	private final Clock clock;
	private final TransactionTemplate tx;

	public PrepCardStage(AppUpdateRepository updates, ReleaseNoteRepository notes, ChangeItemRepository changeItems,
			IssueRepository issues, IssueImpactRepository impacts, ManualClauseRepository clauses,
			PrepCardRepository cards, PrepCardItemRepository cardItems, RunRepository runs, RunStepRepository runSteps,
			PromptFactory prompts, @Lazy LlmPort llm, @Lazy RagSearchPort rag, FixedSnapshotProvider snapshots,
			VisibleStateService visibleStates, OpsProperties ops, Clock clock, TransactionTemplate tx) {
		this.updates = updates;
		this.notes = notes;
		this.changeItems = changeItems;
		this.issues = issues;
		this.impacts = impacts;
		this.clauses = clauses;
		this.cards = cards;
		this.cardItems = cardItems;
		this.runs = runs;
		this.runSteps = runSteps;
		this.prompts = prompts;
		this.llm = llm;
		this.rag = rag;
		this.snapshots = snapshots;
		this.visibleStates = visibleStates;
		this.ops = ops;
		this.clock = clock;
		this.tx = tx;
	}

	// ---- ID ----

	/** "UPD-livly-3.3.0"의 판 1 → "PRC-livly-3.3.0-r1". */
	public static String cardId(String updateId, int revision) {
		String base = updateId.startsWith("UPD-") ? updateId.substring(4) : updateId;
		return "PRC-" + base + "-r" + revision;
	}

	/** "PRC-livly-3.3.0-r1"의 1번 항목 → "PCI-livly-3.3.0-r1-01". */
	public static String itemId(String cardId, int seq) {
		String base = cardId.startsWith("PRC-") ? cardId.substring(4) : cardId;
		return String.format("PCI-%s-%02d", base, seq);
	}

	public static String runId(String cardId) {
		return "RUN-" + cardId;
	}

	// ---- 실행 ----

	/**
	 * 그 앱의 예정 업데이트(업데이트 ID 순)마다 대체되지 않은 릴리스 노트 판(판 순)에 카드가 없으면 만든다(재개). 만든 카드 ID를 돌려준다.
	 * 한 카드에서 실패하면 그 카드는 저장하지 않고 예외를 던진다(앞서 만든 카드는 남는다).
	 */
	public List<String> processAll(String packageId) {
		List<String> done = new ArrayList<>();
		List<AppUpdate> planned = updates.findByPackageId(packageId).stream()
				.filter(AppUpdate::getPlanned)
				.sorted(Comparator.comparing(AppUpdate::getId))
				.toList();
		for (AppUpdate update : planned) {
			List<ReleaseNote> current = notes.findByUpdateId(update.getId()).stream()
					.filter(n -> !n.getSuperseded())
					.sorted(Comparator.comparingInt(ReleaseNote::getRevision))
					.toList();
			for (ReleaseNote note : current) {
				if (cards.findByReleaseNoteId(note.getId()).isPresent()) {
					continue;
				}
				done.add(process(update, note));
			}
		}
		return done;
	}

	/** 카드 하나를 만들고 한 트랜잭션으로 저장한다. 카드 ID를 돌려준다. */
	String process(AppUpdate update, ReleaseNote note) {
		String cardId = cardId(update.getId(), note.getRevision());
		Instant basisAt = clock.instant();
		LlmUsage usage = new LlmUsage();
		Steps steps = new Steps();
		Basis basis = basis(update.getPackageId(), basisAt);

		// 1 릴리스 노트 읽기
		List<ChangeItem> items = changeItems.findByUpdateId(update.getId()).stream()
				.filter(c -> note.getId().equals(c.getReleaseNoteId()))
				.sorted(Comparator.comparing(ChangeItem::getId))
				.toList();
		steps.done("변경 항목 " + items.size() + "개: " + titles(items));

		// 2 지난 이슈 찾기: 항목마다 후보 이슈와 매뉴얼 조항
		List<List<String>> candidates = new ArrayList<>();
		List<List<String>> clauseIds = new ArrayList<>();
		for (ChangeItem item : items) {
			candidates.add(candidates(basis, item));
			clauseIds.add(searchClauses(searchText(item)));
		}
		steps.done(findLine(items, candidates, basis));

		// 3 근거 고르기: Claude가 후보 안에서 고르고 코드가 검증한다
		List<PickedBasis> picked = new ArrayList<>();
		for (int i = 0; i < items.size(); i++) {
			ChangeItem item = items.get(i);
			PrepReply reply = ask(cardId, item, candidates.get(i), clauseIds.get(i), basis, usage);
			picked.add(validate(reply, candidates.get(i), clauseIds.get(i)));
		}
		steps.done(pickLine(items, picked, basis));

		// 4 카드 만들기: 다섯 칸과 건수 복사
		List<PrepCardItem> rows = new ArrayList<>();
		int filled = 0;
		for (int i = 0; i < items.size(); i++) {
			PickedBasis p = picked.get(i);
			JsonNode counts = null;
			if (p.type() == BasisType.PAST_ISSUE) {
				counts = basisCounts(basis.aggregate(p.issueId()));
				filled++;
			}
			rows.add(new PrepCardItem(itemId(cardId, i + 1), cardId, items.get(i).getId(), i + 1, p.type(),
					p.issueId(), p.clauseIds(), p.reason(), counts, p.narrative()));
		}
		steps.done("항목 " + rows.size() + "개 작성(예상 문의, 사전 확인 요청, 답변 템플릿, 감시 항목), 지난 이슈 건수 " + filled
				+ "개 채움");

		String model = usage.model() != null ? usage.model() : ops.model();
		Run run = new Run(runId(cardId), RunKind.PREP_CARD, null, cardId, model, basisAt, usage.inputTokens(),
				usage.outputTokens());
		List<StepLine> lines = steps.finish();
		tx.executeWithoutResult(status -> {
			cards.saveAndFlush(new PrepCard(cardId, note.getId(), basisAt));
			cardItems.saveAllAndFlush(rows);
			runs.saveAndFlush(run);
			List<RunStep> stepRows = new ArrayList<>();
			for (int i = 0; i < lines.size(); i++) {
				StepLine s = lines.get(i);
				stepRows.add(new RunStep(run.getId(), i + 1, s.step(), s.status(), s.summary(), s.gapMs()));
			}
			runSteps.saveAll(stepRows);
		});
		return cardId;
	}

	// ---- 후보(FR-08) ----

	/** 항목 하나의 후보 이슈 ID(근거 기준 시각 basisAt의 자격). RAG 비슷한 글 검색을 부른다. */
	public List<String> candidates(String packageId, ChangeItem item, Instant basisAt) {
		return candidates(basis(packageId, basisAt), item);
	}

	/**
	 * ① 변경 항목의 "제목 + 설명"으로 찾은 비슷한 글의 고정 소속 이슈를 그 글의 최고 점수 순으로(같으면 이슈 ID 순), ② 관련 가능성 항목이
	 * 같은 종류인 이슈를 이슈 ID 순으로 잇고, 중복을 빼고 앞에서 prepCandidateMax개. 자격 밖 이슈는 어느 쪽에서도 들어오지 않는다.
	 */
	private List<String> candidates(Basis basis, ChangeItem item) {
		List<PostHit> hits = rag.searchPosts(searchText(item), basis.packageId(), ops.similarPostTopK(), List.of());
		Map<String, Double> best = new HashMap<>();
		for (PostHit hit : hits) {
			String issueId = hit.postId() == null ? null : basis.issueOfPost().get(hit.postId());
			if (issueId != null) {
				best.merge(issueId, hit.score(), Math::max);
			}
		}
		Set<String> ordered = new LinkedHashSet<>();
		best.keySet().stream()
				.sorted(Comparator.comparing((String id) -> best.get(id)).reversed()
						.thenComparing(Comparator.naturalOrder()))
				.forEach(ordered::add);
		basis.eligible().keySet().stream()
				.filter(id -> item.getKind() != null && item.getKind() == basis.relatedKind(id))
				.forEach(ordered::add);
		return ordered.stream().limit(ops.prepCandidateMax()).toList();
	}

	/** 근거 기준 시각의 자격: 같은 앱, origin FIXED, 초기 글 1건 이상, created_at이 basisAt보다 앞선 이슈. */
	private Basis basis(String packageId, Instant basisAt) {
		FixedSnapshot s = snapshots.get(packageId);
		VisibleState fixed = VisibleState.basis(s);
		Map<String, Issue> eligible = new LinkedHashMap<>();
		for (Issue issue : issues.findByPackageIdAndOriginInOrderById(packageId, EnumSet.of(IssueOrigin.FIXED))) {
			if (issue.getCreatedAt() != null && issue.getCreatedAt().isBefore(basisAt)
					&& !fixed.postsOf(issue.getId()).isEmpty()) {
				eligible.put(issue.getId(), issue);
			}
		}
		Map<String, String> issueOfPost = new HashMap<>();
		s.initialMembership().forEach((postId, issueId) -> {
			if (eligible.containsKey(issueId)) {
				issueOfPost.put(postId, issueId);
			}
		});
		Map<String, ChangeItem> related = new HashMap<>();
		Map<String, String> relatedIdOf = new HashMap<>();
		for (IssueImpact impact : impacts.findAllById(eligible.keySet())) {
			if (impact.getRelatedChangeItemId() != null) {
				relatedIdOf.put(impact.getIssueId(), impact.getRelatedChangeItemId());
			}
		}
		Map<String, ChangeItem> itemsById = changeItems.findAllById(new LinkedHashSet<>(relatedIdOf.values())).stream()
				.collect(Collectors.toMap(ChangeItem::getId, Function.identity()));
		relatedIdOf.forEach((issueId, itemId) -> {
			ChangeItem c = itemsById.get(itemId);
			if (c != null) {
				related.put(issueId, c);
			}
		});
		return new Basis(packageId, s, fixed, eligible, issueOfPost, related, new HashMap<>(), visibleStates);
	}

	private static String searchText(ChangeItem item) {
		return nullToEmpty(item.getTitle()) + "\n" + nullToEmpty(item.getDescription());
	}

	/** 변경 항목 문장으로 상위 manualTopK건. Spring이 모르는 조항 ID는 버리고 검색 순서를 지킨다(중복 제거). */
	private List<String> searchClauses(String text) {
		List<ClauseHit> hits = rag.searchManual(text, ops.manualTopK());
		Set<String> ordered = new LinkedHashSet<>();
		hits.stream().map(ClauseHit::clauseId).filter(Objects::nonNull).forEach(ordered::add);
		Set<String> known = clauses.findAllById(ordered).stream().map(ManualClause::getId).collect(Collectors.toSet());
		return ordered.stream().filter(known::contains).toList();
	}

	// ---- Claude 호출과 검증(FR-09, FR-10) ----

	/** 형식 오류·"예측" 각각의 재요청 횟수. */
	static final int MAX_RETRIES = 1;

	/**
	 * 응답이 구조에 맞지 않거나 서술 칸에 "예측"이 있으면 다시 요청한다("예측"이 한 번 나온 뒤로는 그 낱말을 빼라는 문장을 덧붙인다).
	 * 두 경우의 재요청 횟수는 따로 센다(각 {@value #MAX_RETRIES}번). "예측"이 다시 나오면 {@link PrepCardStageException}, 구조에 맞지
	 * 않는 응답이 다시 나오면 {@link PortCallException}.
	 */
	private PrepReply ask(String cardId, ChangeItem item, List<String> candidateIds, List<String> clauseIds,
			Basis basis, LlmUsage usage) {
		ChangeItemInput input = new ChangeItemInput(item.getId(), item.getKind(), item.getTitle(),
				item.getDescription());
		List<PrepCandidateInput> candidates = candidateIds.stream().map(id -> candidateInput(id, basis)).toList();
		List<ClauseInput> clauseInputs = clauseInputs(clauseIds);
		int formatRetries = 0;
		int wordRetries = 0;
		while (true) {
			LlmCall call = wordRetries > 0 ? prompts.prepItemRetry(input, candidates, clauseInputs)
					: prompts.prepItem(input, candidates, clauseInputs);
			LlmReply reply = llm.call(call);
			usage.add(reply);
			PrepReply parsed = PrepReply.parse(reply.json());
			if (parsed == null) {
				if (formatRetries++ >= MAX_RETRIES) {
					throw new PortCallException("PREP_ITEM 응답이 두 번 구조에 맞지 않음: " + cardId, null);
				}
			} else if (parsed.hasForbiddenWord()) {
				if (wordRetries++ >= MAX_RETRIES) {
					throw new PrepCardStageException("다시 요청한 응답에도 금지 낱말이 있음: " + cardId);
				}
			} else {
				return parsed;
			}
		}
	}

	private PrepCandidateInput candidateInput(String issueId, Basis basis) {
		Issue issue = basis.eligible().get(issueId);
		ChangeItem related = basis.related().get(issueId);
		ChangeItemInput relatedInput = related == null ? null
				: new ChangeItemInput(related.getId(), related.getKind(), related.getTitle(), related.getDescription());
		return new PrepCandidateInput(issueId, issue.getTitle(), nullToEmpty(issue.getSummary()),
				basis.aggregate(issueId).counts(), relatedInput);
	}

	private List<ClauseInput> clauseInputs(List<String> ids) {
		Map<String, ManualClause> byId = clauses.findAllById(ids).stream()
				.collect(Collectors.toMap(ManualClause::getId, Function.identity()));
		return ids.stream().map(byId::get).filter(Objects::nonNull).map(InfoCheckStep::toInput).toList();
	}

	/**
	 * 이슈는 후보 안이고 이유가 있을 때만 인정한다. 조항은 받은 목록 안의 것만 남기고, 조항 이유가 비면 모두 버린다. 이슈가 인정되면
	 * PAST_ISSUE(남은 조항 함께), 아니고 조항이 남으면 MANUAL, 둘 다 없으면 NONE.
	 */
	static PickedBasis validate(PrepReply r, List<String> candidateIds, List<String> receivedClauseIds) {
		boolean issueOk = !r.basisIssueId().isEmpty() && candidateIds.contains(r.basisIssueId())
				&& !r.basisIssueReason().isEmpty();
		List<String> kept = r.basisClauseReason().isEmpty() ? List.of()
				: r.basisClauseIds().stream().filter(receivedClauseIds::contains).distinct().toList();
		if (issueOk) {
			return new PickedBasis(BasisType.PAST_ISSUE, r.basisIssueId(), kept, r.basisIssueReason(), r.narrative());
		}
		if (!kept.isEmpty()) {
			return new PickedBasis(BasisType.MANUAL, null, kept, r.basisClauseReason(), r.narrative());
		}
		return new PickedBasis(BasisType.NONE, null, List.of(), null, r.narrative());
	}

	/** 근거 기준 시각의 복사본: baseUpdate(BaseUpdateDto, 없으면 null), counts(CountDto 목록), channelCounts. */
	private static JsonNode basisCounts(IssueAggregate a) {
		ObjectNode node = JSON.createObjectNode();
		node.set("baseUpdate", JSON.valueToTree(BaseUpdateDto.from(a.baseUpdate())));
		node.set("counts", JSON.valueToTree(a.counts().stream().map(CountDto::from).toList()));
		node.set("channelCounts", JSON.valueToTree(ChannelCountsDto.from(a.channelCounts())));
		return node;
	}

	// ---- 단계 줄 ----

	private static String titles(List<ChangeItem> items) {
		if (items.isEmpty()) {
			return "(없음)";
		}
		return items.stream().map(c -> quote(c.getTitle())).collect(Collectors.joining(", "));
	}

	/** "'유료 구역 신규 이벤트' 후보 2개('타이틀 복귀 오류', '시간 갱신 실패') · '알림 설정 화면 변경' 후보 0개" — 이름은 3개까지. */
	private static String findLine(List<ChangeItem> items, List<List<String>> candidates, Basis basis) {
		if (items.isEmpty()) {
			return "변경 항목 없음";
		}
		List<String> parts = new ArrayList<>();
		for (int i = 0; i < items.size(); i++) {
			List<String> ids = candidates.get(i);
			String names = ids.stream().limit(3).map(id -> quote(basis.eligible().get(id).getTitle()))
					.collect(Collectors.joining(", "));
			parts.add(quote(items.get(i).getTitle()) + " 후보 " + ids.size() + "개" + (ids.isEmpty() ? "" : "(" + names + ")"));
		}
		return String.join(" · ", parts);
	}

	/** "'유료 구역 신규 이벤트': 지난 이슈 '타이틀 복귀 오류' · '알림 설정 화면 변경': 근거 없음: 일반 점검". */
	private String pickLine(List<ChangeItem> items, List<PickedBasis> picked, Basis basis) {
		if (items.isEmpty()) {
			return "변경 항목 없음";
		}
		Map<String, ManualClause> clauseById = clauses
				.findAllById(picked.stream().flatMap(p -> p.clauseIds().stream()).collect(Collectors.toSet())).stream()
				.collect(Collectors.toMap(ManualClause::getId, Function.identity()));
		List<String> parts = new ArrayList<>();
		for (int i = 0; i < items.size(); i++) {
			PickedBasis p = picked.get(i);
			String detail = switch (p.type()) {
				case PAST_ISSUE -> " " + quote(basis.eligible().get(p.issueId()).getTitle());
				case MANUAL -> " " + p.clauseIds().stream()
						.map(id -> clauseById.containsKey(id) ? clauseById.get(id).getNumber() : id)
						.collect(Collectors.joining(", "));
				case NONE -> "";
			};
			parts.add(quote(items.get(i).getTitle()) + ": " + BASIS_KO.get(p.type()) + detail);
		}
		return String.join(" · ", parts);
	}

	private static String quote(String text) {
		return "'" + nullToEmpty(text) + "'";
	}

	private static String nullToEmpty(String text) {
		return text == null ? "" : text;
	}

	// ---- 값 ----

	/** 근거 기준 시각의 고정 데이터와 자격 있는 이슈(이슈 ID 순). aggregate는 이슈마다 한 번만 센다. */
	private record Basis(String packageId, FixedSnapshot snapshot, VisibleState fixed, Map<String, Issue> eligible,
			Map<String, String> issueOfPost, Map<String, ChangeItem> related, Map<String, IssueAggregate> aggregates,
			VisibleStateService visibleStates) {

		ChangeKind relatedKind(String issueId) {
			ChangeItem c = related.get(issueId);
			return c == null ? null : c.getKind();
		}

		IssueAggregate aggregate(String issueId) {
			return aggregates.computeIfAbsent(issueId,
					id -> IssueAggregator.aggregate(id, fixed, snapshot, visibleStates.rules()));
		}
	}

	/** 검증을 마친 항목의 근거와 다섯 칸. */
	record PickedBasis(BasisType type, String issueId, List<String> clauseIds, String reason, ObjectNode narrative) {
	}

	/** Claude 출력(3.6). 문자열은 앞뒤 공백을 지웠다. */
	record PrepReply(String basisIssueId, List<String> basisClauseIds, String basisIssueReason,
			String basisClauseReason, List<String> expectedInquiries, String preCheckRequest, String answerTemplateKo,
			String answerTemplateJa, String answerTemplateJaKo, String watchItem) {

		/**
		 * 근거 칸은 문자열·문자열 목록이면 되고(빈 값 가능), 서술 칸은 비지 않아야 한다(예상 문의는 빈 문장을 빼고 1개 이상). 맞지 않으면
		 * null.
		 */
		static PrepReply parse(JsonNode n) {
			String issueId = LlmJson.text(n, "basisIssueId");
			String issueReason = LlmJson.text(n, "basisIssueReason");
			String clauseReason = LlmJson.text(n, "basisClauseReason");
			List<String> clauseIds = strings(n, "basisClauseIds");
			List<String> inquiries = strings(n, "expectedInquiries");
			String preCheck = LlmJson.text(n, "preCheckRequest");
			String ko = LlmJson.text(n, "answerTemplateKo");
			String ja = LlmJson.text(n, "answerTemplateJa");
			String jaKo = LlmJson.text(n, "answerTemplateJaKo");
			String watch = LlmJson.text(n, "watchItem");
			if (issueId == null || issueReason == null || clauseReason == null || clauseIds == null
					|| inquiries == null) {
				return null;
			}
			List<String> nonBlankInquiries = inquiries.stream().filter(s -> !s.isEmpty()).toList();
			if (nonBlankInquiries.isEmpty() || blank(preCheck) || blank(ko) || blank(ja) || blank(jaKo)
					|| blank(watch)) {
				return null;
			}
			return new PrepReply(issueId, clauseIds.stream().filter(s -> !s.isEmpty()).toList(), issueReason,
					clauseReason, nonBlankInquiries, preCheck, ko, ja, jaKo, watch);
		}

		boolean hasForbiddenWord() {
			List<String> texts = new ArrayList<>(List.of(basisIssueReason, basisClauseReason, preCheckRequest,
					answerTemplateKo, answerTemplateJa, answerTemplateJaKo, watchItem));
			texts.addAll(expectedInquiries);
			return texts.stream().anyMatch(t -> t.contains(FORBIDDEN_WORD));
		}

		/** narrative jsonb: expectedInquiries, preCheckRequest, answerTemplateKo, answerTemplateJa, answerTemplateJaKo, watchItem. */
		ObjectNode narrative() {
			ObjectNode node = JSON.createObjectNode();
			ArrayNode list = node.putArray("expectedInquiries");
			expectedInquiries.forEach(list::add);
			node.put("preCheckRequest", preCheckRequest);
			node.put("answerTemplateKo", answerTemplateKo);
			node.put("answerTemplateJa", answerTemplateJa);
			node.put("answerTemplateJaKo", answerTemplateJaKo);
			node.put("watchItem", watchItem);
			return node;
		}

		private static List<String> strings(JsonNode n, String key) {
			if (n == null || !n.isObject() || n.get(key) == null || !n.get(key).isArray()) {
				return null;
			}
			List<String> out = new ArrayList<>();
			for (JsonNode v : n.get(key)) {
				if (v.isString()) {
					out.add(v.asString().strip());
				}
			}
			return out;
		}

		private static boolean blank(String s) {
			return s == null || s.isEmpty();
		}
	}

	/** 단계 줄과 걸린 시간(앞 단계가 끝난 뒤 이 단계가 끝날 때까지). 카드는 모든 단계를 마쳐야 저장하므로 모두 DONE이다. */
	private static final class Steps {
		private final List<StepLine> lines = new ArrayList<>();
		private long lastEnd = System.nanoTime();

		void done(String summary) {
			long now = System.nanoTime();
			int gapMs = (int) Math.min(Integer.MAX_VALUE, Math.max(0, (now - lastEnd) / 1_000_000));
			lastEnd = now;
			lines.add(new StepLine(STEPS.get(lines.size()), StepStatus.DONE, summary, gapMs));
		}

		List<StepLine> finish() {
			return List.copyOf(lines);
		}
	}
}
