package com.opsassistant.adapter;

import com.opsassistant.adapter.fake.FakeLlmAdapter;
import com.opsassistant.adapter.fake.FakeRagAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.RagSearchPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** ops.adapters 값으로 외부 시스템 포트 구현을 고른다. */
@Configuration(proxyBeanMethods = false)
public class AdapterConfig {

	@Bean
	LlmPort llmPort(OpsProperties props) {
		return switch (props.adapters()) {
			case FORBIDDEN -> new ForbiddenLlmAdapter();
			case FAKE -> new FakeLlmAdapter();
			case REAL -> throw new IllegalStateException("진짜 어댑터는 아직 없습니다");
		};
	}

	@Bean
	RagSearchPort ragSearchPort(OpsProperties props) {
		return switch (props.adapters()) {
			case FORBIDDEN -> new ForbiddenRagAdapter();
			case FAKE -> new FakeRagAdapter();
			case REAL -> throw new IllegalStateException("진짜 어댑터는 아직 없습니다");
		};
	}
}
