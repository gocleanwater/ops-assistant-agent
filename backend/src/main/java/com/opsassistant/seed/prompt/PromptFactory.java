package com.opsassistant.seed.prompt;

import com.opsassistant.common.type.ActionKind;
import com.opsassistant.common.type.BugSymptom;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import com.opsassistant.common.type.Severity;
import com.opsassistant.common.type.TypeLabel;
import com.opsassistant.common.type.Urgency;
import com.opsassistant.common.type.Verdict;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.counting.CountLine;
import com.opsassistant.counting.MissingInfo;
import com.opsassistant.counting.PeriodCount;
import com.opsassistant.seed.port.CallType;
import com.opsassistant.seed.port.LlmCall;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * 호출 종류마다 {@link LlmCall}을 만든다(기능명세서 3장). 프롬프트 글은 resources/prompts/*.txt에 있고 여기서 값을 끼운다.
 * 긴급도는 typeJudge의 출력 설명에만 나온다(FR-48). 어떤 입력에도 계정·제재·거래 기록은 없다(NFR-03).
 */
@Component
public class PromptFactory {

	static final String USER_POST = "user_post";
	static final String RELEASE_NOTE = "release_note";
	static final String MANUAL_CLAUSE = "manual_clause";
	static final String ISSUE_SUMMARY = "issue_summary";
	private static final List<String> TAGS = List.of(USER_POST, RELEASE_NOTE, MANUAL_CLAUSE, ISSUE_SUMMARY);

	private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");
	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private static final Map<Verdict, String> VERDICT_KO = Map.of(Verdict.INCREASE, "증가", Verdict.NO_CHANGE, "변화 없음",
			Verdict.DECREASE, "감소", Verdict.LOW_SAMPLE, "판단 보류", Verdict.OUT_OF_RANGE, "비교 불가");

	private final int maxOutputTokens;
	private final String guard;
	private final Map<String, String> texts = new LinkedHashMap<>();

	private final String typeJudgeSchema;
	private final String groupingSchema;
	private final String summarySchema;
	private final String impactSchema;
	private final String infoCheckSchema;
	private final String actionsSchema;
	private final String ticketSchema;
	private final String questionSchema;
	private final String prepItemSchema;
	private final String postSummarySchema;

	public PromptFactory(OpsProperties ops) {
		if (ops.maxOutputTokens() == null) {
			throw new IllegalStateException("ops.max-output-tokens가 비어 있다");
		}
		this.maxOutputTokens = ops.maxOutputTokens();
		this.guard = load("guard-system").strip();
		for (String name : List.of("type-judge-system", "type-judge-user", "grouping-system", "grouping-user",
				"summary-system", "summary-user", "impact-system", "impact-user", "impact-retry", "info-check-system",
				"info-check-user", "actions-system", "actions-user", "ticket-system", "ticket-user", "question-system",
				"question-user", "prep-item-system", "prep-item-user", "prep-item-retry", "post-summary-system",
				"post-summary-user")) {
			texts.put(name, load(name).strip());
		}

		typeJudgeSchema = json(object(props(
				"typeLabel", enumProp(TypeLabel.values()),
				"bugSymptom", enumProp(BugSymptom.values()),
				"symptomKo", string(),
				"urgency", enumProp(Urgency.values()),
				"urgencyReason", string())));
		groupingSchema = json(object(props(
				"decision", enumProp(GroupingDecision.values()),
				"issueId", string(),
				"stage", string(),
				"reason", string(),
				"newIssueTitle", string())));
		summarySchema = json(object(props("summary", string())));
		impactSchema = json(object(props("relatedChangeItemId", string(), "reason", string())));
		infoCheckSchema = json(object(props("results", array(object(props(
				"infoKey", enumProp(InfoKey.values()),
				"status", enumProp(InfoStatus.values())))))));
		ObjectNode nullableBoolean = NODES.objectNode();
		nullableBoolean.putArray("type").add("boolean").add("null");
		actionsSchema = json(object(props("items", array(object(props(
				"kind", enumProp(ActionKind.values()),
				"text", string(),
				"clauseId", string(),
				"owner", string(),
				"due", string(),
				"done", nullableBoolean))))));
		ticketSchema = json(object(props(
				"title", string(),
				"symptom", string(),
				"reproHints", string(),
				"severity", enumProp(Severity.values()),
				"severityReason", string())));
		questionSchema = json(object(props("body", string())));
		prepItemSchema = json(object(props(
				"basisIssueId", string(),
				"basisClauseIds", array(string()),
				"basisIssueReason", string(),
				"basisClauseReason", string(),
				"expectedInquiries", array(string()),
				"preCheckRequest", string(),
				"answerTemplateKo", string(),
				"answerTemplateJa", string(),
				"answerTemplateJaKo", string(),
				"watchItem", string())));
		postSummarySchema = json(object(props("ko", string(), "ja", string(), "en", string())));
	}

