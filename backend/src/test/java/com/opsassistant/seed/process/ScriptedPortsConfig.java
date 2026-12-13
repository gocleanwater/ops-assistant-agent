package com.opsassistant.seed.process;

import com.opsassistant.seed.port.ClauseHit;
import com.opsassistant.seed.port.LlmPort;
import com.opsassistant.seed.port.PostHit;
import com.opsassistant.seed.port.RagHealth;
import com.opsassistant.seed.port.RagSearchPort;
import com.opsassistant.support.ScriptedLlm;
import com.opsassistant.support.ScriptedRag;
import java.util.List;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** ScriptedLlm·ScriptedRag를 @Primary 포트로 끼운다. 테스트마다 {@link Scripts#reset()}으로 새 대본을 쓴다. */
@TestConfiguration(proxyBeanMethods = false)
public class ScriptedPortsConfig {

	public static class Scripts {
		private volatile ScriptedLlm llm = new ScriptedLlm();
		private volatile ScriptedRag rag = new ScriptedRag();

		public void reset() {
			llm = new ScriptedLlm();
			rag = new ScriptedRag();
		}

		public ScriptedLlm llm() {
			return llm;
		}

		public ScriptedRag rag() {
			return rag;
		}
	}

	@Bean
	Scripts scripts() {
		return new Scripts();
	}

	@Bean
	@Primary
	LlmPort scriptedLlmPort(Scripts scripts) {
		return call -> scripts.llm().call(call);
	}

	@Bean
	@Primary
	RagSearchPort scriptedRagPort(Scripts scripts) {
		return new RagSearchPort() {
			@Override
			public List<PostHit> searchPosts(String text, String packageId, int topK, List<String> excludePostIds) {
				return scripts.rag().searchPosts(text, packageId, topK, excludePostIds);
			}

			@Override
			public List<ClauseHit> searchManual(String query, int topK) {
				return scripts.rag().searchManual(query, topK);
			}

			@Override
			public RagHealth health() {
				return scripts.rag().health();
			}
		};
	}
}
