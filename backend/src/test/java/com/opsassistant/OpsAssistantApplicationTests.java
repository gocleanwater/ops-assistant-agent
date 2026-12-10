package com.opsassistant;

import com.opsassistant.support.EmbeddedPostgresConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(EmbeddedPostgresConfig.class)
class OpsAssistantApplicationTests {

	@Test
	void contextLoads() {
	}

}
