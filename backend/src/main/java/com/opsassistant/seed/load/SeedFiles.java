package com.opsassistant.seed.load;

import com.opsassistant.common.type.Market;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 시드 파일(apps.json, updates.json, inquiries.jsonl, seed-plan.csv)을 읽는다. DB는 건드리지 않는다. */
public final class SeedFiles {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private SeedFiles() {
	}

	public record Apps(List<AppDef> apps) {
	}

	public record AppDef(String packageId, String nameKo, String nameJa, boolean processed, List<MarketMapping> markets) {
	}

	public record MarketMapping(String csvApp, String lang, Market market) {
	}

	public record UpdateDef(String id, String packageId, String label, boolean planned, LocalDate baseDate,
			boolean synthetic, List<ChangeItemDef> changeItems, ReleaseNoteDef releaseNote) {
	}

	public record ChangeItemDef(String id, String kind, String title, String description, boolean synthetic) {
	}

	public record ReleaseNoteDef(int revision, List<String> itemIds, boolean synthetic) {
	}

	public record InquiryDef(String id, String packageId, String lang, LocalDate postedOn, String body,
			boolean answerable, String seedRole, boolean synthetic) {
	}

	/** 시드 확정표 한 줄. rowNumber는 데이터 행 번호(머리줄 제외, 1부터). */
	public record PlanRow(int rowNumber, String postRef, String channel, String seedRole, Integer order) {
	}

	public static Apps readApps(Path file) {
		JsonNode root = readJson(file);
		List<AppDef> apps = new ArrayList<>();
		for (JsonNode a : array(root, "apps", file)) {
			List<MarketMapping> markets = new ArrayList<>();
			for (JsonNode m : array(a, "markets", file)) {
				markets.add(new MarketMapping(req(m, "csv_app", file), req(m, "lang", file),
						parseEnum(Market.class, req(m, "market", file), file)));
			}
			apps.add(new AppDef(req(a, "package_id", file), req(a, "name_ko", file), req(a, "name_ja", file),
					a.path("processed").asBoolean(false), markets));
		}
		return new Apps(apps);
	}

	public static List<UpdateDef> readUpdates(Path file) {
		JsonNode root = readJson(file);
		List<UpdateDef> updates = new ArrayList<>();
		for (JsonNode u : array(root, "updates", file)) {
			List<ChangeItemDef> items = new ArrayList<>();
			for (JsonNode c : array(u, "change_items", file)) {
				items.add(new ChangeItemDef(req(c, "id", file), req(c, "kind", file), req(c, "title", file),
						req(c, "description", file), c.path("synthetic").asBoolean(false)));
			}
			ReleaseNoteDef note = null;
			JsonNode n = u.path("release_note");
			if (n.isObject()) {
				List<String> ids = new ArrayList<>();
				for (JsonNode id : array(n, "item_ids", file)) {
					ids.add(id.asString());
				}
				note = new ReleaseNoteDef(n.path("revision").asInt(0), ids, n.path("synthetic").asBoolean(false));
			}
			updates.add(new UpdateDef(req(u, "id", file), req(u, "package_id", file), req(u, "label", file),
					u.path("planned").asBoolean(false), date(opt(u, "base_date"), file), u.path("synthetic").asBoolean(false),
					items, note));
		}
		return updates;
	}

	public static List<InquiryDef> readInquiries(Path file) {
		List<InquiryDef> list = new ArrayList<>();
		try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			String line;
			int n = 0;
			while ((line = r.readLine()) != null) {
				n++;
				if (line.isBlank()) {
					continue;
				}
				JsonNode q;
				try {
					q = JSON.readTree(line);
				} catch (RuntimeException e) {
					throw new SeedLoadException(file.getFileName() + " " + n + "번째 줄이 JSON 형식이 아님");
				}
				list.add(new InquiryDef(req(q, "id", file), req(q, "package_id", file), req(q, "lang", file),
						date(req(q, "posted_on", file), file), req(q, "body", file), q.path("answerable").asBoolean(false),
						req(q, "seed_role", file), q.path("synthetic").asBoolean(false)));
			}
		} catch (IOException e) {
			throw new SeedLoadException("파일을 읽지 못함: " + file.getFileName());
		}
		return list;
	}

	public static List<PlanRow> readPlan(Path file) {
		List<PlanRow> rows = new ArrayList<>();
		try (CSVParser parser = CSVParser.parse(file, StandardCharsets.UTF_8,
				CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).setIgnoreEmptyLines(true).get())) {
			for (CSVRecord r : parser) {
				String order = r.get("order").strip();
				Integer orderValue = null;
				if (!order.isEmpty()) {
					try {
						orderValue = Integer.valueOf(order);
					} catch (NumberFormatException e) {
						throw new SeedLoadException("확정표 " + r.getRecordNumber() + "번째 행의 order가 숫자가 아님");
					}
				}
				rows.add(new PlanRow((int) r.getRecordNumber(), r.get("post_ref").strip(), r.get("channel").strip(),
						r.get("seed_role").strip(), orderValue));
			}
		} catch (IOException | IllegalArgumentException e) {
			throw new SeedLoadException("확정표를 읽지 못함: " + file.getFileName());
		}
		return rows;
	}

	// ---------- 도우미 ----------

	private static JsonNode readJson(Path file) {
		try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			return JSON.readTree(r);
		} catch (IOException e) {
			throw new SeedLoadException("파일을 읽지 못함: " + file.getFileName());
		} catch (RuntimeException e) {
			throw new SeedLoadException(file.getFileName() + "이(가) JSON 형식이 아님");
		}
	}

	private static Iterable<JsonNode> array(JsonNode node, String field, Path file) {
		JsonNode a = node.path(field);
		if (!a.isArray()) {
			throw new SeedLoadException(file.getFileName() + "에 배열 '" + field + "'이(가) 없음");
		}
		return a;
	}

	private static String opt(JsonNode node, String field) {
		JsonNode v = node.path(field);
		return v.isMissingNode() || v.isNull() ? null : v.asString();
	}

	private static String req(JsonNode node, String field, Path file) {
		String v = opt(node, field);
		if (v == null || v.isBlank()) {
			throw new SeedLoadException(file.getFileName() + "에 '" + field + "' 값이 없음");
		}
		return v;
	}

	private static LocalDate date(String value, Path file) {
		if (value == null) {
			return null;
		}
		try {
			return LocalDate.parse(value);
		} catch (DateTimeParseException e) {
			throw new SeedLoadException(file.getFileName() + "의 날짜 형식이 잘못됨");
		}
	}

	private static <E extends Enum<E>> E parseEnum(Class<E> type, String value, Path file) {
		try {
			return Enum.valueOf(type, value);
		} catch (IllegalArgumentException e) {
			throw new SeedLoadException(file.getFileName() + "의 모르는 값: " + value);
		}
	}
}
