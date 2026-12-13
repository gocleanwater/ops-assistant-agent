package com.opsassistant.seed.load;

import com.opsassistant.app.App;
import com.opsassistant.app.AppMarket;
import com.opsassistant.app.AppMarketRepository;
import com.opsassistant.app.AppRepository;
import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.ChangeKind;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.UpdateKind;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.VersionOrder;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.manual.ManualParser;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostRepository;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.update.AppUpdate;
import com.opsassistant.update.AppUpdateRepository;
import com.opsassistant.update.ChangeItem;
import com.opsassistant.update.ChangeItemRepository;
import com.opsassistant.update.ReleaseNote;
import com.opsassistant.update.ReleaseNoteRepository;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 시드 적재(기능명세서 6.1 ①~⑥). DB 쓰기는 한 트랜잭션이라 어디서든 멈추면 아무것도 남지 않는다.
 * 멈출 때는 {@link SeedLoadException}(본문·원본 리뷰 ID 없는 이유)을 던진다.
 */
@Component
public class SeedLoader {

	static final String REVIEWS_FILE = "reviews.csv";
	static final String POST_IDS_FILE = "post-ids.csv";
	static final String UNIT = "\u0001";

	private final OpsProperties props;
	private final AppRepository apps;
	private final AppMarketRepository markets;
	private final PostRepository posts;
	private final AppUpdateRepository updates;
	private final ChangeItemRepository changeItems;
	private final ReleaseNoteRepository releaseNotes;
	private final ManualClauseRepository clauses;
	private final TransactionTemplate tx;
	private final FixedSnapshotProvider snapshots;

	public SeedLoader(OpsProperties props, AppRepository apps, AppMarketRepository markets, PostRepository posts,
			AppUpdateRepository updates, ChangeItemRepository changeItems, ReleaseNoteRepository releaseNotes,
			ManualClauseRepository clauses, TransactionTemplate tx, FixedSnapshotProvider snapshots) {
		this.props = props;
		this.apps = apps;
		this.markets = markets;
		this.posts = posts;
		this.updates = updates;
		this.changeItems = changeItems;
		this.releaseNotes = releaseNotes;
		this.clauses = clauses;
		this.tx = tx;
		this.snapshots = snapshots;
	}

	public LoadReport load() {
		Path seedDir = Path.of(props.seedDir());
		Path privateDir = Path.of(props.privateDir());
		Path planFile = Path.of(props.seedPlanFile());
		Loaded loaded;
		try {
			loaded = tx.execute(status -> doLoad(seedDir, privateDir, planFile));
		} catch (SeedLoadException e) {
			throw e;
		} catch (RuntimeException e) {
			// DB 예외 메시지에는 입력 값이 들어갈 수 있으므로 종류만 알린다.
			throw new SeedLoadException("DB 저장 중 오류: " + e.getClass().getSimpleName());
		} finally {
			snapshots.invalidateAll();
		}
		writePostIds(privateDir.resolve(POST_IDS_FILE), loaded.exportPosts());
		return loaded.report().withExportedPosts(loaded.exportPosts().size());
	}

	private record Loaded(LoadReport report, List<Post> exportPosts) {
	}

	private record Mapping(String packageId, Market market, String csvApp, String lang) {
	}

	private record RawReview(int row, String app, String lang, String id, LocalDate date, Integer rating,
			String version, String body) {
	}

	private static final class Stat {
		int count;
		LocalDate earliest;
	}

	private static final class Seen {
		LocalDate first;
		final Set<Market> marketsOnFirst = EnumSet.noneOf(Market.class);
	}

	// ---------------------------------------------------------------------------------------------

