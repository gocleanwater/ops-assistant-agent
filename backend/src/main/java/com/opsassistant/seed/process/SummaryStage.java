package com.opsassistant.seed.process;

import com.opsassistant.post.Post;
import com.opsassistant.post.PostSummary;
import com.opsassistant.post.PostSummaryRepository;
import com.opsassistant.seed.port.BudgetExceededException;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.prompt.LlmJson;
import com.opsassistant.seed.prompt.PostInput;
import com.opsassistant.seed.prompt.PromptFactory;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 글 요약 — 시드 처리 ⑦ (FR-42). 판정(post_judgment)이 있는데 요약(post_summary)이 없는 글마다 Claude를 불러 글쓴이가 무엇을 말하는지
 * 한국어·일본어·영어 한두 문장으로 받아 저장한다. 재생 대기 글도 판정이 있으면 대상이다.
 * <ul>
 * <li>재개: 요약이 있는 글은 건너뛴다. 요약은 글 본문에만 달려 있어 재처리(reprocess)로 지우지 않는다.</li>
 * <li>응답 검증: ko·ja·en이 모두 있고 비어 있지 않으며 400자 이하. 맞지 않으면 한 번 다시 요청한다({@link StructuredCall}).</li>
 * <li>검증 실패나 호출 실패는 그 글의 요약만 남기지 않고 다음 글로 넘어간다. 경고 로그에는 글 ID만 찍고 본문·응답은 찍지 않는다.
 * 예산 초과만 그대로 던진다(다른 호출과 같음).</li>
 * </ul>
 * 컨트롤러에서 닿지 않는다(시드 처리 전용).
 */
@Service
public class SummaryStage {

	static final int MAX_CHARS = 400;

	private static final Logger log = LoggerFactory.getLogger(SummaryStage.class);

	/** 검증을 통과한 요약 세 값. */
	record Summary(String ko, String ja, String en) {
	}

	private final PostSummaryRepository summaries;
	private final PromptFactory prompts;
	private final LlmPort llm;
	private final Clock clock;

	public SummaryStage(PostSummaryRepository summaries, PromptFactory prompts, @Lazy LlmPort llm, Clock clock) {
		this.summaries = summaries;
		this.prompts = prompts;
		this.llm = llm;
		this.clock = clock;
	}

	/** 판정은 있는데 요약이 없는 글을 글 ID 순으로 요약하고, 요약을 저장한 글 ID를 돌려준다. */
	public List<String> processAll() {
		List<String> done = new ArrayList<>();
		for (Post post : summaries.findJudgedPostsWithoutSummary()) {
			String postId = post.getId();
			try {
				PostInput input = new PostInput(postId, post.getChannel(), post.getLang(), post.getMarket(),
						post.getPostedOn(), post.getAppVersion(), post.getBody());
				Summary s = StructuredCall.callTwice(llm, prompts.postSummary(input), SummaryStage::parse, postId);
				summaries.save(new PostSummary(postId, s.ko(), s.ja(), s.en(),
						Instant.now(clock).truncatedTo(ChronoUnit.MICROS)));
				done.add(postId);
			} catch (BudgetExceededException e) {
				throw e;
			} catch (RuntimeException e) {
				// 원인 메시지에는 입력이 들어갈 수 있어 종류만 찍는다.
				log.warn("글 {} 요약을 만들지 못했습니다({}). 요약 없이 계속합니다.", postId, e.getClass().getSimpleName());
			}
		}
		return done;
	}

	/** 구조에 맞지 않으면 null: 키가 없거나 문자열이 아님, 비어 있음, 400자 초과. */
	static Summary parse(JsonNode json) {
		String ko = LlmJson.text(json, "ko");
		String ja = LlmJson.text(json, "ja");
		String en = LlmJson.text(json, "en");
		return valid(ko) && valid(ja) && valid(en) ? new Summary(ko, ja, en) : null;
	}

	private static boolean valid(String text) {
		return text != null && !text.isBlank() && text.length() <= MAX_CHARS;
	}
}
