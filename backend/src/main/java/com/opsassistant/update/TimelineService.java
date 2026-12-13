package com.opsassistant.update;

import com.opsassistant.common.type.IssueStatus;
import com.opsassistant.common.type.PrepCardStatus;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.UpdateStatus;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.CountRules;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.HoldAndUngroupedCounter;
import com.opsassistant.counting.IssueAggregate;
import com.opsassistant.counting.IssueAggregator;
import com.opsassistant.counting.IssueFact;
import com.opsassistant.counting.IssueSortKey;
import com.opsassistant.counting.IssueSorter;
import com.opsassistant.counting.UpdateFact;
import com.opsassistant.counting.UpdateStatusCalculator;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.issue.IssueStatusResolver;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostRepository;
import com.opsassistant.prepcard.PrepCardQueryService;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import com.opsassistant.snapshot.VisibleStateService;
import com.opsassistant.common.dto.ChannelCountsDto;
import com.opsassistant.common.dto.CountDto;
import com.opsassistant.update.dto.PendingPostDto;
import com.opsassistant.update.dto.TimelineIssueDto;
import com.opsassistant.update.dto.TimelineResponse;
import com.opsassistant.update.dto.TimelineUpdateDto;
import com.opsassistant.visitor.VisitorReleaseNote;
import com.opsassistant.visitor.VisitorReleaseNoteRepository;
import com.opsassistant.visitor.VisitorReplay;
import com.opsassistant.visitor.VisitorReplayRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 타임라인 조립. 숫자·판정·정렬은 counting 패키지의 계산기에서 가져온다. */
@Service
public class TimelineService {

	private static final Comparator<UpdateFact> LATEST_FIRST = Comparator.comparing(UpdateFact::baseDate).reversed()
			.thenComparing(UpdateFact::id);

	private final FixedSnapshotProvider snapshots;
	private final VisibleStateService visibleStates;
	private final AppUpdateRepository updateRows;
	private final PostRepository posts;
	private final VisitorReplayRepository replays;
	private final VisitorReleaseNoteRepository releaseNotes;
	private final IssueStatusResolver statusResolver;
	private final PrepCardQueryService prepCards;
	private final OpsProperties props;

	public TimelineService(FixedSnapshotProvider snapshots, VisibleStateService visibleStates,
			AppUpdateRepository updateRows, PostRepository posts, VisitorReplayRepository replays,
			VisitorReleaseNoteRepository releaseNotes, IssueStatusResolver statusResolver, PrepCardQueryService prepCards,
			OpsProperties props) {
		this.snapshots = snapshots;
		this.visibleStates = visibleStates;
		this.updateRows = updateRows;
		this.posts = posts;
		this.replays = replays;
		this.releaseNotes = releaseNotes;
		this.statusResolver = statusResolver;
		this.prepCards = prepCards;
		this.props = props;
	}

	@Transactional(readOnly = true)
	public TimelineResponse timeline(String packageId, String visitorId) {
		FixedSnapshot snapshot = snapshots.get(packageId); // 없는 앱이면 404
		VisibleState state = visibleStates.forVisitor(packageId, visitorId);
		CountRules rules = visibleStates.rules();

		List<IssueAggregate> aggregates = state.visibleIssues().stream()
				.map(IssueFact::id)
				.map(id -> IssueAggregator.aggregate(id, state, snapshot, rules))
				.toList();
		Map<String, IssueStatus> statuses = statusResolver.resolveAll(
				aggregates.stream().map(IssueAggregate::issueId).toList(), visitorId);
		Map<String, String> titles = state.visibleIssues().stream()
				.collect(Collectors.toMap(IssueFact::id, IssueFact::title));

		Map<String, List<IssueAggregate>> byBaseUpdate = new HashMap<>();
		List<IssueAggregate> unbound = new ArrayList<>();
		for (IssueAggregate a : aggregates) {
			if (a.baseUpdate() == null) {
				unbound.add(a);
			} else {
				byBaseUpdate.computeIfAbsent(a.baseUpdate().id(), k -> new ArrayList<>()).add(a);
			}
		}

		Map<String, AppUpdate> rowById = updateRows.findByPackageId(packageId).stream()
				.collect(Collectors.toMap(AppUpdate::getId, u -> u));
		List<VisitorReleaseNote> registrations = releaseNotes.findByIdVisitorId(visitorId).stream()
				.filter(r -> rowById.containsKey(r.getUpdateId()))
				.toList();
		Set<String> registered = registrations.stream()
				.map(VisitorReleaseNote::getUpdateId)
				.collect(Collectors.toSet());
		Map<String, PrepCardStatus> cardStatuses = prepCards.statusesFor(visitorId, registrations);

		List<TimelineUpdateDto> updates = orderedUpdates(snapshot.updates(), rules).stream()
				.map(u -> {
					AppUpdate row = rowById.get(u.id());
					UpdateStatus status = UpdateStatusCalculator.status(u, rules);
					Boolean noteRegistered = status == UpdateStatus.PLANNED ? registered.contains(u.id()) : null;
					// 예정 업데이트에서 등록 뒤에만 카드 상태(API 1.2).
					PrepCardStatus cardStatus = Boolean.TRUE.equals(noteRegistered) ? cardStatuses.get(u.id()) : null;
					List<TimelineIssueDto> issues = issueDtos(byBaseUpdate.getOrDefault(u.id(), List.of()), titles,
							statuses);
					return new TimelineUpdateDto(u.id(), u.kind(), u.label(), u.baseDate(), u.baseDateEstimated(),
							status, row.getSynthetic(), noteRegistered, cardStatus, issues);
				})
				.toList();

		return new TimelineResponse(packageId,
				ChannelCountsDto.from(HoldAndUngroupedCounter.holdCounts(state)),
				ChannelCountsDto.from(HoldAndUngroupedCounter.ungroupedHighCounts(state, snapshot)),
				ChannelCountsDto.from(HoldAndUngroupedCounter.notGroupedCounts(state)),
				pendingPosts(packageId, visitorId, snapshot), updates, issueDtos(unbound, titles, statuses));
	}

