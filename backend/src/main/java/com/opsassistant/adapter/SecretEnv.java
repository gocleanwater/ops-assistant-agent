package com.opsassistant.adapter;

/**
 * 비밀값(ANTHROPIC_API_KEY, RAG_INTERNAL_TOKEN)을 읽는 곳. 운영에서는 프로세스 환경 변수이고, 테스트는 가짜로 바꾼다. 값은 로그에 찍지 않는다.
 */
@FunctionalInterface
public interface SecretEnv {

	/** 없으면 null. */
	String get(String name);
}
