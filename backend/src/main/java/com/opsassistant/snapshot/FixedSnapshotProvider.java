package com.opsassistant.snapshot;

import com.opsassistant.app.App;
import com.opsassistant.app.AppMarketRepository;
import com.opsassistant.app.AppRepository;
import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.InfoCheckFact;
import com.opsassistant.counting.IssueFact;
import com.opsassistant.counting.JudgmentFact;
import com.opsassistant.counting.MarketRange;
import com.opsassistant.counting.RequiredInfoRule;
import com.opsassistant.counting.UpdateFact;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueMembership;
import com.opsassistant.issue.IssueMembershipRepository;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.manual.ManualClauseRepository;
import com.opsassistant.post.PostInfoCheckRepository;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.update.AppUpdateRepository;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 앱별 고정 데이터 스냅샷을 DB에서 읽어 메모리에 둔다. 글 본문은 읽지 않는다.
 * 고정 데이터를 쓰는 코드(시드 처리, 테스트 데이터 적재)는 쓴 뒤 {@link #invalidateAll()}을 부른다.
 */
@Component
public class FixedSnapshotProvider {

	private final Map<String, FixedSnapshot> cache = new ConcurrentHashMap<>();
	private final AppRepository apps;
	private final AppMarketRepository markets;
	private final AppUpdateRepository updates;
	private final PostRepository posts;
	private final PostJudgmentRepository judgments;
	private final IssueMembershipRepository memberships;
	private final IssueRepository issues;
	private final PostInfoCheckRepository infoChecks;
	private final ManualClauseRepository clauses;
	private final TransactionTemplate readOnlyTx;

	public FixedSnapshotProvider(AppRepository apps, AppMarketRepository markets, AppUpdateRepository updates,
			PostRepository posts, PostJudgmentRepository judgments, IssueMembershipRepository memberships,
			IssueRepository issues, PostInfoCheckRepository infoChecks, ManualClauseRepository clauses,
			TransactionTemplate transactionTemplate) {
		this.apps = apps;
		this.markets = markets;
		this.updates = updates;
		this.posts = posts;
		this.judgments = judgments;
		this.memberships = memberships;
		this.issues = issues;
		this.infoChecks = infoChecks;
		this.clauses = clauses;
		this.readOnlyTx = new TransactionTemplate(transactionTemplate.getTransactionManager());
		this.readOnlyTx.setReadOnly(true);
	}

	/** 없는 앱이면 404 NOT_FOUND. */
	public FixedSnapshot get(String packageId) {
		FixedSnapshot cached = cache.get(packageId);
		if (cached != null) {
			return cached;
		}
		FixedSnapshot loaded = readOnlyTx.execute(tx -> load(packageId));
		FixedSnapshot previous = cache.putIfAbsent(packageId, loaded);
		return previous != null ? previous : loaded;
	}

	public void invalidateAll() {
		cache.clear();
	}

	private FixedSnapshot load(String packageId) {
		App app = apps.findById(packageId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));

		Map<String, JudgmentFact> judgmentMap = judgments.findFactsByPackageId(packageId).stream()
				.collect(Collectors.toUnmodifiableMap(JudgmentFact::postId, Function.identity()));
		Map<String, String> membership = memberships.findByPackageId(packageId).stream()
				.collect(Collectors.toUnmodifiableMap(IssueMembership::getPostId, IssueMembership::getIssueId));
		List<IssueFact> issueFacts = issues
				.findByPackageIdAndOriginInOrderById(packageId, EnumSet.of(IssueOrigin.FIXED, IssueOrigin.PENDING_REPLAY))
				.stream()
				.map(FixedSnapshotProvider::toFact)
				.toList();
		List<UpdateFact> updateFacts = updates.findByPackageId(packageId).stream()
				.sorted(Comparator.comparing(u -> u.getId()))
				.map(u -> new UpdateFact(u.getId(), u.getLabel(), u.getKind(), u.getBaseDate(), u.getBaseDateEstimated(),
						u.getPlanned()))
				.toList();
		List<MarketRange> ranges = markets.findByIdPackageId(packageId).stream()
				.map(m -> new MarketRange(m.getMarket(), m.getRangeStart(), m.getRangeEnd()))
				.sorted(Comparator.comparing(MarketRange::market))
				.toList();
		List<InfoCheckFact> checks = infoChecks.findByPackageId(packageId).stream()
				.map(c -> new InfoCheckFact(c.getPostId(), c.getInfoKey(), c.getStatus()))
				.toList();
		List<RequiredInfoRule> rules = clauses.findByKindOrderById(ClauseKind.REQUIRED_INFO).stream()
				.map(c -> new RequiredInfoRule(c.getInfoKey(), c.getId(), c.getTitle(), channels(c.getTargetChannels())))
				.toList();

		return new FixedSnapshot(packageId, app.getProcessed(), List.copyOf(posts.findFactsByPackageId(packageId)),
				judgmentMap, membership, issueFacts, updateFacts, ranges, checks, rules);
	}

	static IssueFact toFact(Issue i) {
		return new IssueFact(i.getId(), i.getOrigin(), i.getVisitorId(), i.getTitle());
	}

	private static Set<Channel> channels(List<String> names) {
		return names.stream().map(Channel::valueOf).collect(Collectors.toUnmodifiableSet());
	}
}
