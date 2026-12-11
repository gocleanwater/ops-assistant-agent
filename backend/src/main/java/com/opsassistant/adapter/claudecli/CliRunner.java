package com.opsassistant.adapter.claudecli;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;

/** 명령 하나를 실행하고 표준 출력과 종료 코드를 돌려준다. 테스트는 가짜로 바꾼다. */
@FunctionalInterface
public interface CliRunner {

	/**
	 * @param stdin 프로세스 표준 입력으로 보낼 글(UTF-8)
	 * @throws IOException 명령을 시작하지 못했거나 입출력이 끊겼을 때
	 * @throws TimeoutException 제한 시간 안에 끝나지 않아 프로세스를 죽였을 때
	 */
	CliResult run(List<String> command, String stdin, Duration timeout) throws IOException, TimeoutException;
}