	private Loaded doLoad(Path seedDir, Path privateDir, Path planFile) {
		// 0. 이미 적재했으면 멈춘다
		if (apps.count() > 0) {
			throw new SeedLoadException("이미 적재됨: app 표에 행이 있음");
		}
		SeedFiles.Apps appsFile = SeedFiles.readApps(seedDir.resolve("apps.json"));
		List<SeedFiles.UpdateDef> updateDefs = SeedFiles.readUpdates(seedDir.resolve("updates.json"));
		List<SeedFiles.InquiryDef> inquiryDefs = SeedFiles.readInquiries(seedDir.resolve("inquiries.jsonl"));
		List<SeedFiles.PlanRow> planRows = SeedFiles.readPlan(planFile);
		List<ManualClause> manualClauses = readManual(seedDir.resolve("manual"));
		List<RawReview> raw = readReviews(privateDir.resolve(REVIEWS_FILE));
		Map<String, SeedFiles.PlanRow> plan = indexPlan(planRows);

		// 1. app, app_market (원본 CSV 전체로 계산)
		Map<String, Mapping> mappings = new LinkedHashMap<>();
		Set<String> packageIds = new HashSet<>();
		Map<String, App> appById = new LinkedHashMap<>();
		Set<String> marketKeys = new HashSet<>();
		for (SeedFiles.AppDef a : appsFile.apps()) {
			if (appById.put(a.packageId(), new App(a.packageId(), a.nameKo(), a.nameJa(), a.processed())) != null) {
				throw new SeedLoadException("apps.json의 패키지 ID가 겹침: " + a.packageId());
			}
			packageIds.add(a.packageId());
			for (SeedFiles.MarketMapping m : a.markets()) {
				if (!marketKeys.add(a.packageId() + UNIT + m.market())) {
					throw new SeedLoadException("apps.json의 대응표가 같은 마켓을 두 번 가리킴: " + a.packageId() + " " + m.market());
				}
				if (mappings.put(m.csvApp() + UNIT + m.lang(), new Mapping(a.packageId(), m.market(), m.csvApp(), m.lang())) != null) {
					throw new SeedLoadException("apps.json의 (앱, 언어) 대응이 겹침: " + m.csvApp() + " " + m.lang());
				}
			}
		}
		apps.saveAllAndFlush(appById.values());

		Map<String, Stat> stats = new HashMap<>();
		List<RawReview> mapped = new ArrayList<>();
		int skippedUnmapped = 0;
		for (RawReview r : raw) {
			String key = r.app() + UNIT + r.lang();
			if (!mappings.containsKey(key)) {
				skippedUnmapped++;
				continue;
			}
			mapped.add(r);
			Stat s = stats.computeIfAbsent(key, k -> new Stat());
			s.count++;
			if (s.earliest == null || r.date().isBefore(s.earliest)) {
				s.earliest = r.date();
			}
		}
		List<LoadReport.Combination> combinations = new ArrayList<>();
		List<AppMarket> marketRows = new ArrayList<>();
		Map<String, LocalDate> rangeStartOf = new HashMap<>();
		for (Map.Entry<String, Mapping> e : mappings.entrySet()) {
			Stat s = stats.get(e.getKey());
			if (s == null) {
				continue;
			}
			Mapping m = e.getValue();
			boolean capReached = s.count >= props.collectCap();
			LocalDate start = props.demoPeriodFrom();
			if (capReached && s.earliest.plusDays(1).isAfter(start)) {
				start = s.earliest.plusDays(1);
			}
			rangeStartOf.put(m.packageId() + UNIT + m.market(), start);
			marketRows.add(new AppMarket(m.packageId(), m.market(), s.count, capReached, s.earliest, start, props.demoPeriodTo()));
			combinations.add(new LoadReport.Combination(m.csvApp(), m.lang(), m.packageId(), m.market(), s.count,
					capReached, s.earliest, start, props.demoPeriodTo()));
		}
		markets.saveAllAndFlush(marketRows);

		// 2. 데모 기간 밖 행 버리기
		List<RawReview> kept = new ArrayList<>();
		for (RawReview r : mapped) {
			if (!r.date().isBefore(props.demoPeriodFrom()) && !r.date().isAfter(props.demoPeriodTo())) {
				kept.add(r);
			}
		}
		int dropped = mapped.size() - kept.size();

		// 3. post
		kept.sort(Comparator.comparing(RawReview::date).thenComparing(RawReview::id));
		List<Post> allPosts = new ArrayList<>();
		Set<String> postIds = new HashSet<>();
		Set<String> sourceRefs = new HashSet<>();
		Set<String> usedPlanRefs = new HashSet<>();
		int seq = 0;
		for (RawReview r : kept) {
			Mapping m = mappings.get(r.app() + UNIT + r.lang());
			if (!sourceRefs.add(r.id())) {
				throw new SeedLoadException("원본 리뷰 ID가 겹침 (CSV " + r.row() + "번째 행)");
			}
			SeedFiles.PlanRow p = plan.get(r.id());
			SeedRole role = SeedRole.NONE;
			Integer order = null;
			if (p != null) {
				if (!p.channel().equals(Channel.REVIEW.name())) {
					throw new SeedLoadException("확정표 " + p.rowNumber() + "번째 행의 채널이 REVIEW가 아닌데 리뷰를 가리킴");
				}
				if (SeedRole.valueOf(p.seedRole()) == SeedRole.PENDING) {
					throw new SeedLoadException("확정표 " + p.rowNumber() + "번째 행: 리뷰는 PENDING(재생 대기)일 수 없음");
				}
				role = SeedRole.INITIAL;
				order = p.order();
				usedPlanRefs.add(r.id());
			}
			String id = String.format("R-%05d", ++seq);
			postIds.add(id);
			String version = r.version() == null || r.version().isBlank() ? null : r.version().strip();
			allPosts.add(new Post(id, Channel.REVIEW, m.packageId(), m.market(), r.lang(), r.date(), r.rating(), version,
					r.body(), r.id(), role, order, true, false, null));
		}
		int reviewCount = allPosts.size();

		// 처리하는 앱의 처리 범위 안 리뷰는 모두 확정표에 있어야 한다.
		int missingFromPlan = 0;
		for (Post p : allPosts) {
			if (appById.get(p.getPackageId()).getProcessed() && !p.getPostedOn().isBefore(props.processedFrom())
					&& !p.getPostedOn().isAfter(props.processedTo()) && p.getSeedRole() == SeedRole.NONE) {
				missingFromPlan++;
			}
		}
		if (missingFromPlan > 0) {
			throw new SeedLoadException("처리 범위(" + props.processedFrom() + " ~ " + props.processedTo() + ") 안 리뷰 "
					+ missingFromPlan + "건이 확정표에 없음");
		}

		for (SeedFiles.InquiryDef q : inquiryDefs) {
			if (!postIds.add(q.id())) {
				throw new SeedLoadException("문의 ID가 겹침: " + q.id());
			}
			allPosts.add(inquiryPost(q, packageIds, plan));
			usedPlanRefs.add(q.id());
		}
		for (SeedFiles.PlanRow p : planRows) {
			if (!usedPlanRefs.contains(p.postRef())) {
				throw new SeedLoadException("확정표 " + p.rowNumber() + "번째 행의 post_ref가 적재한 글에 없음");
			}
		}
		posts.saveAllAndFlush(allPosts);

		// 4. 적재한 리뷰로 app_update 만들기
		Map<String, Map<String, Seen>> seenByPackage = new HashMap<>();
		for (Post p : allPosts) {
			if (p.getChannel() != Channel.REVIEW || p.getAppVersion() == null) {
				continue;
			}
			Seen s = seenByPackage.computeIfAbsent(p.getPackageId(), k -> new HashMap<>())
					.computeIfAbsent(p.getAppVersion(), k -> new Seen());
			if (s.first == null || p.getPostedOn().isBefore(s.first)) {
				s.first = p.getPostedOn();
				s.marketsOnFirst.clear();
			}
			if (p.getPostedOn().equals(s.first)) {
				s.marketsOnFirst.add(p.getMarket());
			}
		}
		Map<String, AppUpdate> versionRows = new LinkedHashMap<>(); // 키: 패키지 ID + 라벨
		int lowerExcluded = 0;
		for (String pkg : seenByPackage.keySet().stream().sorted().toList()) {
			Map<String, Seen> versions = seenByPackage.get(pkg);
			for (String version : versions.keySet().stream().sorted(VersionOrder::compare).toList()) {
				Seen s = versions.get(version);
				boolean lowerAfterHigher = versions.entrySet().stream().anyMatch(o ->
						VersionOrder.compare(o.getKey(), version) > 0 && o.getValue().first.isBefore(s.first));
				if (lowerAfterHigher) {
					lowerExcluded++;
					continue;
				}
				boolean dateKnown = s.marketsOnFirst.stream()
						.anyMatch(mk -> s.first.isAfter(rangeStartOf.get(pkg + UNIT + mk)));
				versionRows.put(pkg + UNIT + version, new AppUpdate(updateId(pkg, version), pkg, UpdateKind.VERSION, version,
						dateKnown ? s.first : null, true, s.first, false, false));
			}
		}
		List<AppUpdate> updateRows = new ArrayList<>(versionRows.values());
		Set<String> updateIds = new HashSet<>();
		versionRows.values().forEach(u -> updateIds.add(u.getId()));
		int versionUpdates = versionRows.size();

		// 5. updates.json
		List<ChangeItem> itemRows = new ArrayList<>();
		List<ReleaseNote> noteRows = new ArrayList<>();
		Set<String> itemIds = new HashSet<>();
		int plannedUpdates = 0;
		for (SeedFiles.UpdateDef u : updateDefs) {
			String updateId;
			if (!u.planned()) {
				AppUpdate row = versionRows.get(u.packageId() + UNIT + u.label());
				if (row == null) {
					throw new SeedLoadException("updates.json의 업데이트 " + u.id() + ": 앱 " + u.packageId() + "의 버전 "
							+ u.label() + "이(가) 적재한 리뷰에 없음");
				}
				if (!row.getId().equals(u.id())) {
					throw new SeedLoadException("updates.json의 업데이트 ID " + u.id() + "이(가) 적재된 행 " + row.getId() + "과 다름");
				}
				updateId = row.getId();
			} else {
				if (!packageIds.contains(u.packageId())) {
					throw new SeedLoadException("예정 업데이트 " + u.id() + "의 package_id가 apps.json에 없음");
				}
				if (u.baseDate() == null) {
					throw new SeedLoadException("예정 업데이트 " + u.id() + "에 base_date가 없음");
				}
				if (versionRows.containsKey(u.packageId() + UNIT + u.label())) {
					throw new SeedLoadException("예정 업데이트 " + u.id() + "의 label이 실제 버전과 겹침: " + u.label());
				}
				if (!updateIds.add(u.id())) {
					throw new SeedLoadException("업데이트 ID가 겹침: " + u.id());
				}
				updateId = u.id();
				updateRows.add(new AppUpdate(u.id(), u.packageId(), UpdateKind.VERSION, u.label(), u.baseDate(), false, null,
						true, true));
				plannedUpdates++;
			}
			Map<String, SeedFiles.ChangeItemDef> itemsById = new LinkedHashMap<>();
			for (SeedFiles.ChangeItemDef c : u.changeItems()) {
				if (!c.synthetic()) {
					throw new SeedLoadException("변경 항목 " + c.id() + "의 synthetic이 true가 아님");
				}
				if (!itemIds.add(c.id())) {
					throw new SeedLoadException("변경 항목 ID가 겹침: " + c.id());
				}
				itemsById.put(c.id(), c);
			}
			String noteId = null;
			if (u.planned() && u.releaseNote() != null) {
				SeedFiles.ReleaseNoteDef n = u.releaseNote();
				if (!n.synthetic()) {
					throw new SeedLoadException("업데이트 " + u.id() + "의 release_note.synthetic이 true가 아님");
				}
				noteId = "RN-" + u.id().replaceFirst("^UPD-", "") + "-" + n.revision();
				StringBuilder content = new StringBuilder();
				for (String itemId : n.itemIds()) {
					SeedFiles.ChangeItemDef c = itemsById.get(itemId);
					if (c == null) {
						throw new SeedLoadException("release_note.item_ids의 항목 " + itemId + "이(가) 업데이트 " + u.id() + "에 없음");
					}
					content.append(c.kind()).append('\n').append(c.title()).append('\n').append(c.description()).append('\n');
				}
				noteRows.add(new ReleaseNote(noteId, u.id(), n.revision(), sha256(content.toString()), false, true));
				for (String itemId : n.itemIds()) {
					SeedFiles.ChangeItemDef c = itemsById.remove(itemId);
					itemRows.add(new ChangeItem(c.id(), updateId, noteId, changeKind(c), c.title(), c.description(), true));
				}
			}
			for (SeedFiles.ChangeItemDef c : itemsById.values()) {
				itemRows.add(new ChangeItem(c.id(), updateId, null, changeKind(c), c.title(), c.description(), true));
			}
		}
		updates.saveAllAndFlush(updateRows);
		releaseNotes.saveAllAndFlush(noteRows);
		changeItems.saveAllAndFlush(itemRows);

		// 매뉴얼
		clauses.saveAllAndFlush(manualClauses);

		// 6. post-ids.csv 내보낼 글 (트랜잭션이 성공한 뒤에 쓴다)
		List<Post> export = allPosts.stream().filter(p -> p.getSeedRole() != SeedRole.PENDING)
				.sorted(Comparator.comparing(Post::getId)).toList();
		LoadReport report = new LoadReport(combinations, skippedUnmapped, dropped, reviewCount,
				allPosts.size() - reviewCount, versionUpdates, lowerExcluded, plannedUpdates, itemRows.size(),
				manualClauses.size(), 0);
		return new Loaded(report, export);
	}

