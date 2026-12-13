package com.opsassistant.snapshot;

import com.opsassistant.common.type.IssueOrigin;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.CountRules;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.IssueFact;
import com.opsassistant.counting.MoveFact;
import com.opsassistant.counting.ReplayFact;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.visitor.VisitorPostMoveRepository;
import com.opsassistant.visitor.VisitorReplayRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 고정 데이터 스냅샷에 방문자 한 명의 상태(재생, 옮긴 기록, 그 방문자가 만든 이슈)를 얹는다. */
@Service
public class VisibleStateService {

	private final FixedSnapshotProvider snapshots;
	private final VisitorReplayRepository replays;
	private final VisitorPostMoveRepository moves;
	private final IssueRepository issues;
	private final CountRules rules;

	public VisibleStateService(FixedSnapshotProvider snapshots, VisitorReplayRepository replays,
			VisitorPostMoveRepository moves, IssueRepository issues, OpsProperties props) {
		this.snapshots = snapshots;
		this.replays = replays;
		this.moves = moves;
		this.issues = issues;
		this.rules = new CountRules(props.windowDays(), props.minDenominator(), props.increaseMinCount(),
				props.increaseMinRatePoint(), props.processedFrom(), props.processedTo(), props.demoDate());
	}

	@Transactional(readOnly = true)
	public VisibleState forVisitor(String packageId, String visitorId) {
		FixedSnapshot s = snapshots.get(packageId);
		List<ReplayFact> replayFacts = replays.findByVisitorIdAndPackageId(visitorId, packageId).stream()
				.map(r -> new ReplayFact(r.getPostId(), r.getLiveResult() == null ? null : r.getLiveResult().judgment()))
				.toList();
		List<MoveFact> moveFacts = moves.findByVisitorIdAndPackageId(visitorId, packageId).stream()
				.map(m -> new MoveFact(m.getId(), m.getPostId(), m.getFromIssueId(), m.getToIssueId(), m.getToState(),
						m.getMovedAt()))
				.toList();
		List<IssueFact> visitorIssues = issues
				.findByPackageIdAndVisitorIdAndOriginOrderById(packageId, visitorId, IssueOrigin.VISITOR).stream()
				.map(FixedSnapshotProvider::toFact)
				.toList();
		return VisibleState.of(s, replayFacts, moveFacts, visitorIssues);
	}

	public VisibleState basis(String packageId) {
		return VisibleState.basis(snapshots.get(packageId));
	}

	public CountRules rules() {
		return rules;
	}
}
