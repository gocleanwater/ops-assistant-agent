package com.opsassistant.adapter.claudecli;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 운영 체제 프로세스로 명령을 실행한다.
 * <ul>
 * <li>작업 폴더는 빈 폴더다. CLI가 저장소의 CLAUDE.md나 프로젝트 설정을 읽지 않게 한다.</li>
 * <li>자식 프로세스 환경에서 ANTHROPIC_API_KEY, ANTHROPIC_AUTH_TOKEN을 뺀다. 남아 있으면 CLI가 구독 로그인 대신 API 과금으로 호출한다.</li>
 * <li>표준 오류는 버린다(본문이 섞일 수 있어 로그에 남기지 않는다). 표준 출력은 따로 읽어 큰 출력에도 멈추지 않는다.</li>
 * <li>제한 시간을 넘기면 프로세스와 그 자식들을 죽인다.</li>
 * </ul>
 */
public class ProcessCliRunner implements CliRunner {

	static final List<String> SCRUBBED_ENV = List.of("ANTHROPIC_API_KEY", "ANTHROPIC_AUTH_TOKEN");

	private final Path workDir;

	public ProcessCliRunner(Path workDir) {
		this.workDir = workDir;
	}

	/** 새 빈 임시 폴더를 작업 폴더로 쓴다. */
	public static ProcessCliRunner inEmptyTempDir() {
		try {
			return new ProcessCliRunner(Files.createTempDirectory("ops-claude-cli-"));
		} catch (IOException e) {
			throw new UncheckedIOException("Claude CLI 작업 폴더를 만들지 못했습니다", e);
		}
	}

	Path workDir() {
		return workDir;
	}

	static void scrub(Map<String, String> env) {
		SCRUBBED_ENV.forEach(env::remove);
	}

	@Override
	public CliResult run(List<String> command, String stdin, Duration timeout) throws IOException, TimeoutException {
		ProcessBuilder builder = new ProcessBuilder(command)
				.directory(workDir.toFile())
				.redirectError(ProcessBuilder.Redirect.DISCARD);
		scrub(builder.environment());
		Process process = builder.start();
		try {
			CompletableFuture<byte[]> stdout = CompletableFuture.supplyAsync(() -> {
				try {
					return process.getInputStream().readAllBytes();
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			});
			try (OutputStream in = process.getOutputStream()) {
				in.write(stdin.getBytes(StandardCharsets.UTF_8));
			} catch (IOException e) {
				// 프로세스가 입력을 다 읽기 전에 끝난 경우. 종료 코드와 출력으로 판단한다.
			}
			if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
				throw new TimeoutException();
			}
			byte[] out = stdout.get(5, TimeUnit.SECONDS);
			return new CliResult(process.exitValue(), new String(out, StandardCharsets.UTF_8));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("명령 실행이 중단됐습니다");
		} catch (java.util.concurrent.ExecutionException e) {
			throw new IOException("명령 출력을 읽지 못했습니다");
		} finally {
			if (process.isAlive()) {
				process.descendants().forEach(ProcessHandle::destroyForcibly);
				process.destroyForcibly();
			}
		}
	}
}