	// ---------------------------------------------------------------------------------------------

	/**
	 * 재생 대기 글 추가 적재(load-pending, 기능명세서 3.5·6.1). 이미 적재한 DB에 시드 파일과 확정표의 새 재생 대기 글만 넣는다. DB에 있는 글은
	 * 건너뛰고 고치지 않으며(멱등), 지우는 일이 없다. 한 트랜잭션이라 멈추면 아무것도 남지 않는다. 재생 대기 글은 RAG 색인 대상이 아니므로
	 * post-ids.csv는 쓰지 않는다. 넣은 글 ID를 ID 순으로 돌려준다.
	 */
	public List<String> loadPending() {
		Path seedDir = Path.of(props.seedDir());
		Path planFile = Path.of(props.seedPlanFile());
		try {
			return tx.execute(status -> doLoadPending(seedDir, planFile));
		} catch (SeedLoadException e) {
			throw e;
		} catch (RuntimeException e) {
			throw new SeedLoadException("DB 저장 중 오류: " + e.getClass().getSimpleName());
		} finally {
			snapshots.invalidateAll();
		}
	}

	private List<String> doLoadPending(Path seedDir, Path planFile) {
		if (apps.count() == 0) {
			throw new SeedLoadException("아직 적재 전: app 표가 비어 있음. load를 먼저 하세요");
		}
		List<SeedFiles.InquiryDef> inquiryDefs = SeedFiles.readInquiries(seedDir.resolve("inquiries.jsonl"));
		List<SeedFiles.PlanRow> planRows = SeedFiles.readPlan(planFile);
		Map<String, SeedFiles.PlanRow> plan = indexPlan(planRows);
		Set<String> packageIds = new HashSet<>();
		apps.findAll().forEach(a -> packageIds.add(a.getPackageId()));

		// 확정표의 리뷰 행은 모두 이미 초기 글로 적재돼 있어야 한다(새 초기 리뷰나 초기 글로 바꾼 리뷰는 추가 적재로 넣지 않는다).
		Set<String> loadedInitialRefs = new HashSet<>(posts.findInitialSourceRefs());
		Set<String> fileIds = new HashSet<>();
		inquiryDefs.forEach(q -> fileIds.add(q.id()));
		for (SeedFiles.PlanRow p : planRows) {
			boolean review = p.channel().equals(Channel.REVIEW.name());
			if (review && SeedRole.valueOf(p.seedRole()) == SeedRole.PENDING) {
				throw new SeedLoadException("확정표 " + p.rowNumber() + "번째 행: 리뷰는 PENDING(재생 대기)일 수 없음");
			}
			boolean known = review ? loadedInitialRefs.contains(p.postRef()) : fileIds.contains(p.postRef());
			if (!known) {
				throw new SeedLoadException("확정표 " + p.rowNumber() + "번째 행의 post_ref가 "
						+ (review ? "초기 글로 적재된 리뷰" : "inquiries.jsonl") + "에 없음. "
						+ "추가 적재는 재생 대기 글만 됩니다(새 초기 리뷰는 reload)");
			}
		}

		Set<String> seen = new HashSet<>();
		List<Post> added = new ArrayList<>();
		for (SeedFiles.InquiryDef q : inquiryDefs) {
			if (!seen.add(q.id())) {
				throw new SeedLoadException("문의 ID가 겹침: " + q.id());
			}
			if (posts.existsById(q.id())) {
				continue; // 이미 있는 글은 시드 파일과 달라도 고치지 않는다.
			}
			Post post = inquiryPost(q, packageIds, plan);
			if (post.getSeedRole() != SeedRole.PENDING) {
				throw new SeedLoadException("문의 " + q.id() + "이(가) DB에 없는 " + q.seedRole()
						+ " 글임. 추가 적재는 재생 대기 글(PENDING)만 됩니다(새 초기 글은 reload와 재처리)");
			}
			added.add(post);
		}
		posts.saveAllAndFlush(added);
		return added.stream().map(Post::getId).sorted().toList();
	}

