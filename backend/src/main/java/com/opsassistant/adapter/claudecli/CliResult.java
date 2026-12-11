package com.opsassistant.adapter.claudecli;

/** 끝난 프로세스의 종료 코드와 표준 출력(UTF-8). 표준 오류는 버린다. */
public record CliResult(int exitCode, String stdout) {
}
