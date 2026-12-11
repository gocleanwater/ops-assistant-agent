package com.opsassistant.seed.load;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.opsassistant.config.OpsProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import com.opsassistant.support.EmbeddedPostgresConfig;

@SpringBootTest
@Import(EmbeddedPostgresConfig.class)
class OverlapCheckTests {

	static final Path SCRIPT = Path.of("scripts/check_seed_overlap.py");

	@Autowired OpsProperties ops;
	@TempDir Path dir;

	record Result(int exit, String out) {
	}

	Result run(Path inquiries, Path reviews, String... extra) throws Exception {
		List<String> cmd = new java.util.ArrayList<>(List.of("python3", SCRIPT.toString(), inquiries.toString(), reviews.toString()));
		cmd.addAll(List.of(extra));
		Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
		String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		return new Result(p.waitFor(), out);
	}

	Path inquiries(String body) throws IOException {
		Path f = dir.resolve("inq.jsonl");
		Files.writeString(f, "{\"id\":\"Q-777\",\"body\":\"" + body + "\"}\n");
		return f;
	}

	Path reviews(String... bodies) throws IOException {
		Path f = dir.resolve("rev.csv");
		StringBuilder sb = new StringBuilder("app,store,lang,id,date,rating,version,body,dev_reply\n");
		int i = 0;
		for (String b : bodies) {
			sb.append("A,GP,ja,id").append(i++).append(",2026-01-01,3,1.0,\"").append(b).append("\",\n");
		}
		Files.writeString(f, sb.toString());
		return f;
	}

	static final String TWENTY = "가나다라마바사아자차카타파하거너더러머버"; // 20자

	@Test
	void overlapScriptDetectsTwentyCharCopy() throws Exception {
		Result r = run(inquiries("앞말 " + TWENTY + " 뒷말"), reviews("전혀 다른 글", "다른 시작 " + TWENTY + " 다른 끝"));
		assertThat(r.exit()).isEqualTo(1);
		assertThat(r.out()).contains("Q-777").contains("review_row=2");
		assertThat(r.out()).doesNotContain(TWENTY.substring(0, 10));
	}

	@Test
	void overlapScriptPassesNineteenChars() throws Exception {
		Result r = run(inquiries("앞말" + TWENTY.substring(0, 19) + "뒷말"), reviews("다른시작" + TWENTY.substring(0, 19) + "X끝"));
		assertThat(r.exit()).isZero();
		assertThat(r.out()).contains("overlap: 0");
	}

	@Test
	void overlapScriptCountsWhitespaceAsCharacters() throws Exception {
		String spaced = "가 나 다 라 마 바 사 아 자 차"; // 19자 (공백 포함)
		Result r = run(inquiries(spaced + "카"), reviews(spaced + "타"));
		assertThat(r.exit()).isZero();
		Result r2 = run(inquiries(spaced + " 카"), reviews(spaced + " 타")); // 20자
		assertThat(r2.exit()).isEqualTo(1);
	}

	@Test
	void fr47_noTwentyCharOverlapWithRealReviews() throws Exception {
		Path reviews = Path.of(ops.privateDir()).resolve("reviews.csv");
		assumeTrue(Files.exists(reviews), "실제 리뷰 CSV가 없어 건너뛴다");
		Result r = run(Path.of(ops.seedDir()).resolve("inquiries.jsonl"), reviews);
		System.out.println(r.out());
		assertThat(r.exit()).as("겹침 검사 출력").isZero();
	}
}