	// ---- 호출 ----

	/** 1단계 유형 판단. 입력은 본문·채널·언어만 쓴다. */
	public LlmCall typeJudge(PostInput post) {
		String user = fill("type-judge-user", Map.of(
				"channel", String.valueOf(post.channel()),
				"lang", orUnknown(post.lang()),
				"post", TagSanitizer.wrap(USER_POST, post.body())));
		return call(CallType.TYPE_JUDGE, "type-judge-system", user, typeJudgeSchema);
	}

	/** 3단계 묶기 판단. */
	public LlmCall grouping(PostInput post, String symptomKo, List<CandidateIssue> candidates) {
		String list = candidates.isEmpty() ? "(후보 이슈 없음)"
				: candidates.stream().map(this::candidate).collect(Collectors.joining("\n\n"));
		String user = fill("grouping-user", Map.of(
				"postedOn", post.postedOn() == null ? "모름" : post.postedOn().toString(),
				"appVersion", orUnknown(post.appVersion()),
				"market", post.market() == null ? "모름" : post.market().name(),
				"lang", orUnknown(post.lang()),
				"symptomKo", plain(symptomKo),
				"post", TagSanitizer.wrap(USER_POST, post.body()),
				"candidates", list));
		return call(CallType.GROUPING, "grouping-system", user, groupingSchema);
	}

	/** 4단계 이슈 요약 갱신. */
	public LlmCall summary(String existingSummary, String symptomKo, String stage) {
		String user = fill("summary-user", Map.of(
				"summary", TagSanitizer.wrap(ISSUE_SUMMARY, existingSummary),
				"symptomKo", plain(symptomKo),
				"stage", plain(stage)));
		return call(CallType.SUMMARY, "summary-system", user, summarySchema);
	}

	/** 영향 해석(3.2). */
	public LlmCall impact(String issueSummary, List<CountLine> counts, List<ChangeItemInput> items) {
		String user = fill("impact-user", Map.of(
				"summary", TagSanitizer.wrap(ISSUE_SUMMARY, issueSummary),
				"counts", counts(counts),
				"items", items.isEmpty() ? "(변경 항목 없음)"
						: items.stream().map(this::changeItem).collect(Collectors.joining("\n"))));
		return call(CallType.IMPACT, "impact-system", user, impactSchema);
	}

	/** 앞 응답의 reason에 "원인"이 있었을 때 한 번 다시 요청한다. */
	public LlmCall impactRetry(String issueSummary, List<CountLine> counts, List<ChangeItemInput> items) {
		LlmCall first = impact(issueSummary, counts, items);
		return new LlmCall(first.type(), first.system(), first.user() + "\n\n" + texts.get("impact-retry"),
				first.outputSchemaJson(), first.maxOutputTokens());
	}

	/** 매뉴얼 대조 3번: 글 본문에 필수 정보가 있는지. */
	public LlmCall infoCheck(PostInput post, List<ClauseInput> requiredInfoClauses) {
		String user = fill("info-check-user", Map.of(
				"post", TagSanitizer.wrap(USER_POST, post.body()),
				"clauses", clauses(requiredInfoClauses)));
		return call(CallType.INFO_CHECK, "info-check-system", user, infoCheckSchema);
	}

	/** 매뉴얼 대조 5번: 다음 할 일. */
	public LlmCall actions(String issueSummary, List<MissingInfo> missingInfo, List<CountLine> counts,
			List<ClauseInput> clauses) {
		String user = fill("actions-user", Map.of(
				"summary", TagSanitizer.wrap(ISSUE_SUMMARY, issueSummary),
				"missing", missing(missingInfo),
				"counts", counts(counts),
				"clauses", clauses(clauses)));
		return call(CallType.ACTIONS, "actions-system", user, actionsSchema);
	}

	/** 개발팀 티켓 초안의 서술 칸(3.4). */
	public LlmCall ticket(String issueSummary, List<SymptomStage> posts, List<CountLine> counts,
			List<ClauseInput> handoffClauses) {
		String list = posts.isEmpty() ? "(없음)"
				: posts.stream().map(p -> "- 증상: " + plain(p.symptomKo()) + " / 발생 단계: " + plain(p.stage()))
						.collect(Collectors.joining("\n"));
		String user = fill("ticket-user", Map.of(
				"summary", TagSanitizer.wrap(ISSUE_SUMMARY, issueSummary),
				"posts", list,
				"counts", counts(counts),
				"clauses", clauses(handoffClauses)));
		return call(CallType.TICKET, "ticket-system", user, ticketSchema);
	}