	/**
	 * 문의 한 줄을 검사해 post 행을 만든다(load와 load-pending이 함께 쓴다). ID 겹침은 부르는 쪽이 검사한다.
	 */
	private static Post inquiryPost(SeedFiles.InquiryDef q, Set<String> packageIds, Map<String, SeedFiles.PlanRow> plan) {
		if (!packageIds.contains(q.packageId())) {
			throw new SeedLoadException("문의 " + q.id() + "의 package_id가 apps.json에 없음");
		}
		if (!q.lang().equals("ko") && !q.lang().equals("ja")) {
			throw new SeedLoadException("문의 " + q.id() + "의 lang이 ko/ja가 아님");
		}
		if (!q.synthetic()) {
			throw new SeedLoadException("문의 " + q.id() + "의 synthetic이 true가 아님");
		}
		SeedFiles.PlanRow p = plan.get(q.id());
		if (p == null) {
			throw new SeedLoadException("문의 " + q.id() + "이(가) 확정표에 없음");
		}
		if (!p.channel().equals(Channel.INQUIRY.name())) {
			throw new SeedLoadException("확정표 " + p.rowNumber() + "번째 행의 채널이 문의 " + q.id() + "와 다름");
		}
		if (!p.seedRole().equals(q.seedRole())) {
			throw new SeedLoadException("문의 " + q.id() + "의 seed_role이 확정표와 다름");
		}
		SeedRole role = SeedRole.valueOf(q.seedRole());
		return new Post(q.id(), Channel.INQUIRY, q.packageId(), null, q.lang(), q.postedOn(), null, null, q.body(), null,
				role, role == SeedRole.PENDING ? null : p.order(), q.answerable(), true, null);
	}