	/** 예정(기준일 늦은 순, 같으면 ID 오름차순) → 기준일 있는 나머지(늦은 순) → 기준일 없음(ID 순). */
	private static List<UpdateFact> orderedUpdates(List<UpdateFact> all, CountRules rules) {
		List<UpdateFact> planned = new ArrayList<>();
		List<UpdateFact> dated = new ArrayList<>();
		List<UpdateFact> unknown = new ArrayList<>();
		for (UpdateFact u : all) {
			switch (UpdateStatusCalculator.status(u, rules)) {
				case PLANNED -> planned.add(u);
				case DATE_UNKNOWN -> unknown.add(u);
				default -> dated.add(u);
			}
		}
		planned.sort(LATEST_FIRST);
		dated.sort(LATEST_FIRST);
		unknown.sort(Comparator.comparing(UpdateFact::id));
		List<UpdateFact> result = new ArrayList<>(planned);
		result.addAll(dated);
		result.addAll(unknown);
		return result;
	}

	private static List<TimelineIssueDto> issueDtos(List<IssueAggregate> aggregates, Map<String, String> titles,
			Map<String, IssueStatus> statuses) {
		return aggregates.stream()
				.sorted(Comparator.comparing(
						(IssueAggregate a) -> new IssueSortKey(a.issueId(), a.urgency(), a.postCount()),
						IssueSorter.COMPARATOR))
				.map(a -> new TimelineIssueDto(a.issueId(), titles.get(a.issueId()), TypeLabel.BUG, a.urgency(),
						statuses.get(a.issueId()), a.empty(), a.hasSynthetic(),
						a.counts().stream().map(CountDto::from).toList(), ChannelCountsDto.from(a.channelCounts())))
				.toList();
	}

	/**
	 * 재생 대기 글 목록(글 ID 순). 지금 쓰는 고정 데이터 스냅샷에 판정이 있는 글만 낸다(기능명세서 3.5). 추가 적재(load-pending)로 막 들어와
	 * 아직 시드 처리 ⑤를 거치지 않은 글이나, 처리는 끝났지만 백엔드가 아직 예전 스냅샷을 쓰는 동안의 글은 재생해도 404이거나 반영되지 않으므로
	 * 보이지 않게 한다.
	 */
	private List<PendingPostDto> pendingPosts(String packageId, String visitorId, FixedSnapshot snapshot) {
		Set<String> played = replays.findByVisitorIdAndPackageId(visitorId, packageId).stream()
				.map(VisitorReplay::getPostId)
				.collect(Collectors.toSet());
		return posts.findByPackageIdAndSeedRoleOrderById(packageId, SeedRole.PENDING).stream()
				.filter(p -> snapshot.judgments().containsKey(p.getId()))
				.map(p -> new PendingPostDto(p.getId(), p.getChannel(), p.getLang(), preview(p),
						played.contains(p.getId()), p.getSynthetic()))
				.toList();
	}

	/** 본문 앞 N자(코드포인트 기준). 전체 본문은 응답에 내지 않는다. */
	private String preview(Post p) {
		String body = p.getBody();
		int limit = props.pendingPreviewChars();
		if (body.codePointCount(0, body.length()) <= limit) {
			return body;
		}
		return body.substring(0, body.offsetByCodePoints(0, limit));
	}
}
