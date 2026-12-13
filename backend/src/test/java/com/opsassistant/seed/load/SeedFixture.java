package com.opsassistant.seed.load;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/**
 * 테스트용으로 지어낸 시드 폴더(앱·업데이트·문의·매뉴얼·확정표·리뷰 CSV)를 임시 폴더에 쓴다.
 * 기본 구성: 앱 3개(livly 처리함 JP·KR, pocket JP, sweet JP·KR), 리블리 리뷰 3건(3.0.0, 3.1.0 JP, 3.1.0 KR),
 * 확정표에는 처리 범위 안의 리뷰 2건. 리뷰 본문은 모두 지어낸 문장이다.
 */
final class SeedFixture {

	static final String NOTICE = "> 데모용 가상 데이터입니다. 실제 ENSAPIA의 기록이나 규정이 아닙니다.";
	static final String LIVLY_JP = "LIVLY-JP";
	static final String LIVLY_KR = "LIVLY-KR";
	static final String POCKET = "POCKET";
	static final String SWEET_JP = "SWEET-JP";
	static final String SWEET_KR = "SWEET-KR";

	final Path root;
	final Path seedDir;
	final Path privateDir;
	final Path planFile;
	final List<String[]> reviews = new ArrayList<>();
	final List<String> plan = new ArrayList<>();
	final List<String> inquiries = new ArrayList<>();
	String appsJson = """
			{ "apps": [
			  { "package_id": "test.livly", "name_ko": "리블리", "name_ja": "リヴ", "processed": true,
			    "markets": [ { "csv_app": "LIVLY-JP", "lang": "ja", "market": "JP" },
			                 { "csv_app": "LIVLY-KR", "lang": "ko", "market": "KR" } ] },
			  { "package_id": "test.pocket", "name_ko": "포켓", "name_ja": "ポケ", "processed": false,
			    "markets": [ { "csv_app": "POCKET", "lang": "ja", "market": "JP" } ] },
			  { "package_id": "test.sweet", "name_ko": "스윗", "name_ja": "スイート", "processed": false,
			    "markets": [ { "csv_app": "SWEET-JP", "lang": "ja", "market": "JP" },
			                 { "csv_app": "SWEET-KR", "lang": "ko", "market": "KR" } ] }
			] }
			""";
	String updatesJson = defaultUpdates(true, true);
	String manual = defaultManual();

	SeedFixture(Path root) {
		this.root = root;
		this.seedDir = root.resolve("seed");
		this.privateDir = root.resolve("private");
		this.planFile = root.resolve("seed-plan.csv");
		review(LIVLY_JP, "ja", "g-001", "2026-01-10", "3.0.0");
		review(LIVLY_JP, "ja", "g-002", "2026-11-17", "3.1.0");
		review(LIVLY_KR, "ko", "g-003", "2026-11-18", "3.1.0");
		plan("g-002", "REVIEW", "INITIAL", "1");
		plan("g-003", "REVIEW", "INITIAL", "2");
	}

	static String defaultUpdates(boolean itemSynthetic, boolean noteSynthetic) {
		return """
				{ "updates": [
				  { "id": "UPD-livly-3.1.0", "package_id": "test.livly", "label": "3.1.0", "planned": false, "base_date": null, "synthetic": false,
				    "change_items": [
				      { "id": "CHG-1", "kind": "EVENT", "title": "무료 체험", "description": "체험 설명", "synthetic": %s },
				      { "id": "CHG-2", "kind": "FEATURE", "title": "정렬 변경", "description": "정렬 설명", "synthetic": true } ] },
				  { "id": "UPD-livly-3.3.0", "package_id": "test.livly", "label": "3.3.0 (예정)", "planned": true, "base_date": "2026-12-10", "synthetic": true,
				    "change_items": [
				      { "id": "CHG-3", "kind": "EVENT", "title": "새 이벤트", "description": "이벤트 설명", "synthetic": true },
				      { "id": "CHG-4", "kind": "FEATURE", "title": "상점 변경", "description": "상점 설명", "synthetic": true } ],
				    "release_note": { "revision": 1, "item_ids": ["CHG-3", "CHG-4"], "synthetic": %s } }
				] }
				""".formatted(itemSynthetic, noteSynthetic);
	}

	static String defaultManual() {
		return NOTICE + """


				# 테스트 매뉴얼

				## M-01 [REQUIRED_INFO] 기기 정보
				대상: REVIEW, INQUIRY
				키: DEVICE
				기기를 확인한다.

				## M-02 [ORDER] 확인 순서
				대상: INQUIRY
				순서를 지킨다.
				둘째 줄도 본문이다.
				""";
	}

	SeedFixture review(String app, String lang, String id, String date, String version) {
		return review(app, lang, id, date, version, "지어낸 본문 " + id);
	}

	SeedFixture review(String app, String lang, String id, String date, String version, String body) {
		reviews.add(new String[] { app, "GP", lang, id, date + "T10:00:00", "3", version, body, "" });
		return this;
	}

	SeedFixture plan(String ref, String channel, String role, String order) {
		plan.add(String.join(",", ref, channel, role, order, "expected", "note"));
		return this;
	}

	SeedFixture inquiry(String id, String role, boolean synthetic) {
		inquiries.add("{\"id\":\"%s\",\"package_id\":\"test.livly\",\"lang\":\"ko\",\"posted_on\":\"2026-11-19\",\"body\":\"지어낸 문의 %s\",\"answerable\":true,\"seed_role\":\"%s\",\"synthetic\":%s}"
				.formatted(id, id, role, synthetic));
		return this;
	}

	SeedFixture clearReviews() {
		reviews.clear();
		plan.clear();
		return this;
	}

	SeedFixture write() {
		try {
			Files.createDirectories(seedDir.resolve("manual"));
			Files.writeString(seedDir.resolve("apps.json"), appsJson, StandardCharsets.UTF_8);
			Files.writeString(seedDir.resolve("updates.json"), updatesJson, StandardCharsets.UTF_8);
			Files.write(seedDir.resolve("inquiries.jsonl"), inquiries, StandardCharsets.UTF_8);
			Files.writeString(seedDir.resolve("manual/test-manual.md"), manual, StandardCharsets.UTF_8);
			Files.createDirectories(privateDir);
			Files.write(planFile, plan(), StandardCharsets.UTF_8);
			writeReviewsCsv(privateDir.resolve("reviews.csv"));
			return this;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private List<String> plan() {
		List<String> lines = new ArrayList<>();
		lines.add("post_ref,channel,seed_role,order,expected,note");
		lines.addAll(plan);
		return lines;
	}

	private void writeReviewsCsv(Path file) throws IOException {
		try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
				CSVPrinter p = new CSVPrinter(w, CSVFormat.RFC4180)) {
			p.printRecord("app", "store", "lang", "id", "date", "rating", "version", "body", "dev_reply");
			for (String[] r : reviews) {
				p.printRecord((Object[]) r);
			}
		}
	}
}