	private static String updateId(String packageId, String label) {
		return "UPD-" + packageId.substring(packageId.lastIndexOf('.') + 1) + "-" + label;
	}

	private static ChangeKind changeKind(SeedFiles.ChangeItemDef c) {
		try {
			return ChangeKind.valueOf(c.kind());
		} catch (IllegalArgumentException e) {
			throw new SeedLoadException("변경 항목 " + c.id() + "의 모르는 kind 값: " + c.kind());
		}
	}

	private static String sha256(String text) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static Map<String, SeedFiles.PlanRow> indexPlan(List<SeedFiles.PlanRow> rows) {
		Map<String, SeedFiles.PlanRow> byRef = new HashMap<>();
		Set<Integer> orders = new HashSet<>();
		for (SeedFiles.PlanRow r : rows) {
			if (!r.channel().equals("REVIEW") && !r.channel().equals("INQUIRY")) {
				throw new SeedLoadException("확정표 " + r.rowNumber() + "번째 행의 channel 값이 잘못됨");
			}
			if (!r.seedRole().equals("INITIAL") && !r.seedRole().equals("PENDING")) {
				throw new SeedLoadException("확정표 " + r.rowNumber() + "번째 행의 seed_role 값이 잘못됨");
			}
			if (byRef.put(r.postRef(), r) != null) {
				throw new SeedLoadException("확정표 " + r.rowNumber() + "번째 행의 post_ref가 겹침");
			}
			if (r.seedRole().equals("INITIAL")) {
				if (r.order() == null) {
					throw new SeedLoadException("확정표 " + r.rowNumber() + "번째 행(INITIAL)에 order가 없음");
				}
				if (!orders.add(r.order())) {
					throw new SeedLoadException("확정표 " + r.rowNumber() + "번째 행의 order가 겹침");
				}
			}
		}
		return byRef;
	}

