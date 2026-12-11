package com.opsassistant.seed.load;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.manual.ManualClause;
import com.opsassistant.manual.ManualParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ManualParserTests {

	@TempDir Path dir;

	Path write(String content) throws IOException {
		Path f = dir.resolve("sample.md");
		Files.writeString(f, content);
		return f;
	}

	@Test
	void manualParserReadsKindTargetsKeyAndBody() throws IOException {
		List<ManualClause> clauses = ManualParser.parse(write(SeedFixture.defaultManual()));
		assertThat(clauses).hasSize(2);
		ManualClause first = clauses.get(0);
		assertThat(first.getId()).isEqualTo("sample#M-01");
		assertThat(first.getNumber()).isEqualTo("M-01");
		assertThat(first.getKind()).isEqualTo(ClauseKind.REQUIRED_INFO);
		assertThat(first.getTitle()).isEqualTo("기기 정보");
		assertThat(first.getTargetChannels()).containsExactly("REVIEW", "INQUIRY");
		assertThat(first.getInfoKey()).isEqualTo(InfoKey.DEVICE);
		assertThat(first.getBody()).isEqualTo("기기를 확인한다.");
		assertThat(first.getSynthetic()).isTrue();
		ManualClause second = clauses.get(1);
		assertThat(second.getKind()).isEqualTo(ClauseKind.ORDER);
		assertThat(second.getInfoKey()).isNull();
		assertThat(second.getTargetChannels()).containsExactly("INQUIRY");
		assertThat(second.getBody()).isEqualTo("순서를 지킨다.\n둘째 줄도 본문이다.");
	}

	@Test
	void fr27_manualFirstLineIsNotice() {
		assertThatThrownBy(() -> ManualParser.parse(write("# 제목\n\n## M-01 [ORDER] 순서\n대상: REVIEW\n본문\n")))
				.isInstanceOf(SeedLoadException.class).hasMessageContaining("첫 줄");
	}

	@Test
	void fr27_clauseNumbersUnique() {
		String text = SeedFixture.NOTICE + "\n\n## M-01 [ORDER] 하나\n대상: REVIEW\n본문1\n\n## M-01 [ORDER] 둘\n대상: REVIEW\n본문2\n";
		assertThatThrownBy(() -> ManualParser.parse(write(text))).isInstanceOf(SeedLoadException.class).hasMessageContaining("M-01");
	}

	@Test
	void manualParserStopsOnBadHeaderFields() {
		String n = SeedFixture.NOTICE + "\n\n";
		assertThatThrownBy(() -> ManualParser.parse(write(n + "## M-01 [WEIRD] x\n대상: REVIEW\n본문\n"))).isInstanceOf(SeedLoadException.class);
		assertThatThrownBy(() -> ManualParser.parse(write(n + "## M-01 [REQUIRED_INFO] x\n대상: REVIEW\n본문\n"))).isInstanceOf(SeedLoadException.class); // 키 없음
		assertThatThrownBy(() -> ManualParser.parse(write(n + "## M-01 [REQUIRED_INFO] x\n대상: REVIEW\n키: COLOR\n본문\n"))).isInstanceOf(SeedLoadException.class);
		assertThatThrownBy(() -> ManualParser.parse(write(n + "## M-01 [ORDER] x\n대상: REVIEW\n키: DEVICE\n본문\n"))).isInstanceOf(SeedLoadException.class); // 다른 종류에 키
		assertThatThrownBy(() -> ManualParser.parse(write(n + "## M-01 [ORDER] x\n대상: MAIL\n본문\n"))).isInstanceOf(SeedLoadException.class);
		assertThatThrownBy(() -> ManualParser.parse(write(n + "## M-01 [ORDER] x\n본문\n"))).isInstanceOf(SeedLoadException.class); // 대상 없음
	}
}