	/** 확인 질문 초안(3.4, FR-32). */
	public LlmCall question(String issueSummary, List<MissingInfo> missingInfo, List<ClauseInput> requiredInfoClauses) {
		String user = fill("question-user", Map.of(
				"summary", TagSanitizer.wrap(ISSUE_SUMMARY, issueSummary),
				"missing", missing(missingInfo),
				"clauses", clauses(requiredInfoClauses)));
		return call(CallType.QUESTION, "question-system", user, questionSchema);
	}

	/** 준비 카드 항목 하나(3.6). 변경 항목은 &lt;release_note&gt;로, 후보 이슈 요약은 &lt;issue_summary&gt;로 감싼다. */
	public LlmCall prepItem(ChangeItemInput item, List<PrepCandidateInput> candidates, List<ClauseInput> clauses) {
		String list = candidates.isEmpty() ? "(후보 이슈 없음)"
				: candidates.stream().map(this::prepCandidate).collect(Collectors.joining("\n\n"));
		String user = fill("prep-item-user", Map.of(
				"item", changeItem(item),
				"candidates", list,
				"clauses", clauses(clauses)));
		return call(CallType.PREP_ITEM, "prep-item-system", user, prepItemSchema);
	}

	/** 앞 응답의 서술 칸에 "예측"이 있었을 때 한 번 다시 요청한다. */
	public LlmCall prepItemRetry(ChangeItemInput item, List<PrepCandidateInput> candidates, List<ClauseInput> clauses) {
		LlmCall first = prepItem(item, candidates, clauses);
		return new LlmCall(first.type(), first.system(), first.user() + "\n\n" + texts.get("prep-item-retry"),
				first.outputSchemaJson(), first.maxOutputTokens());
	}

	/** 글 요약(시드 처리 ⑦, FR-42). 입력은 본문과 언어만 쓴다. 본문은 &lt;user_post&gt;로 감싼다. */
	public LlmCall postSummary(PostInput post) {
		String user = fill("post-summary-user", Map.of(
				"lang", orUnknown(post.lang()),
				"post", TagSanitizer.wrap(USER_POST, post.body())));
		return call(CallType.POST_SUMMARY, "post-summary-system", user, postSummarySchema);
	}

	// ---- 입력 글 만들기 ----

	private String prepCandidate(PrepCandidateInput c) {
		ChangeItemInput related = c.relatedChangeItem();
		String relatedLine = related == null ? "관련 가능성 항목 없음"
				: "관련 가능성 항목: " + plain(related.id()) + " / 종류: " + related.kind() + " / 제목: "
						+ TagSanitizer.wrap(RELEASE_NOTE, nullToEmpty(related.title()));
		return "이슈 ID: " + plain(c.issueId()) + "\n"
				+ "이름: " + plain(c.title()) + "\n"
				+ TagSanitizer.wrap(ISSUE_SUMMARY, c.summary()) + "\n"
				+ "마켓별 전후 건수와 판정\n" + counts(c.counts() == null ? List.of() : c.counts()) + "\n"
				+ relatedLine;
	}

	private LlmCall call(CallType type, String systemName, String user, String schema) {
		String system = guard + "\n\n" + texts.get(systemName);
		return new LlmCall(type, system, user, schema, maxOutputTokens);
	}

	private String candidate(CandidateIssue c) {
		StringBuilder sb = new StringBuilder();
		sb.append("이슈 ID: ").append(plain(c.issueId()))
				.append(" / 비슷한 글에서 나옴: ").append(c.fromSimilarPost() ? "예" : "아니오").append('\n');
		sb.append("이름: ").append(plain(c.title())).append('\n');
		sb.append(TagSanitizer.wrap(ISSUE_SUMMARY, c.summary())).append('\n');
		sb.append("대표 글:");
		List<String> excerpts = c.representativeExcerpts() == null ? List.of() : c.representativeExcerpts();
		if (excerpts.isEmpty()) {
			sb.append(" (없음)");
		}
		for (String excerpt : excerpts) {
			sb.append('\n').append(TagSanitizer.wrap(USER_POST, excerpt));
		}
		return sb.toString();
	}

	private String changeItem(ChangeItemInput item) {
		return "- ID: " + plain(item.id()) + " / 종류: " + item.kind() + "\n"
				+ TagSanitizer.wrap(RELEASE_NOTE, nullToEmpty(item.title()) + "\n" + nullToEmpty(item.description()));
	}

