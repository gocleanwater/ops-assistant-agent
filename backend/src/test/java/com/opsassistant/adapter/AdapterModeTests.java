package com.opsassistant.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.opsassistant.adapter.fake.FakeLlmAdapter;
import com.opsassistant.adapter.fake.FakeRagAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenLlmAdapter;
import com.opsassistant.adapter.forbidden.ForbiddenRagAdapter;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.support.EmbeddedPostgresConfig;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

class AdapterModeTests {

	@Nested
	@SpringBootTest
	@Import(EmbeddedPostgresConfig.class)
	class Default {
		@Autowired LlmPort llm;
		@Autowired RagSearchPort rag;

		@Test
		void defaultModeUsesForbiddenAdapters() {
			assertThat(llm).isInstanceOf(ForbiddenLlmAdapter.class);
			assertThat(rag).isInstanceOf(ForbiddenRagAdapter.class);
		}
	}

	@Nested
	@SpringBootTest(properties = "ops.adapters=fake")
	@Import(EmbeddedPostgresConfig.class)
	class Fake {
		@Autowired LlmPort llm;
		@Autowired RagSearchPort rag;

		@Test
		void fakeModeUsesFakeAdapters() {
			assertThat(llm).isInstanceOf(FakeLlmAdapter.class);
			assertThat(rag).isInstanceOf(FakeRagAdapter.class);
		}
	}
}
