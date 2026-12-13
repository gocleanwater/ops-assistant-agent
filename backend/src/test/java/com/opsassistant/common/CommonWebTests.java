package com.opsassistant.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsassistant.support.EmbeddedPostgresConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import({EmbeddedPostgresConfig.class, CommonTestController.class})
@ExtendWith(OutputCaptureExtension.class)
class CommonWebTests {

	private static final String UUID_VALUE = "123E4567-E89B-12D3-A456-426614174000";

	@Autowired
	MockMvc mvc;

	@Test
	void visitorHeaderMissingReturns400() throws Exception {
		mvc.perform(get("/test-support/visitor"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VISITOR_ID_REQUIRED"))
				.andExpect(jsonPath("$.message").isNotEmpty());
	}

	@Test
	void visitorHeaderNotUuidReturns400() throws Exception {
		mvc.perform(get("/test-support/visitor").header("X-Visitor-Id", "not-a-uuid"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VISITOR_ID_REQUIRED"));
		mvc.perform(get("/test-support/visitor").header("X-Visitor-Id", "1-1-1-1-1"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void visitorHeaderMustBeCanonical8_4_4_4_12Hex() throws Exception {
		for (String bad : List.of("+0000000-0000-0000-0000-000000000000", "000000000-000-0000-0000-000000000000",
				"0000000g-0000-0000-0000-000000000000")) {
			mvc.perform(get("/test-support/visitor").header("X-Visitor-Id", bad))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VISITOR_ID_REQUIRED"));
		}
	}

	@Test
	void visitorHeaderIsLowercased() throws Exception {
		mvc.perform(get("/test-support/visitor").header("X-Visitor-Id", UUID_VALUE))
				.andExpect(status().isOk())
				.andExpect(content().string(UUID_VALUE.toLowerCase()));
	}

	@Test
	void visitorIdQueryParamRejectedOutsideSseRoute() throws Exception {
		// API 0.1: 쿼리 ?visitorId=는 SSE 경로(GET /runs/{runId}/events)에서만 받는다(작업 4-3).
		mvc.perform(get("/test-support/visitor").param("visitorId", UUID_VALUE))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VISITOR_ID_REQUIRED"));
	}

	@Test
	void apiExceptionRendersCodeAndMessage() throws Exception {
		mvc.perform(get("/test-support/api-exception"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUNTS_CHANGED"))
				.andExpect(jsonPath("$.message").value("건수가 바뀌었습니다. 다시 확인해 주세요."));
	}

	@Test
	void unhandledExceptionReturnsInternalErrorWithoutBodyInLog(CapturedOutput output) throws Exception {
		String body = mvc.perform(get("/test-support/boom"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
				.andExpect(jsonPath("$.message").value("불러오지 못했습니다. 다시 시도해 주세요."))
				.andReturn().getResponse().getContentAsString();
		assertThat(body).doesNotContain("SECRET-BODY-TEXT");
		assertThat(output.getAll()).doesNotContain("SECRET-BODY-TEXT");
		assertThat(output.getAll()).contains("RuntimeException").contains("/test-support/boom");
	}

	@Test
	void unknownPathReturnsNotFoundErrorBody() throws Exception {
		mvc.perform(get("/api/v1/does-not-exist"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.message").value("찾을 수 없습니다."));
	}

	@Test
	void typeMismatchAndMissingParamReturn400InvalidRequest() throws Exception {
		mvc.perform(get("/test-support/number").param("n", "abc"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mvc.perform(get("/test-support/number"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void nullFieldsAreSerializedAsNull() throws Exception {
		mvc.perform(get("/test-support/nulls"))
				.andExpect(status().isOk())
				.andExpect(content().json("{\"name\":\"a\",\"missing\":null}", JsonCompareMode.STRICT));
	}
}