	private String clauses(List<ClauseInput> clauses) {
		if (clauses.isEmpty()) {
			return "(조항 없음)";
		}
		return clauses.stream().map(c -> {
			String head = "조항 ID: " + plain(c.clauseId()) + " / 번호: " + plain(c.number())
					+ (c.infoKey() == null ? "" : " / 정보 키: " + c.infoKey().name());
			return head + "\n" + TagSanitizer.wrap(MANUAL_CLAUSE, nullToEmpty(c.title()) + "\n" + nullToEmpty(c.body()));
		}).collect(Collectors.joining("\n\n"));
	}

	private String missing(List<MissingInfo> missingInfo) {
		if (missingInfo.isEmpty()) {
			return "(없음)";
		}
		return missingInfo.stream()
				.map(m -> "- " + m.infoKey().name() + "(" + plain(m.label()) + "): 필요한 제보 " + m.required() + "건 중 "
						+ m.missing() + "건 미확인, 조항 " + plain(m.clauseId()))
				.collect(Collectors.joining("\n"));
	}

	private String counts(List<CountLine> counts) {
		if (counts.isEmpty()) {
			return "(건수 없음)";
		}
		return counts.stream().map(c -> "- " + c.market().name() + ": 전 " + period(c.before()) + ", 후 "
				+ period(c.after()) + ", 판정 " + verdict(c)).collect(Collectors.joining("\n"));
	}

	private static String period(PeriodCount p) {
		if (p == null) {
			return "기간 없음";
		}
		return p.from() + "~" + p.to() + " 관련 " + p.related() + "건/전체 " + p.total() + "건(버전 모름 "
				+ p.versionUnknown() + "건)";
	}

	private static String verdict(CountLine c) {
		if (c.verdict() == null) {
			return "없음";
		}
		String text = VERDICT_KO.get(c.verdict()) + "(" + c.verdict().name() + ")";
		return c.outOfRangeReason() == null ? text : text + ", 사유 " + c.outOfRangeReason().name();
	}

	/** Claude가 만든 짧은 값(증상, 단계, 이름 등)은 태그로 감싸지 않으므로 알려진 태그를 모두 지운다. */
	private static String plain(String text) {
		String result = nullToEmpty(text);
		for (String tag : TAGS) {
			result = TagSanitizer.strip(result, tag);
		}
		return result;
	}

	private static String orUnknown(String text) {
		return text == null || text.isBlank() ? "모름" : plain(text);
	}

	private static String nullToEmpty(String text) {
		return text == null ? "" : text;
	}

	private String fill(String templateName, Map<String, String> values) {
		Matcher m = PLACEHOLDER.matcher(texts.get(templateName));
		StringBuilder sb = new StringBuilder();
		while (m.find()) {
			String value = values.get(m.group(1));
			if (value == null) {
				throw new IllegalStateException(templateName + "에 값이 없는 자리: " + m.group(1));
			}
			m.appendReplacement(sb, Matcher.quoteReplacement(value));
		}
		m.appendTail(sb);
		return sb.toString();
	}

	private static String load(String name) {
		String path = "prompts/" + name + ".txt";
		try (InputStream in = PromptFactory.class.getClassLoader().getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("프롬프트 파일이 없다: " + path);
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	// ---- 출력 구조(JSON Schema) ----

	private static Map<String, ObjectNode> props(Object... pairs) {
		Map<String, ObjectNode> map = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			map.put((String) pairs[i], (ObjectNode) pairs[i + 1]);
		}
		return map;
	}

	private static ObjectNode object(Map<String, ObjectNode> properties) {
		ObjectNode node = NODES.objectNode();
		node.put("type", "object");
		ObjectNode props = node.putObject("properties");
		ArrayNode required = node.putArray("required");
		properties.forEach((key, schema) -> {
			props.set(key, schema);
			required.add(key);
		});
		node.put("additionalProperties", false);
		return node;
	}

	private static ObjectNode array(ObjectNode items) {
		ObjectNode node = NODES.objectNode();
		node.put("type", "array");
		node.set("items", items);
		return node;
	}

	private static ObjectNode string() {
		ObjectNode node = NODES.objectNode();
		node.put("type", "string");
		return node;
	}

	private static ObjectNode enumProp(Enum<?>[] values) {
		ObjectNode node = string();
		ArrayNode list = node.putArray("enum");
		Arrays.stream(values).forEach(v -> list.add(v.name()));
		return node;
	}

	private static String json(ObjectNode node) {
		return MAPPER.writeValueAsString(node);
	}
}