	private List<ManualClause> readManual(Path manualDir) {
		List<Path> files;
		try (Stream<Path> s = Files.list(manualDir)) {
			files = s.filter(f -> f.getFileName().toString().endsWith(".md")).sorted().toList();
		} catch (IOException e) {
			throw new SeedLoadException("매뉴얼 폴더를 읽지 못함: " + manualDir.getFileName());
		}
		if (files.isEmpty()) {
			throw new SeedLoadException("매뉴얼 폴더에 .md 파일이 없음");
		}
		List<ManualClause> all = new ArrayList<>();
		Set<String> ids = new HashSet<>();
		for (Path f : files) {
			for (ManualClause c : ManualParser.parse(f)) {
				if (!ids.add(c.getId())) {
					throw new SeedLoadException("매뉴얼 조항 ID가 겹침: " + c.getId());
				}
				all.add(c);
			}
		}
		return all;
	}

	private static List<RawReview> readReviews(Path file) {
		if (!Files.exists(file)) {
			throw new SeedLoadException("리뷰 CSV가 없음: " + file.getFileName());
		}
		List<RawReview> rows = new ArrayList<>();
		CSVFormat format = CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).setIgnoreEmptyLines(true).get();
		try (CSVParser parser = CSVParser.parse(Files.newBufferedReader(file, StandardCharsets.UTF_8), format)) {
			for (String col : List.of("app", "lang", "id", "date", "rating", "version", "body")) {
				if (!parser.getHeaderNames().contains(col)) {
					throw new SeedLoadException("리뷰 CSV에 '" + col + "' 열이 없음");
				}
			}
			for (CSVRecord r : parser) {
				int row = (int) r.getRecordNumber();
				String date = r.get("date");
				if (date.length() < 10 || r.get("id").isBlank()) {
					throw new SeedLoadException("리뷰 CSV " + row + "번째 행의 date 또는 id가 비어 있음");
				}
				LocalDate d;
				Integer rating = null;
				try {
					d = LocalDate.parse(date.substring(0, 10));
					if (!r.get("rating").isBlank()) {
						rating = Integer.valueOf(r.get("rating").strip());
					}
				} catch (DateTimeParseException | NumberFormatException e) {
					throw new SeedLoadException("리뷰 CSV " + row + "번째 행의 date 또는 rating 형식이 잘못됨");
				}
				rows.add(new RawReview(row, r.get("app"), r.get("lang"), r.get("id"), d, rating, r.get("version"), r.get("body")));
			}
		} catch (IOException e) {
			throw new SeedLoadException("리뷰 CSV를 읽지 못함: " + file.getFileName());
		} catch (IllegalStateException e) {
			throw new SeedLoadException("리뷰 CSV 형식이 잘못됨");
		}
		return rows;
	}

	private static void writePostIds(Path file, List<Post> export) {
		try {
			Files.createDirectories(file.getParent());
			try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
					CSVPrinter p = new CSVPrinter(w, CSVFormat.RFC4180.builder().setRecordSeparator("\n").get())) {
				p.printRecord("post_id", "channel", "source_ref", "package_id", "lang");
				for (Post post : export) {
					p.printRecord(post.getId(), post.getChannel(), post.getSourceRef() == null ? "" : post.getSourceRef(),
							post.getPackageId(), post.getLang());
				}
			}
		} catch (IOException e) {
			throw new SeedLoadException("post-ids.csv를 쓰지 못함 (DB 적재는 끝남)");
		}
	}
}
