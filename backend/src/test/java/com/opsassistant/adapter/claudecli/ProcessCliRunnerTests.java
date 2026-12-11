package com.opsassistant.adapter.claudecli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** 프로세스 실행기. Claude CLI가 아니라 sh로 확인한다(외부 API 호출 없음). */
@DisabledOnOs(OS.WINDOWS)
class ProcessCliRunnerTests {

	@TempDir Path workDir;

	@Test
	void passesStdinAndReturnsStdoutAndExitCode() throws Exception {
		CliResult result = new ProcessCliRunner(workDir).run(List.of("sh", "-c", "cat; exit 3"), "한글 입력",
				Duration.ofSeconds(10));

		assertThat(result.stdout()).isEqualTo("한글 입력");
		assertThat(result.exitCode()).isEqualTo(3);
	}

	@Test
	void runsInTheGivenWorkDirectory() throws Exception {
		CliResult result = new ProcessCliRunner(workDir).run(List.of("sh", "-c", "pwd -P"), "", Duration.ofSeconds(10));

		assertThat(Path.of(result.stdout().strip())).isEqualTo(workDir.toRealPath());
	}

	@Test
	void ignoresStderrAndLargeOutputDoesNotBlock() throws Exception {
		// 파이프 버퍼(64KB)보다 큰 출력과 stderr가 함께 나와도 멈추지 않는다.
		CliResult result = new ProcessCliRunner(workDir).run(
				List.of("sh", "-c", "head -c 300000 /dev/zero | tr '\\0' 'a'; echo 오류 >&2"), "", Duration.ofSeconds(10));

		assertThat(result.stdout()).hasSize(300000);
		assertThat(result.exitCode()).isZero();
	}

	@Test
	void killsTheProcessOnTimeout() {
		long started = System.nanoTime();

		assertThatThrownBy(() -> new ProcessCliRunner(workDir).run(List.of("sh", "-c", "sleep 30"), "", Duration.ofMillis(300)))
				.isInstanceOf(TimeoutException.class);

		assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
	}

	@Test
	void missingCommandIsAnIoError() {
		assertThatThrownBy(() -> new ProcessCliRunner(workDir).run(List.of("no-such-command-ops-assistant"), "",
				Duration.ofSeconds(5))).isInstanceOf(IOException.class);
	}

	@Test
	void removesApiCredentialsFromTheChildEnvironment() {
		// 키가 남아 있으면 CLI가 구독 로그인 대신 API 과금으로 호출한다.
		Map<String, String> env = new HashMap<>(Map.of("ANTHROPIC_API_KEY", "x", "ANTHROPIC_AUTH_TOKEN", "y", "PATH", "/bin"));

		ProcessCliRunner.scrub(env);

		assertThat(env).containsOnlyKeys("PATH");
	}

	@Test
	void createsAnEmptyWorkDirectoryByDefault() throws Exception {
		Path dir = ProcessCliRunner.inEmptyTempDir().workDir();

		assertThat(dir).isEmptyDirectory();
		Files.delete(dir);
	}
}
