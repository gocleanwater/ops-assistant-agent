package com.opsassistant.seed.process;

import com.opsassistant.common.type.PostResult;
import com.opsassistant.common.type.SeedRole;
import com.opsassistant.counting.FixedSnapshot;
import com.opsassistant.counting.ReplayFact;
import com.opsassistant.counting.VisibleState;
import com.opsassistant.draft.DraftRepository;
import com.opsassistant.issue.Issue;
import com.opsassistant.issue.IssueRepository;
import com.opsassistant.post.Post;
import com.opsassistant.post.PostInfoCheck;
import com.opsassistant.post.PostInfoCheckRepository;
import com.opsassistant.post.PostJudgment;
import com.opsassistant.post.PostJudgmentRepository;
import com.opsassistant.post.PostRepository;
import com.opsassistant.seed.SeedCommandException;
import com.opsassistant.snapshot.FixedSnapshotProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 재생 대기 글 — 시드 처리 ⑤ (기능명세서 3.5, FR-20, NFR-11). 초기 글 처리(③)와 이슈별 처리(④)가 끝난 고정 데이터를 기준으로 재생 대기 글을
 * <b>한 건씩 따로</b> 다섯 단계로 처리하고, 과정(run·run_step)과 결과(post_judgment: 붙을 이슈, 재생 뒤의 이슈 요약)만 저장한다. 고정 소속
 * (issue_membership)과 고정 이슈의 요약·초안은 바꾸지 않는다. 그래서 앞 재생 대기 글의 결과가 뒤 글의 후보·건수에 들어가지 않는다.
 * <ul>
 * <li>ATTACHED: 그 글 한 건의 필수 정보 확인(3.3 ②~③)을 post_info_check에 저장한다(글 처리와 같은 트랜잭션).</li>
 * <li>NEW_ISSUE: 이슈는 PENDING_REPLAY로 만들고, 그 글을 재생한 소속으로 이슈별 처리(해석·매뉴얼 검색·필수 정보 확인·할 일·티켓·확인 질문)를
 * 돌려 저장한다(글 처리 저장 뒤 별도 트랜잭션).</li>
 * </ul>
 * 글 처리 단계의 포트 실패는 초기 글과 같이 HOLD(PROCESS_FAILED)로 저장한다. 필수 정보 확인·이슈별 처리의 포트 실패와 예산 초과는 잡지 않는다:
 * 시드 처리를 멈추고, 다시 돌리면 이어서 한다({@link #processAll}). 컨트롤러에서 닿지 않는다(시드 처리 전용).
 */
@Service
public class PendingPostStage {

	private final PostRepository posts;
	private final PostJudgmentRepository judgments;
	private final IssueRepository issues;
	private final PostInfoCheckRepository infoChecks;
	private final DraftRepository drafts;
	private final PostProcessor processor;
	private final IssueStage issueStage;
	private final FixedSnapshotProvider snapshots;
	private final TransactionTemplate tx;

	public PendingPostStage(PostRepository posts, PostJudgmentRepository judgments, IssueRepository issues,
			PostInfoCheckRepository infoChecks, DraftRepository drafts, PostProcessor processor, IssueStage issueStage,
			FixedSnapshotProvider snapshots, TransactionTemplate tx) {
		this.posts = posts;
		this.judgments = judgments;
		this.issues = issues;
		this.infoChecks = infoChecks;
		this.drafts = drafts;
		this.processor = processor;
		this.issueStage = issueStage;
		this.snapshots = snapshots;
		this.tx = tx;
	}

	/**
	 * 그 앱의 재생 대기 글을 글 ID 순으로 처리하고 처리한 글 ID를 돌려준다. 재개: 판정이 있는 글은 건너뛴다. 다만 NEW_ISSUE인데 그 이슈의 티켓
	 * 초안이 없으면(이슈별 처리 중에 멈춤) 이슈별 처리만 다시 한다. 끝에 "이슈마다 재생 대기 ATTACHED 글은 한 건까지"를 검사하고, 어기면
	 * {@link SeedCommandException}으로 시드 처리를 실패로 끝낸다(저장한 결과는 고치지 않는다).
	 */
	public List<String> processAll(String packageId) {
		List<String> done = new ArrayList<>();
		for (Post post : posts.findByPackageIdAndSeedRoleOrderById(packageId, SeedRole.PENDING)) {
			PostJudgment existing = judgments.findById(post.getId()).orElse(null);
			if (existing == null) {
				processOne(post.getId());
				done.add(post.getId());
			} else if (existing.getResult() == PostResult.NEW_ISSUE
					&& !drafts.existsById(DraftStep.ticketId(existing.getIssueId()))) {
				processNewIssue(post.getId(), existing.getIssueId());
				done.add(post.getId());
			}
		}
		checkOnePerIssue(packageId);
		return done;
	}

	/** 재생 대기 글 한 건을 처리하고 저장한다. 없는 글이나 재생 대기 글이 아니면 IllegalArgumentException. */
	public PostOutcome processOne(String postId) {
		Post post = posts.findById(postId).orElseThrow(() -> new IllegalArgumentException("없는 글: " + postId));
		if (post.getSeedRole() != SeedRole.PENDING) {
			throw new IllegalArgumentException("재생 대기 글이 아님: " + postId);
		}
		ProcessedPost done = processor.computePending(post);
		PostJudgment j = done.judgment();
		List<PostInfoCheck> checks = j.getResult() == PostResult.ATTACHED ? issueStage.checkInfo(List.of(postId))
				: List.of();
		tx.executeWithoutResult(status -> {
			processor.store(done, false);
			if (!checks.isEmpty()) {
				infoChecks.deleteAll(infoChecks.findByIdPostId(postId));
				infoChecks.flush();
				infoChecks.saveAll(checks);
			}
		});
		snapshots.invalidateAll();
		if (j.getResult() == PostResult.NEW_ISSUE) {
			processNewIssue(postId, j.getIssueId());
		}
		return new PostOutcome(postId, j.getResult(), j.getHoldReason(), j.getIssueId(), PostProcessor.runId(postId),
				done.steps());
	}

	/** 새 PENDING_REPLAY 이슈의 이슈별 처리: 그 글을 재생한 소속으로 센다. */
	private void processNewIssue(String postId, String issueId) {
		Issue issue = issues.findById(issueId).orElseThrow(() -> new IllegalStateException("없는 이슈: " + issueId));
		FixedSnapshot s = snapshots.get(issue.getPackageId());
		VisibleState replayed = VisibleState.of(s, List.of(new ReplayFact(postId)), List.of(), List.of());
		issueStage.saveResult(issueStage.compute(issue, s, replayed));
	}

	/** 기능명세서 3.5, ERD 3.2 검사: 재생 대기 ATTACHED 글은 issue_id마다 한 건까지. 문구에는 글·이슈 ID만 넣는다. */
	private void checkOnePerIssue(String packageId) {
		List<String> pendingIds = posts.findByPackageIdAndSeedRoleOrderById(packageId, SeedRole.PENDING).stream()
				.map(Post::getId).toList();
		Map<String, List<String>> byIssue = judgments.findAllById(pendingIds).stream()
				.filter(j -> j.getResult() == PostResult.ATTACHED && j.getIssueId() != null)
				.collect(Collectors.groupingBy(PostJudgment::getIssueId, TreeMap::new,
						Collectors.mapping(PostJudgment::getPostId, Collectors.toList())));
		List<String> violations = byIssue.entrySet().stream()
				.filter(e -> e.getValue().size() > 1)
				.map(e -> e.getKey() + "(" + String.join(", ", e.getValue().stream().sorted().toList()) + ")")
				.toList();
		if (!violations.isEmpty()) {
			throw new SeedCommandException("같은 이슈에 붙는 재생 대기 글이 두 건 이상입니다: " + String.join(" · ", violations)
					+ ". 결과를 고치지 말고 시드 확정표의 재생 대기 글 선택을 바꾼 뒤 재처리하세요.");
		}
	}
}
